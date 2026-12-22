package dev.proofstack.adapter.in.github;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import dev.proofstack.core.domain.Area;
import dev.proofstack.core.domain.AreaClassifier;
import dev.proofstack.core.domain.Link;
import dev.proofstack.core.domain.Project;
import dev.proofstack.core.domain.TodoCounter;
import dev.proofstack.core.port.out.ProjectSource;
import dev.proofstack.core.port.out.ImportException;
import dev.proofstack.core.port.out.ImportException.Kind;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Driven adapter: public repositories of a GitHub user → draft {@link Project}s.
 *
 * <p>The optional token is read from {@code GITHUB_TOKEN} by the composition root and only travels in the
 * {@code Authorization} header. Pagination follows {@code Link: rel="next"} links, but only towards the
 * configured API origin, so a malicious response cannot redirect the token elsewhere.
 */
public final class GitHubProjectSource implements ProjectSource {

    public static final String TOKEN_ENV = "GITHUB_TOKEN";
    public static final String API_ENV = "PROOFSTACK_GITHUB_API";
    static final URI DEFAULT_API = URI.create("https://api.github.com");
    static final int MAX_PAGES = 5;

    private static final Pattern USER = Pattern.compile("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$");
    private static final Pattern NEXT = Pattern.compile("<([^>]+)>;\\s*rel=\"next\"");

    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();
    private final URI api;
    private final String token;

    public GitHubProjectSource(URI api, String token) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER).build(), api, token);
    }

    GitHubProjectSource(HttpClient http, URI api, String token) {
        this.http = http;
        this.api = api == null ? DEFAULT_API : api;
        this.token = token == null || token.isBlank() ? null : token.strip();
    }

    /** Factory for the composition root: configuration from environment variables. */
    public static GitHubProjectSource fromEnvironment(Map<String, String> env) {
        String base = env.get(API_ENV);
        return new GitHubProjectSource(base == null || base.isBlank() ? DEFAULT_API : URI.create(base.strip()),
                env.get(TOKEN_ENV));
    }

    @Override
    public List<Project> fetchProjects(String account, boolean includeForks) {
        return repositories(account, includeForks).stream().map(Repository::project).toList();
    }

    public record Repository(String id, Project project) {}

    public List<Repository> repositories(String account, boolean includeForks) {
        if (account == null || !USER.matcher(account).matches()) {
            throw new ImportException("invalid GitHub username '" + account + "'", Kind.INVALID_INPUT);
        }
        List<JsonNode> repos = new ArrayList<>();
        URI next = api.resolve("/users/" + account + "/repos?type=owner&sort=pushed&per_page=100");
        for (int page = 0; next != null && page < MAX_PAGES; page++) {
            HttpResponse<String> response = get(next, System.nanoTime() + Duration.ofSeconds(30).toNanos());
            check(response, account);
            JsonNode body = parse(response.body());
            if (!body.isArray()) {
                throw new ImportException("unexpected GitHub response", Kind.UNAVAILABLE);
            }
            body.forEach(repos::add);
            next = nextPage(response).orElse(null);
        }

        Set<String> ids = new HashSet<>();
        List<Repository> projects = new ArrayList<>();
        for (JsonNode repo : repos) {
            if (repo.path("private").asBoolean(false) || repo.path("archived").asBoolean(false) || repo.path("disabled").asBoolean(false)) {
                continue;
            }
            if (repo.path("fork").asBoolean(false) && !includeForks) {
                continue;
            }
            projects.add(new Repository(repo.path("id").asString(""), toProject(repo, ids)));
        }
        return projects;
    }

    static Project toProject(JsonNode repo, Set<String> usedIds) {
        String name = repo.path("name").asString();
        String description = repo.path("description").asString("").strip();

        Set<String> stack = new LinkedHashSet<>();
        String language = repo.path("language").asString("");
        if (!language.isBlank()) {
            stack.add(language);
        }
        repo.path("topics").forEach(t -> stack.add(t.asString()));

        Set<Area> areas = new LinkedHashSet<>();
        stack.forEach(term -> AreaClassifier.match(term).ifPresent(areas::add));
        AreaClassifier.match(name + " " + description).ifPresent(areas::add);

        List<Link> links = new ArrayList<>();
        String url = repo.path("html_url").asString("");
        if (url.startsWith("https://")) {
            links.add(new Link("GitHub", url));
        }
        String homepage = repo.path("homepage").asString("");
        if (homepage.startsWith("https://")) {
            links.add(new Link("Demo", homepage));
        }

        return new Project(uniqueId(name, usedIds), name,
                description.isEmpty() ? TodoCounter.MARKER + ": describe " + name + " in one sentence" : description,
                TodoCounter.MARKER + ": what problem does it solve?", TodoCounter.MARKER + ": how did you solve it?",
                List.copyOf(stack), List.of(), links, List.copyOf(areas), List.of());
    }

    /** Read small, selected files at a fixed revision. Never run repository code. */
    public record Inspection(String id, String revision, String intro, List<String> languages,
                             List<String> files, List<String> signals, String release,
                             String homepage, boolean fork, boolean partial) {
        public Project enrich(Project original) {
            var stack = new LinkedHashSet<>(original.techStack());
            stack.addAll(languages);
            var areas = new LinkedHashSet<>(original.areas());
            stack.forEach(term -> AreaClassifier.match(term).ifPresent(areas::add));
            String summary = original.summary();
            if (summary.startsWith(TodoCounter.MARKER) && !intro.isBlank()) summary = intro;
            return new Project(original.id(), original.name(), summary, original.problem(), original.solution(),
                    List.copyOf(stack), original.learnings(), original.links(), List.copyOf(areas),
                    original.evidenceIds(), original.featured(), original.areaNotes(), original.personal(), original.showcase());
        }
    }

    private final Map<String, Inspection> revisions = new java.util.LinkedHashMap<>();

    public Inspection inspect(String owner, String repo) {
        if (!USER.matcher(owner).matches() || !repo.matches("[A-Za-z0-9._-]{1,100}") || repo.equals(".") || repo.equals(".."))
            throw new ImportException("Invalid GitHub repository", Kind.INVALID_INPUT);
        long deadline = System.nanoTime() + Duration.ofSeconds(45).toNanos();
        String root = "/repos/" + owner + "/" + repo;
        JsonNode metadata = required(deadline, root);
        if (!metadata.path("private").isBoolean() || metadata.path("private").asBoolean())
            throw new ImportException("Only public repositories can be inspected", Kind.INVALID_INPUT);
        var head = required(deadline, root + "/commits/HEAD");
        String sha = head.path("sha").asString("");
        if (!sha.matches("[a-f0-9]{40,64}")) throw new ImportException("Invalid revision", Kind.UNAVAILABLE);
        String id = metadata.path("id").asString("");
        if (!id.matches("[0-9]+")) throw new ImportException("Invalid repository ID", Kind.UNAVAILABLE);
        String key = root + "/" + id + "/" + sha;
        String release = "";
        if (metadata.has("releases_url")) {
            var latest = optional(deadline, root + "/releases/latest");
            release = latest.path("tag_name").asString("").replaceAll("\\p{Cntrl}", "");
            if (release.length() > 120) release = "";
        }
        String homepage = metadata.path("homepage").asString("");
        if (!homepage.startsWith("https://") || homepage.length() > 500 || homepage.matches("(?s).*\\p{Cntrl}.*"))
            homepage = "";
        boolean fork = metadata.path("fork").asBoolean(false);
        synchronized (revisions) {
            var previous = revisions.get(key);
            if (previous != null) return new Inspection(id, sha, previous.intro(), previous.languages(),
                    previous.files(), previous.signals(), release, homepage, fork, previous.partial());
        }
        var languages = required(deadline, root + "/languages").propertyNames().stream().sorted().toList();
        var files = new LinkedHashSet<String>();
        var signals = new LinkedHashSet<String>();
        String intro = "";
        int remaining = 6;
        String treeId = head.path("commit").path("tree").path("sha").asString("");
        boolean recursive = treeId.matches("[a-f0-9]{40,64}");
        var listing = recursive ? required(deadline, root + "/git/trees/" + treeId + "?recursive=1")
                : required(deadline, root + "/contents?ref=" + sha);
        var entries = recursive ? listing.path("tree") : listing;
        if (!entries.isArray()) throw new ImportException("Invalid repository listing", Kind.UNAVAILABLE);
        boolean partial = listing.path("truncated").asBoolean(false);
        var candidates = new ArrayList<JsonNode>();
        for (var entry : entries) {
            String name = entry.path(recursive ? "path" : "name").asString("");
            if (!name.matches("[A-Za-z0-9._/-]{1,240}") || name.matches("(.*/)?\\.{1,2}(/.*)?")
                    || name.contains("//") || name.startsWith("/")) continue;
            String type = entry.path("type").asString("");
            if (files.size() >= 80) { partial = true; break; }
            if (type.equals("tree") || type.equals("dir")) {
                if (name.matches("(.*/)?(docs|tests?|__tests__|screenshots)")) files.add(name + "/");
                continue;
            }
            if (!(recursive ? type.equals("blob") : type.equals("file"))
                    || "120000".equals(entry.path("mode").asString(""))) continue;
            if (name.matches("(?i)(README(\\.md|\\.rst|\\.txt)?|(.*/)?(pom\\.xml|build\\.gradle(\\.kts)?|package\\.json))")) {
                candidates.add(entry);
            } else if (name.matches("(?i)(\\.github/workflows/[^/]+\\.ya?ml|(.*/)?(Dockerfile|(?:docker-)?compose\\.ya?ml|LICENSE(\\.md|\\.txt)?)|(.*/)?(screenshots|docs|demo)/.*\\.(png|webp|jpg|gif|mp4|webm))")) {
                files.add(name);
            }
        }
        String field = recursive ? "path" : "name";
        candidates.sort(java.util.Comparator.comparingInt(e -> e.path(field).asString().split("/").length));
        for (var entry : candidates) {
            String name = entry.path(field).asString();
            if (files.size() >= 96) { partial = true; break; }
            files.add(name);
            boolean readme = name.toLowerCase(Locale.ROOT).startsWith("readme");
            if (entry.path("size").asLong(Long.MAX_VALUE) > 160_000 || remaining <= 0) {
                partial = true;
                continue;
            }
            remaining--;
            var blob = required(deadline, root + "/contents/" + name + "?ref=" + sha);
            if (blob.path("content").asString("").length() > 225_000) { partial = true; continue; }
            if (!"base64".equals(blob.path("encoding").asString(""))) { partial = true; continue; }
            String content;
            try {
                byte[] decoded = java.util.Base64.getMimeDecoder().decode(blob.path("content").asString(""));
                if (decoded.length > 160_000) { partial = true; continue; }
                content = new String(decoded, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ex) { partial = true; continue; }
            if (readme) {
                intro = content.lines().map(String::strip).filter(s -> s.length() >= 30 && s.length() <= 300)
                        .filter(s -> Character.isLetter(s.charAt(0)) && !s.matches(".*[<>\\[\\]].*")).findFirst().orElse("");
            } else {
                for (String token : List.of("spring-boot", "junit", "react", "typescript", "kotlin", "playwright",
                        "postgresql", "mongodb", "hibernate", "kafka")) {
                    if (Pattern.compile("(?i)\\b" + Pattern.quote(token) + "\\b").matcher(content).find())
                        signals.add(name + " · " + token);
                }
            }
        }
        var result = new Inspection(id, sha, intro, languages, List.copyOf(files), List.copyOf(signals),
                release, homepage, fork, partial);
        synchronized (revisions) {
            if (revisions.size() >= 24) revisions.remove(revisions.keySet().iterator().next());
            revisions.put(key, result);
        }
        return result;
    }

    private JsonNode optional(long deadline, String path) {
        var response = get(api.resolve(path), deadline);
        if (response.statusCode() == 404) return json.createObjectNode();
        check(response, path);
        return parse(response.body());
    }

    private JsonNode required(long deadline, String path) {
        var response = get(api.resolve(path), deadline);
        if (response.statusCode() == 404) throw new ImportException("Not found: " + path, Kind.NOT_FOUND);
        check(response, path);
        return parse(response.body());
    }

    static String uniqueId(String name, Set<String> used) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.isEmpty()) {
            base = "repo";
        }
        if (base.length() > 60) {
            base = base.substring(0, 60).replaceAll("-+$", "");
        }
        String id = base;
        for (int n = 2; !used.add(id); n++) {
            id = base + "-" + n;
        }
        return id;
    }

    private static Duration remaining(long deadline) {
        long left = deadline - System.nanoTime();
        if (left <= 0) throw new ImportException("GitHub request budget exhausted", Kind.UNAVAILABLE);
        return Duration.ofNanos(Math.min(left, Duration.ofSeconds(30).toNanos()));
    }

    private HttpResponse<String> get(URI uri, long deadline) {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(remaining(deadline))
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "proofstack")
                .GET();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        try {
            var handler = HttpResponse.BodyHandlers.limiting(
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), 4L * 1024 * 1024);
            var message = request.build();
            var response = http.send(message, handler);
            if (Set.of(502, 503, 504).contains(response.statusCode())
                    && response.headers().firstValue("Retry-After").isEmpty()) {
                Thread.sleep(400);
                return http.send(request.timeout(remaining(deadline)).build(), handler);
            }
            return response;
        } catch (HttpTimeoutException e) {
            throw new ImportException("GitHub did not answer in time", Kind.UNAVAILABLE, e);
        } catch (IOException e) {
            throw new ImportException("cannot reach GitHub at " + api.getHost(), Kind.UNAVAILABLE, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ImportException("interrupted", Kind.UNAVAILABLE, e);
        }
    }

    private void check(HttpResponse<String> response, String account) {
        int status = response.statusCode();
        if (status == 200) {
            return;
        }
        if (status == 404) {
            throw new ImportException("GitHub user '" + account + "' not found", Kind.NOT_FOUND);
        }
        boolean rateLimited = status == 429 || (status == 403
                && response.headers().firstValue("x-ratelimit-remaining").map("0"::equals).orElse(false));
        if (rateLimited) {
            throw new ImportException("GitHub rate limit reached"
                    + (token == null ? "; set GITHUB_TOKEN to raise the limit" : ""), Kind.RATE_LIMITED);
        }
        if (status == 401) {
            throw new ImportException("GitHub rejected the token in GITHUB_TOKEN", Kind.UNAVAILABLE);
        }
        throw new ImportException("GitHub answered HTTP " + status, Kind.UNAVAILABLE);
    }

    private Optional<URI> nextPage(HttpResponse<String> response) {
        return response.headers().firstValue("link").flatMap(link -> {
            Matcher m = NEXT.matcher(link);
            if (!m.find()) {
                return Optional.empty();
            }
            URI uri = URI.create(m.group(1));
            boolean sameOrigin = api.getScheme().equalsIgnoreCase(uri.getScheme())
                    && api.getAuthority().equalsIgnoreCase(uri.getAuthority());
            return sameOrigin ? Optional.of(uri) : Optional.empty();
        });
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (JacksonException e) {
            throw new ImportException("GitHub returned invalid JSON", Kind.UNAVAILABLE, e);
        }
    }
}

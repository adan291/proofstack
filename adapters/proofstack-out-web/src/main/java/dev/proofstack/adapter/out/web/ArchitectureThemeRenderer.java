package dev.proofstack.adapter.out.web;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;

import dev.proofstack.adapter.out.web.PortfolioView.EducationView;
import dev.proofstack.adapter.out.web.PortfolioView.EvidenceView;
import dev.proofstack.adapter.out.web.PortfolioView.ExperienceView;
import dev.proofstack.adapter.out.web.PortfolioView.LabView;
import dev.proofstack.adapter.out.web.PortfolioView.LinkView;
import dev.proofstack.adapter.out.web.PortfolioView.NodeView;
import dev.proofstack.adapter.out.web.PortfolioView.PersonView;
import dev.proofstack.adapter.out.web.PortfolioView.ProjectView;
import dev.proofstack.core.domain.ArchitectureMap;
import dev.proofstack.core.domain.Area;
import dev.proofstack.core.domain.AreaNode;
import dev.proofstack.core.domain.Evidence;
import dev.proofstack.core.domain.Experience;
import dev.proofstack.core.domain.Link;
import dev.proofstack.core.domain.Period;
import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.domain.Project;
import dev.proofstack.core.domain.Skill;
import dev.proofstack.core.port.out.Artifact;
import dev.proofstack.core.port.out.PortfolioRenderer;

/**
 * Driven adapter: renders the "architecture" theme, a career shown as a system diagram.
 * Output is fully static: {@code index.html}, {@code styles.css}, {@code app.js}.
 */
public final class ArchitectureThemeRenderer implements PortfolioRenderer {

    private static final String THEME = "/themes/architecture/";
    private static final int FEATURED = 3;
    /** Preview image for link cards, 1200 x 627 as LinkedIn recommends. */
    public static final String PREVIEW_IMAGE = "preview.png";
    private static final int PREVIEW_TEXT = 200;

    private static final String BASE_CSP = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; base-uri 'none'; form-action 'none'";

    private final Template index;
    private final String styles;
    private final String script;
    private final URI assistantEndpoint;
    private final String cvHref;
    private final boolean projectPages;
    private final List<String> spotlight;
    private final java.nio.file.Path media;
    public enum Theme { architecture, minimal, bento, corporate, terminal, showcase }
    private final Map<String, String> alternates;
    private final URI siteUrl;

    public ArchitectureThemeRenderer() {
        this(null);
    }

    /**
     * @param assistantBaseUrl base URL of the optional ask service (ADR-007), or {@code null} for none.
     *                         Must be https; plain http is only accepted for localhost development.
     */
    public ArchitectureThemeRenderer(URI assistantBaseUrl) {
        this(assistantBaseUrl, null);
    }

    /**
     * @param assistantBaseUrl see {@link #ArchitectureThemeRenderer(URI)}
     * @param cvHref           relative path of the CV published with the site (e.g. {@code cv/cv.pdf}), or {@code null}
     */
    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref) {
        this(assistantBaseUrl, cvHref, Map.of());
    }

    /**
     * @param alternates same portfolio in other languages: language tag (e.g. {@code en}) to a relative link
     *                   (e.g. {@code en/} or {@code ../}). Shown as a language switch and as {@code hreflang} links.
     */
    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref, Map<String, String> alternates) {
        this(assistantBaseUrl, cvHref, alternates, null);
    }

    /**
     * @param siteUrl public https address of this page (e.g. {@code https://ada.github.io/portfolio/}), or {@code null}.
     *                With it the page gets a canonical link and Open Graph tags, so LinkedIn and others show a preview
     *                card; the image is {@value #PREVIEW_IMAGE} next to the page, made by whoever publishes the site.
     */
    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref, Map<String, String> alternates, URI siteUrl) {
        this(assistantBaseUrl, cvHref, alternates, siteUrl, false);
    }

    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref, Map<String, String> alternates, URI siteUrl,
                                     boolean projectPages) {
        this(assistantBaseUrl, cvHref, alternates, siteUrl, projectPages, Theme.architecture);
    }

    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref, Map<String, String> alternates, URI siteUrl,
                                     boolean projectPages, Theme theme) {
        this(assistantBaseUrl, cvHref, alternates, siteUrl, projectPages, theme, null);
    }

    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref, Map<String, String> alternates, URI siteUrl,
                                     boolean projectPages, Theme theme, java.nio.file.Path media) {
        this(assistantBaseUrl, cvHref, alternates, siteUrl, projectPages, theme, media, List.of());
    }

    public ArchitectureThemeRenderer(URI assistantBaseUrl, String cvHref, Map<String, String> alternates, URI siteUrl,
                                     boolean projectPages, Theme theme, java.nio.file.Path media, List<String> spotlight) {
        this.spotlight = List.copyOf(spotlight);
        if (spotlight.size() > 3 || spotlight.stream().distinct().count() != spotlight.size())
            throw new IllegalArgumentException("Select up to three distinct featured projects");
        if (media != null && !projectPages) throw new IllegalArgumentException("--media needs --project-pages");
        this.media = media;
        this.projectPages = projectPages;
        this.siteUrl = siteUrl == null ? null : siteUrl(siteUrl);
        this.alternates = validAlternates(alternates);
        this.assistantEndpoint = assistantBaseUrl == null ? null : askEndpoint(assistantBaseUrl);
        this.cvHref = cvHref == null ? null : relativeHref(cvHref);
        // escapeHTML(true) is the default; set explicitly because it is a security property of this adapter.
        Mustache.Compiler compiler = Mustache.compiler().escapeHTML(true).nullValue("");
        try (Reader reader = new InputStreamReader(resource("index.mustache"), StandardCharsets.UTF_8)) {
            this.index = compiler.compile(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        this.styles = text("styles.css") + (theme == Theme.architecture ? "" : "\n" + text(theme.name() + ".css"));
        this.script = text("app.js");
    }

    @Override
    public List<Artifact> render(Profile profile) {
        PortfolioView view = toView(profile);
        var files = new java.util.ArrayList<>(List.of(
                new Artifact("index.html", index.execute(view)),
                new Artifact("styles.css", styles),
                new Artifact("app.js", script)));
        if (projectPages) {
            var template = Mustache.compiler().escapeHTML(true).nullValue("").emptyStringIsFalse(true)
                    .compile(text("project.mustache"));
            var gallery = media == null ? Map.<String, List<ProjectMedia.Item>>of() :
                    ProjectMedia.read(media, profile, files);
            var pageNames = new java.util.HashSet<String>();
            for (var project : profile.projects()) {
                if (!pageNames.add(page(project).toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("Duplicate project path");

                var data = new java.util.HashMap<String,Object>();
                data.put("p", project);
                data.put("es", view.spanish());
                data.putAll(project.showcase());
                var items = gallery.getOrDefault(project.id(), List.of());
                data.put("items", items);
                if (siteUrl != null) items.stream().filter(item -> !item.video()).findFirst()
                        .ifPresent(item -> data.put("image", siteUrl.resolve(item.path()).toString()));
                data.put("related", profile.projects().stream().filter(other -> other != project)
                        .filter(other -> other.techStack().stream().anyMatch(project.techStack()::contains))
                        .limit(3).map(other -> new LinkView(other.name(), "../" + page(other))).toList());
                data.put("person", view.person());
                data.put("t", view.t());
                data.put("lang", view.lang());
                data.put("csp", view.csp());
                data.put("evidence", project.evidenceIds().stream().map(profile::evidence).flatMap(Optional::stream).toList());
                String path = page(project);
                if (siteUrl != null) data.put("url", siteUrl.resolve(path).toString());
                files.add(new Artifact(path, template.execute(data)));
            }
        }
        return List.copyOf(files);
    }

    private static String page(Project p) {
        if (!p.id().matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException("Invalid project page id " + p.id());
        return "projects/p-" + p.id() + ".html";
    }

    private static String family(String tech) {
        String base = tech.strip().replaceFirst("\\s+v?[0-9]+(?:\\.[0-9]+)*$", "");
        return switch (base.toLowerCase(Locale.ROOT)) {
            case "nodejs" -> "Node.js";
            case "k8s" -> "Kubernetes";
            case "postgres" -> "PostgreSQL";
            default -> base;
        };
    }

    private static List<String> examples(Profile profile, List<String> ids) {
        return ids.stream().map(profile::evidence).flatMap(Optional::stream)
                .map(Evidence::title).distinct().toList();
    }

    private List<PortfolioView.Technology> technologies(Profile profile, List<AreaNode> nodes) {
        var names = new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        profile.experience().forEach(e -> e.technologies().forEach(t -> names.add(family(t))));
        profile.projects().forEach(p -> p.techStack().forEach(t -> names.add(family(t))));
        profile.skills().forEach(s -> names.add(family(s.name())));
        return names.stream().map(name -> {
            var jobs = profile.experience().stream().filter(e -> e.technologies().stream().map(ArchitectureThemeRenderer::family).anyMatch(name::equalsIgnoreCase))
                    .map(e -> new PortfolioView.TechSource(e.company() + " · " + e.role(), "#job-" + e.id(),
                            false, examples(profile, e.evidenceIds()))).distinct().toList();
            var projects = profile.projects().stream().filter(p -> p.techStack().stream().map(ArchitectureThemeRenderer::family).anyMatch(name::equalsIgnoreCase))
                    .filter(p -> projectPages || mainArea(p, nodes) != null)
                    .map(p -> new PortfolioView.TechSource(p.name(), projectPages ? page(p) : "#" + projectAnchor(mainArea(p, nodes), p),
                            p.personal(), examples(profile, p.evidenceIds()))).toList();
            return new PortfolioView.Technology(name, jobs, projects);
        }).toList();
    }

    PortfolioView toView(Profile profile) {
        UiText t = UiText.forLanguage(profile.language());
        var p = profile.person();
        LinkView cv = cvHref == null ? null : new LinkView(cvHref.endsWith(".html")
                ? (profile.language().startsWith("es") ? "Ver CV" : "View CV") : t.downloadCv(), cvHref);
        PersonView person = new PersonView(p.name(), initials(p.name()), p.headline(), p.summary(), p.location(),
                p.email(), links(p.links()), cv, p.phone(), p.phone() == null ? null : "tel:" + p.phone().replaceAll("[^+0-9]", ""),
                p.contactMessage());

        List<AreaNode> areaNodes = ArchitectureMap.from(profile).nodes();
        List<NodeView> nodes = areaNodes.stream()
                .map(node -> node(node, areaNodes, profile, t))
                .toList();

        List<ExperienceView> experience = profile.experience().stream()
                .map(e -> new ExperienceView(e.id(), e.role(), e.company(), e.location(), period(e.period(), t),
                        e.highlights(), e.technologies()))
                .toList();

        List<EducationView> education = profile.education().stream()
                .map(e -> new EducationView(e.title(), e.institution(), period(e.period(), t), e.highlights()))
                .toList();

        PortfolioView.AssistantView assistant = assistantEndpoint == null ? null
                : new PortfolioView.AssistantView(assistantEndpoint.toString());
        String csp = assistantEndpoint == null ? BASE_CSP : BASE_CSP + "; connect-src " + origin(assistantEndpoint);
        List<PortfolioView.AlternateView> languages = alternates.entrySet().stream()
                .map(e -> new PortfolioView.AlternateView(e.getKey(), languageName(e.getKey()), e.getValue()))
                .toList();
        var top = spotlight.isEmpty() ? featured(profile).stream().limit(projectPages ? 3 : Long.MAX_VALUE).toList()
                : spotlight.stream().map(id -> profile.projects().stream().filter(pr -> pr.id().equals(id)).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Unknown featured project: " + id)))
                        .map(pr -> feature(pr, areaNodes)).toList();
        return new PortfolioView(profile.language(), t, csp, assistant, person, nodes, experience, education,
                top, technologies(profile, areaNodes),
                projectPages ? profile.projects().stream().map(pr -> new LinkView(pr.name(), page(pr))).toList() : List.of(),
                languages, currentRole(profile), certifications(profile, t), openGraph(profile),
                profile.languages().stream()
                        .map(l -> new PortfolioView.SpokenLanguageView(l.name(), l.level() == null ? "" : l.level(),
                                bars(languageStep(l.level()))))
                        .toList());
    }

    private PortfolioView.OpenGraphView openGraph(Profile profile) {
        if (siteUrl == null) {
            return null;
        }
        var p = profile.person();
        String text = p.summary() == null || p.summary().isBlank() || p.summary().startsWith("TODO") ? p.headline() : p.summary();
        return new PortfolioView.OpenGraphView(siteUrl.toString(), siteUrl.resolve(PREVIEW_IMAGE).toString(),
                p.name() + " · " + p.headline(), shorten(text.strip().replaceAll("\\s+", " "), PREVIEW_TEXT),
                "es".equals(profile.language()) ? "es_ES" : "en_US");
    }

    /** At most {@code max} characters, cut at a space and ended with an ellipsis. */
    static String shorten(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int cut = text.lastIndexOf(' ', max - 1);
        return text.substring(0, cut > max / 2 ? cut : max - 1).replaceAll("[\\s,.;:]+$", "") + "…";
    }

    /** Absolute https address of a folder, so relative names resolve inside it: the trailing slash is added. */
    static URI siteUrl(URI url) {
        String scheme = url.getScheme() == null ? "" : url.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("https") || url.getHost() == null || url.getUserInfo() != null || url.getQuery() != null
                || url.getFragment() != null) {
            throw new IllegalArgumentException("site URL must be https, without credentials, query or fragment: " + url);
        }
        String path = url.getRawPath() == null || url.getRawPath().isEmpty() ? "/" : url.getRawPath();
        return URI.create(scheme + "://" + url.getRawAuthority() + (path.endsWith("/") ? path : path + "/"));
    }

    static URI askEndpoint(URI base) {
        String scheme = base.getScheme() == null ? "" : base.getScheme().toLowerCase(Locale.ROOT);
        String host = base.getHost() == null ? "" : base.getHost().toLowerCase(Locale.ROOT);
        boolean local = host.equals("localhost") || host.equals("127.0.0.1");
        if (host.isEmpty() || !(scheme.equals("https") || (scheme.equals("http") && local))) {
            throw new IllegalArgumentException("assistant URL must be https (http only for localhost): " + base);
        }
        if (base.getUserInfo() != null || base.getQuery() != null || base.getFragment() != null) {
            throw new IllegalArgumentException("assistant URL must not contain credentials, query or fragment: " + base);
        }
        String path = base.getPath() == null ? "" : base.getPath().replaceAll("/+$", "");
        return URI.create(scheme + "://" + base.getRawAuthority() + path + "/api/ask");
    }

    /**
     * "Role · Company" of the job held now, so a visitor who lands on the projects first still sees where the
     * person works. Prefers a job that lists technologies; {@code null} when no job is ongoing.
     */
    static String currentRole(Profile profile) {
        return profile.experience().stream()
                .filter(Experience::current)
                .sorted(Comparator.comparingInt((Experience e) -> e.technologies().isEmpty() ? 1 : 0))
                .map(e -> e.role() + " · " + e.company())
                .findFirst().orElse(null);
    }

    /** In the order the author wrote them; issuer and date on one line, like the CV. */
    private static List<PortfolioView.CertificationView> certifications(Profile profile, UiText t) {
        return profile.certifications().stream()
                .map(c -> new PortfolioView.CertificationView(c.title(),
                        java.util.stream.Stream.of(c.issuer() == null ? "" : c.issuer(),
                                        c.issued() == null ? "" : c.issued().format(t.locale()))
                                .filter(s -> !s.isBlank()).collect(Collectors.joining(" · ")),
                        c.link() == null ? "" : c.link().url()))
                .toList();
    }

    /** Steps of the language meter: A1 to C2 (CEFR) and native. */
    static final int LANGUAGE_STEPS = 7;
    private static final java.util.regex.Pattern CEFR = java.util.regex.Pattern.compile("(?i)\\b([ABC])([12])\\b");
    private static final java.util.regex.Pattern NATIVE = java.util.regex.Pattern.compile(
            "(?iu)nativ|lengua materna|mother tongue|biling");

    /** 1 (A1) to 7 (native) when the level is on the scale, else 0: free text such as "Learning" gets no meter. */
    static int languageStep(String level) {
        if (level == null || level.isBlank()) {
            return 0;
        }
        if (NATIVE.matcher(level).find()) {
            return LANGUAGE_STEPS;
        }
        var m = CEFR.matcher(level);
        if (!m.find()) {
            return 0;
        }
        return (Character.toUpperCase(m.group(1).charAt(0)) - 'A') * 2 + Integer.parseInt(m.group(2));
    }

    private static List<PortfolioView.BarView> bars(int step) {
        return step == 0 ? List.of() : java.util.stream.IntStream.rangeClosed(1, LANGUAGE_STEPS)
                .mapToObj(i -> new PortfolioView.BarView(i <= step)).toList();
    }

    /** Name of a language in that same language, as a reader looks for it: "English", "Español". */
    static String languageName(String tag) {
        Locale locale = Locale.forLanguageTag(tag);
        String name = locale.getDisplayLanguage(locale);
        return name.isEmpty() ? tag : name.substring(0, 1).toUpperCase(locale) + name.substring(1);
    }

    /** Language tags like {@code en} or {@code pt-BR}; links relative to the page, {@code ../} allowed, no scheme or host. */
    static Map<String, String> validAlternates(Map<String, String> alternates) {
        Map<String, String> valid = new java.util.LinkedHashMap<>();
        alternates.forEach((lang, href) -> {
            String tag = lang == null ? "" : lang.strip();
            String link = href == null ? "" : href.strip();
            if (!tag.matches("[a-z]{2,3}(-[A-Za-z0-9]{2,8})*")) {
                throw new IllegalArgumentException("alternate language must be a tag like en or pt-BR: " + lang);
            }
            if (!link.matches("(\\.\\./)*([A-Za-z0-9][A-Za-z0-9_-]*(\\.[A-Za-z0-9_-]+)*/?)*")
                    || link.isEmpty() || link.matches(".*[^/]\\.\\..*")) {
                throw new IllegalArgumentException("alternate link must be relative, e.g. en/ or ../: " + href);
            }
            valid.put(tag, link);
        });
        return java.util.Collections.unmodifiableMap(valid);
    }

    /** Only a plain relative path inside the site: no scheme, no host, no {@code ..}, no query. */
    static String relativeHref(String href) {
        String value = href.strip();
        if (!value.matches("[A-Za-z0-9][A-Za-z0-9._/-]*") || ("/" + value + "/").contains("/../")) {
            throw new IllegalArgumentException("CV link must be a relative path inside the site, e.g. cv/cv.pdf: " + href);
        }
        return value;
    }

    private static String origin(URI uri) {
        return uri.getScheme() + "://" + uri.getRawAuthority();
    }

    /**
     * The area that holds a project's full card: the first of its own areas that is on the map, or, for a project
     * that only reaches the map through a lab, the first area it appears in. Every other area shows a short card.
     */
    static Area mainArea(Project p, List<AreaNode> nodes) {
        return p.areas().stream()
                .filter(a -> nodes.stream().anyMatch(n -> n.area() == a && n.projects().contains(p)))
                .findFirst()
                .orElseGet(() -> nodes.stream().filter(n -> n.projects().contains(p)).map(AreaNode::area)
                        .findFirst().orElse(null));
    }

    static String projectAnchor(Area area, Project p) {
        return "project-" + area.name().toLowerCase(Locale.ROOT) + "-" + p.id();
    }

    private static NodeView node(AreaNode node, List<AreaNode> nodes, Profile profile, UiText t) {
        List<String> stats = new ArrayList<>();
        count(stats, node.projects().size(), t.projectNoun());
        count(stats, node.evidence().size(), t.evidenceNoun());
        count(stats, node.labs().size(), t.labNoun());
        count(stats, node.skills().size(), t.skillNoun());

        return new NodeView(
                node.area().name().toLowerCase(Locale.ROOT),
                t.area(node.area()),
                String.join(" · ", stats),
                node.skills().stream().map(Skill::name).toList(),
                node.projects().stream().filter(p -> mainArea(p, nodes) == node.area())
                        .map(project -> project(project, node, profile, t)).toList(),
                node.projects().stream().filter(p -> mainArea(p, nodes) != node.area())
                        .map(p -> new PortfolioView.RelatedView(p.name(),
                                p.areaNotes().getOrDefault(node.area(), p.summary()),
                                p.areaNotes().containsKey(node.area()),
                                "#" + projectAnchor(mainArea(p, nodes), p), t.area(mainArea(p, nodes))))
                        .toList(),
                node.evidence().stream().map(e -> evidence(e, t)).toList(),
                node.labs().stream().map(l -> new LabView(l.name(), t.labType(l.type()), l.description())).toList());
    }

    /** Id of a project's full card, inside the panel of its main area. */
    static String projectAnchor(AreaNode node, Project p) {
        return projectAnchor(node.area(), p);
    }

    private static ProjectView project(Project p, AreaNode node, Profile profile, UiText t) {
        List<EvidenceView> evidence = p.evidenceIds().stream()
                .map(profile::evidence)
                .flatMap(Optional::stream)
                .map(e -> evidence(e, t))
                .toList();
        return new ProjectView(projectAnchor(node, p), p.name(), p.summary(), p.areaNotes().get(node.area()),
                result(p, profile), p.problem(),
                p.solution(), p.techStack(), p.learnings(), links(p.links()), evidence);
    }

    /**
     * The projects a visitor sees first: the ones the author marked as featured, in profile order. When none is
     * marked, the {@value #FEATURED} best documented ones (result, problem and solution, a link; ties keep profile
     * order). Each card is short and links to the full card in the first area panel that lists the project.
     */
    static List<PortfolioView.FeaturedView> featured(Profile profile) {
        List<Project> projects = profile.projects();
        List<Project> chosen = projects.stream().filter(Project::featured).toList();
        if (chosen.isEmpty()) {
            chosen = IntStream.range(0, projects.size()).boxed()
                    .sorted(Comparator.comparingInt((Integer i) -> -weight(projects.get(i), profile)))
                    .limit(FEATURED)
                    .map(projects::get)
                    .toList();
        }
        List<AreaNode> nodes = ArchitectureMap.from(profile).nodes();
        return chosen.stream().map(p -> feature(p, nodes)).toList();
    }

    private static PortfolioView.FeaturedView feature(Project p, List<AreaNode> nodes) {
        return new PortfolioView.FeaturedView(p.name(), p.summary(), links(p.links()),
                Optional.ofNullable(mainArea(p, nodes)).map(a -> "#" + projectAnchor(a, p)).orElse(null),
                p.techStack().stream().limit(3).toList());
    }

    private static int weight(Project p, Profile profile) {
        return (result(p, profile).isEmpty() ? 0 : 2) + (isBlank(p.problem()) || isBlank(p.solution()) ? 0 : 2)
                + (p.links().isEmpty() ? 0 : 1);
    }

    private static String result(Project p, Profile profile) {
        return p.evidenceIds().stream().map(profile::evidence).flatMap(Optional::stream)
                .map(Evidence::result).filter(r -> !isBlank(r)).findFirst().orElse("");
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static EvidenceView evidence(Evidence e, UiText t) {
        LinkView link = e.link() == null ? null : new LinkView(e.link().label(), e.link().url());
        return new EvidenceView(e.title(), t.category(e.category()), e.context(), e.action(), e.result(), link);
    }

    private static List<LinkView> links(List<Link> links) {
        return links.stream().map(l -> new LinkView(l.label(), l.url())).toList();
    }

    static String period(Period period, UiText t) {
        return period.format(t.locale(), t.present());
    }

    static String initials(String name) {
        return Arrays.stream(name.trim().split("\\s+"))
                .limit(2)
                .map(part -> part.substring(0, 1).toUpperCase(Locale.ROOT))
                .collect(Collectors.joining());
    }

    private static void count(List<String> stats, int n, UiText.Noun noun) {
        if (n > 0) {
            stats.add(noun.count(n));
        }
    }

    private static InputStream resource(String name) {
        InputStream in = ArchitectureThemeRenderer.class.getResourceAsStream(THEME + name);
        if (in == null) {
            throw new IllegalStateException("Missing theme resource " + THEME + name);
        }
        return in;
    }

    private static String text(String name) {
        try (InputStream in = resource(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

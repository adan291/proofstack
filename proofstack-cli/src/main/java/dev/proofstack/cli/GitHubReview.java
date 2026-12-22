package dev.proofstack.cli;

import dev.proofstack.adapter.in.github.GitHubProjectSource;
import dev.proofstack.adapter.in.github.GitHubProjectSource.Repository;
import dev.proofstack.adapter.yaml.YamlProfileSource;
import dev.proofstack.adapter.yaml.YamlProfileWriter;
import dev.proofstack.core.domain.Link;
import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.domain.Project;
import dev.proofstack.core.port.out.ImportException;
import picocli.CommandLine.*;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;

/** A reviewable draft, never an in-place edit. Only upstream facts go in the public baseline. */
@Command(name = "review-github", description = "Compare existing projects with public GitHub metadata in a fresh directory")
final class GitHubReview implements Callable<Integer> {
    @ParentCommand ProofstackCli parent;
    @Parameters(index = "0") Path profile;
    @Option(names = "--out", required = true) Path output;
    @Option(names = "--account") String fallback;
    @Option(names = "--associate", paramLabel = "PROJECT_ID=GITHUB_ID",
            description = "Explicitly link an older project to a known public GitHub ID in the review draft only")
    Map<String, String> associations = new TreeMap<>();
    @Spec picocli.CommandLine.Model.CommandSpec spec;

    static final String BASE = "github-baseline.tsv";

    @Override public Integer call() {
        var out = spec.commandLine().getOut();
        try {
            Profile local = new YamlProfileSource().load(profile);
            String owner = local.person().links().stream().map(l -> SetupCommand.gitHubUserOf(l.url()))
                    .filter(java.util.Objects::nonNull).findFirst().orElse(fallback);
            var ignored = GitHubIgnore.read(GitHubIgnore.fileFor(profile));
            var remote = GitHubProjectSource.fromEnvironment(parent.env()).repositories(owner, false).stream()
                    .filter(r -> !ignored.contains(r.project().name().toLowerCase(Locale.ROOT))).toList();
            var state = profile.resolveSibling(BASE);
            var before = Files.exists(state) ? Files.readAllLines(state) : List.<String>of();
            var next = review(local, remote, associate(local, remote, before, associations), out);
            Files.createDirectory(output);
            if (!next.profile().equals(local)) new YamlProfileWriter().write(next.profile(), output.resolve("profile.yaml"), false);
            if (!before.equals(next.rows())) Files.write(output.resolve(BASE), next.rows());
            return 0;
        } catch (IOException | java.io.UncheckedIOException | ImportException | IllegalArgumentException
                 | dev.proofstack.core.domain.ProfileValidationException ex) {
            spec.commandLine().getErr().println(ex.getMessage());
            return 2;
        }
    }

    static List<String> associate(Profile local, List<Repository> remote, List<String> before, Map<String,String> selected) {
        var rows = new ArrayList<>(before);
        for (var entry : selected.entrySet()) {
            var id = entry.getKey();
            var upstream = remote.stream().filter(r -> r.id().equals(entry.getValue())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown public GitHub ID for " + id));
            var project = local.projects().stream().filter(p -> p.id().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown local project " + id));
            var links = project.links().stream().map(Link::url)
                    .filter(u -> u.matches("https://github\\.com/[\\w-]+/[\\w.-]+/?")).toList();
            if (links.size() != 1 || upstream.project().links().isEmpty()
                    || rows.stream().anyMatch(row -> row.startsWith(upstream.id() + "\t") || row.contains("\t" + id + "\t")))
                throw new IllegalArgumentException("Missing, ambiguous or already associated repository for " + id);
            var prior = links.getFirst();
            var current = upstream.project().links().getFirst().url();
            if (!current.startsWith("https://github.com/") || local.projects().stream().filter(p -> !p.id().equals(id))
                    .flatMap(p -> p.links().stream()).anyMatch(link -> sameRepo(link.url(), prior) || sameRepo(link.url(), current))
                    || remote.stream().filter(r -> !r.id().equals(upstream.id())).flatMap(r -> r.project().links().stream())
                    .anyMatch(link -> sameRepo(link.url(), prior)))
                throw new IllegalArgumentException("Conflicting repository association for " + id);
            rows.add(String.join("\t", upstream.id(), id, prior, upstream.project().name(),
                    upstream.project().summary().replaceAll("[\\r\\n\\t]+", " ")));
        }
        return rows;
    }

    record Review(Profile profile, List<String> rows) {}

    static Review review(Profile local, List<Repository> remote, List<String> before, PrintWriter out) {
        Map<String,String> rows = new TreeMap<>();
        for (String line : before) {
            var fields = line.split("\t", -1);
            if (fields.length != 5 || !fields[0].matches("[0-9]+") || rows.put(fields[0], line) != null)
                throw new IllegalArgumentException("Invalid GitHub baseline");
        }
        var projects = new ArrayList<>(local.projects());
        var matched = new java.util.HashSet<String>();
        for (Repository repo : remote) {
            var upstream = repo.project();
            if (!repo.id().matches("[0-9]+") || upstream.links().isEmpty()) continue;
            String url = upstream.links().getFirst().url();
            if (!url.startsWith("https://github.com/")) continue;
            var old = rows.get(repo.id());
            String[] previous = old == null ? null : old.split("\t", -1);
            String priorUrl = previous == null ? url : previous[2];
            var matches = projects.stream().filter(p -> p.links().stream()
                    .anyMatch(l -> sameRepo(l.url(), priorUrl) || sameRepo(l.url(), url))).toList();
            if (matches.size() != 1) continue;
            Project p = matches.getFirst();
            if (previous != null && !previous[1].equals(p.id())) continue;
            if (!matched.add(p.id())) continue;
            String summary = upstream.summary().replaceAll("[\\r\\n\\t]+", " ");
            String row = String.join("\t", repo.id(), p.id(), url, upstream.name(), summary);
            rows.put(repo.id(), row);
            if (previous == null || old.equals(row)) continue;
            String name = choose(p.id(), "name", previous[3], p.name(), upstream.name(), out);
            String text = summary.startsWith("TODO") ? p.summary()
                    : choose(p.id(), "summary", previous[4], p.summary(), summary, out);
            var links = p.links().stream().map(l -> !priorUrl.equals(url) && sameRepo(l.url(), priorUrl)
                    ? new Link(l.label(), url) : l).toList();
            if (!links.equals(p.links())) out.println("- " + p.id() + " · GitHub URL");
            projects.set(projects.indexOf(p), new Project(p.id(), name, text, p.problem(), p.solution(), p.techStack(),
                    p.learnings(), links, p.areas(), p.evidenceIds(), p.featured(), p.areaNotes(), p.personal(), p.showcase()));
        }
        return new Review(new Profile(local.language(), local.person(), local.experience(), local.education(),
                projects, local.skills(), local.evidence(), local.labs(), local.languages(), local.certifications()),
                List.copyOf(rows.values()));
    }

    private static boolean sameRepo(String a, String b) {
        return a.replaceFirst("(\\.git)?/*$", "").equalsIgnoreCase(b.replaceFirst("(\\.git)?/*$", ""));
    }

    private static String choose(String id, String field, String base, String local, String remote, PrintWriter out) {
        if (base.equals(remote) || local.equals(remote)) return local;
        boolean conflict = !base.equals(local);
        out.println("- " + id + " · " + field + (conflict ? " · conflict, kept local" : " · proposed update"));
        return conflict ? local : remote;
    }
}

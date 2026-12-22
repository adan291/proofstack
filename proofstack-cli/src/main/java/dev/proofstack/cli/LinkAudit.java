package dev.proofstack.cli;

import dev.proofstack.core.domain.Profile;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Offline checks for generated HTML. Remote checks require an explicit CLI request. */
final class LinkAudit {
    private static final Pattern ATTRIBUTE = Pattern.compile("(?i)\\s(href|src|id)=[\"']([^\"']*)[\"']");
    private final PrintWriter out;
    int errors;
    int warnings;

    LinkAudit(PrintWriter out) { this.out = out; }

    private void error(String msg) { errors++; out.println("ERROR " + msg); }
    private void warn(String msg) { warnings++; out.println("WARN " + msg); }

    void site(Path root) {
        Path base = root.toAbsolutePath().normalize();
        if (!Files.isDirectory(base) || Files.isSymbolicLink(base)) {
            error("Invalid site: " + base);
            return;
        }
        var files = new HashSet<Path>();
        var ids = new HashSet<String>();
        var links = new java.util.ArrayList<java.util.Map.Entry<Path, String>>();
        try (var tree = Files.walk(base)) {
            for (Path file : tree.sorted().toList()) {
                if (Files.isSymbolicLink(file)) { error("Symbolic link: " + file); continue; }
                if (Files.isDirectory(file)) continue;
                String name = base.relativize(file).toString();
                if (Files.size(file) == 0 || !name.matches("(?i).+\\.(html|css|js|md|pdf|docx|png|jpg|webp|svg|ico|woff2|gif|webm|mp4)")) {
                    error("Unexpected or empty file: " + name);
                }
                files.add(file);
                out.println("PUBLIC " + name + " (" + Files.size(file) + " bytes)");
                if (!name.endsWith(".html")) continue;
                var m = ATTRIBUTE.matcher(Files.readString(file));
                while (m.find()) {
                    if (m.group(1).equalsIgnoreCase("id")) ids.add(file + "#" + m.group(2));
                    else links.add(java.util.Map.entry(file, m.group(2)));
                }
            }
        } catch (IOException e) { error(e.getMessage()); return; }
        if (!files.contains(base.resolve("index.html"))) error("Missing index.html");
        for (var link : links) {
            Path from = link.getKey();
            String raw = link.getValue().replace("&amp;", "&");
            try {
                URI uri = URI.create(raw);
                if (uri.isAbsolute() || uri.getRawAuthority() != null) continue;
                String path = uri.getPath();
                Path dest = path.isEmpty() ? from : path.startsWith("/")
                        ? base.resolve(path.substring(1)) : from.getParent().resolve(path);
                dest = dest.normalize();
                if (path.endsWith("/") || files.contains(dest.resolve("index.html"))) dest = dest.resolve("index.html");
                String fragment = uri.getFragment();
                if (!files.contains(dest) || (fragment != null && !fragment.isEmpty()
                        && dest.toString().endsWith(".html") && !ids.contains(dest + "#" + fragment))) {
                    error(base.relativize(from) + " -> " + raw);
                }
            } catch (IllegalArgumentException ex) { error("Invalid link: " + raw); }
        }
    }

    void external(Profile p) {
        Set<String> urls = new LinkedHashSet<>();
        p.person().links().forEach(l -> urls.add(l.url()));
        p.projects().forEach(pr -> pr.links().forEach(l -> urls.add(l.url())));
        p.certifications().forEach(c -> { if (c.link() != null) urls.add(c.link().url()); });
        p.evidence().forEach(e -> { if (e.link() != null) urls.add(e.link().url()); });
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()) {
            for (String url : urls) {
                if (!url.startsWith("https://")) continue;
                try {
                    var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(6))
                            .HEAD().build();
                    int code = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                    if (code == 404 || code == 410) error(code + " " + url);
                    else if (code >= 300) warn("Review " + code + " " + url);
                    else out.println("OK " + url);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    error("Interrupted");
                    return;
                } catch (IOException | IllegalArgumentException ex) { warn("Unverified " + url); }
            }
        }
    }
}

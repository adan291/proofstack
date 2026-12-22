package dev.proofstack.adapter.out.web;

import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.port.out.Artifact;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** An explicit manifest, never recursive copying of the profile folder. */
final class ProjectMedia {
    record Item(String path, String alt, boolean video) {
        public boolean gif() { return path.endsWith(".gif"); }
    }

    static Map<String, List<Item>> read(Path dir, Profile profile, List<Artifact> files) {
        Map<String, List<Item>> items = new LinkedHashMap<>();
        long total = 0;
        try {
            var manifest = dir.resolve("gallery.tsv");
            if (Files.isSymbolicLink(manifest) || Files.size(manifest) > 65536)
                throw new IllegalArgumentException("Invalid gallery.tsv");
            var ids = profile.projects().stream().map(p -> p.id()).toList();
            var seen = new java.util.HashSet<String>();
            for (String line : Files.readAllLines(manifest)) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] parts = line.split("\t", 3);
                if (parts.length != 3 || !ids.contains(parts[0]) || parts[2].isBlank()
                        || !parts[1].matches("[a-zA-Z0-9_-]+\\.(png|webp|jpg|gif|mp4|webm)"))
                    throw new IllegalArgumentException("Expected project ID, local media file and description in gallery.tsv");
                String name = parts[1];
                var source = dir.resolve(name);
                var path = "media/" + name;
                if (Files.isSymbolicLink(source) || !Files.isRegularFile(source))
                    throw new IllegalArgumentException("Invalid media file: " + name);
                if (seen.add(name.toLowerCase(java.util.Locale.ROOT))) {
                    total += Files.size(source);
                    if (total > 32L * 1024 * 1024) throw new IllegalArgumentException("Gallery exceeds 32 MiB");
                    var bytes = Files.readAllBytes(source);
                    if (!valid(name, bytes)) throw new IllegalArgumentException("Unexpected file type: " + name);
                    files.add(Artifact.binary(path, bytes));
                } else if (files.stream().noneMatch(a -> a.relativePath().equals(path))) {
                    throw new IllegalArgumentException("Ambiguous media filename: " + name);
                }
                items.computeIfAbsent(parts[0], k -> new ArrayList<>()).add(
                        new Item(path, parts[2].strip(), name.endsWith(".mp4") || name.endsWith(".webm")));
            }
            return items;
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static boolean valid(String name, byte[] bytes) {
        if (bytes.length < 12) return false;
        String head = new String(bytes, 0, 12, java.nio.charset.StandardCharsets.ISO_8859_1);
        return switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "jpg" -> head.startsWith("\u00ff\u00d8\u00ff");
            case "png" -> head.startsWith("\u0089PNG\r\n\u001a\n");
            case "webp" -> head.startsWith("RIFF") && head.endsWith("WEBP");
            case "gif" -> head.startsWith("GIF87a") || head.startsWith("GIF89a");
            case "mp4" -> head.startsWith("ftyp", 4);
            case "webm" -> head.startsWith("\u001aE\u00df\u00a3");
            default -> false;
        };
    }
}

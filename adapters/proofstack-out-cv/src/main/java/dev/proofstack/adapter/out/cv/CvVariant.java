package dev.proofstack.adapter.out.cv;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import dev.proofstack.core.domain.Profile;

/** Presentation choices live outside the profile and never change its facts. */
public record CvVariant(List<Section> sections, List<String> pinned, List<String> excluded,
                        int bullets, String headline, String summary, String style, String preferredLink,
                        String evidence, List<String> jobs, String accent, String font,
                        int margin, String density, String dates, String qr, String photo) {
    public enum Section { PROFILE, SKILLS, EXPERIENCE, OTHER, PROJECTS, EDUCATION, CERTIFICATIONS, LANGUAGES }

    public CvVariant {
        sections = List.copyOf(sections);
        jobs = List.copyOf(jobs);
        if (!accent.isEmpty() && !accent.matches("#[0-9a-fA-F]{6}")) throw new IllegalArgumentException("Invalid accent");
        if (!Set.of("", "Arial", "Georgia", "Calibri", "Verdana").contains(font)) throw new IllegalArgumentException("Invalid font");
        if (margin != 0 && (margin < 10 || margin > 25)) throw new IllegalArgumentException("Use margins of 10–25 mm");
        if (!Set.of("", "compact", "relaxed").contains(density)) throw new IllegalArgumentException("Invalid density");
        if (!Set.of("", "year", "iso").contains(dates)) throw new IllegalArgumentException("Invalid date format");
        pinned = List.copyOf(pinned);
        excluded = List.copyOf(excluded);
        if (sections.isEmpty() || sections.stream().distinct().count() != sections.size())
            throw new IllegalArgumentException("Expected a non-empty list of distinct sections");
        if (bullets < 0) throw new IllegalArgumentException("Negative bullet limit");
        if (!Set.of("classic", "developer", "modern", "minimal", "junior", "executive").contains(style))
            throw new IllegalArgumentException("Unknown style: " + style);
        if (pinned.stream().anyMatch(excluded::contains)) throw new IllegalArgumentException("Pinned project excluded");
    }

    public static CvVariant defaults() { return from(new Properties()); }

    public static CvVariant from(Properties p) {
        for (String key : p.stringPropertyNames()) {
            if (!Set.of("sections", "pin", "exclude", "bullets", "headline", "summary", "style", "link",
                    "evidence", "projects", "focus", "jobs", "accent", "font", "margin", "density", "dates", "qr", "photo").contains(key)) throw new IllegalArgumentException("Unknown CV option: " + key);
        }
        var order = p.containsKey("sections") ? list(p, "sections").stream()
                .map(s -> Section.valueOf(s.toUpperCase(Locale.ROOT))).toList() : List.of(Section.values());
        return new CvVariant(order, list(p, "pin"), list(p, "exclude"),
                Integer.parseInt(p.getProperty("bullets", "2147483647")), p.getProperty("headline", "").strip(),
                p.getProperty("summary", "").strip(), p.getProperty("style", "developer"),
                p.getProperty("link", ""), p.getProperty("evidence", ""), list(p, "jobs"),
                p.getProperty("accent", ""), p.getProperty("font", ""), Integer.parseInt(p.getProperty("margin", "0")),
                p.getProperty("density", ""), p.getProperty("dates", ""), p.getProperty("qr", ""), p.getProperty("photo", ""));
    }

    private static List<String> list(Properties p, String key) {
        return Arrays.stream(p.getProperty(key, "").split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
    }

    void validate(Profile profile) {
        var ids = profile.projects().stream().map(pr -> pr.id()).toList();
        for (var id : java.util.stream.Stream.concat(pinned.stream(), excluded.stream()).toList()) {
            if (!ids.contains(id)) throw new IllegalArgumentException("Unknown project: " + id);
        }
        for (String id : jobs) {
            if (profile.experience().stream().noneMatch(e -> e.id().equals(id)))
                throw new IllegalArgumentException("Unknown job: " + id);
        }
        if (!evidence.isEmpty() && profile.evidence(evidence).isEmpty())
            throw new IllegalArgumentException("Unknown evidence: " + evidence);
    }

    int rank(String id) {
        int index = pinned.indexOf(id);
        return index < 0 ? pinned.size() : index;
    }
}

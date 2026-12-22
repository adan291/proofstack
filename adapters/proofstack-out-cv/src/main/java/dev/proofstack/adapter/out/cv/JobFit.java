package dev.proofstack.adapter.out.cv;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import dev.proofstack.core.domain.Profile;

/**
 * How a profile lines up with a job posting.
 *
 * @param matched terms the posting uses and the profile also uses, most frequent first
 * @param gaps    terms the posting stresses (twice or more, or technical on their face) that the profile never
 *                mentions. A heuristic to review by hand: it can include ordinary words, and a gap is only a real
 *                gap if you actually have the skill.
 */
public record JobFit(List<String> matched, List<String> gaps) {

    private static final int MAX_LISTED = 20;
    private static final int MIN_REPEATS = 2;

    public static JobFit of(Profile profile, JobOffer offer) {
        Set<String> vocabulary = vocabulary(profile);
        for (var term : offer.terms().keySet()) {
            if (!JobOffer.languageRequirement(term)) continue;
            vocabulary.remove(term);
            var pair = term.split(" ");
            if (profile.languages().stream().anyMatch(l -> JobOffer.language(l.name()).equals(pair[0])
                    && l.level() != null && satisfies(l.level(), pair[1]))) vocabulary.add(term);
        }
        Comparator<Map.Entry<String, Integer>> byFrequency =
                Comparator.<Map.Entry<String,Integer>>comparingInt(e ->
                        "required".equals(offer.priorities().get(e.getKey())) ? 0 : 1)
                        .thenComparingInt(e -> JobOffer.looksTechnical(e.getKey()) ? 0 : 1)
                        .thenComparing(Map.Entry.<String, Integer>comparingByValue().reversed())
                        .thenComparing(Map.Entry.comparingByKey());
        List<String> matched = offer.terms().entrySet().stream()
                .filter(e -> vocabulary.contains(e.getKey()))
                .sorted(byFrequency).map(Map.Entry::getKey).limit(MAX_LISTED).toList();
        List<String> gaps = offer.terms().entrySet().stream()
                .filter(e -> !vocabulary.contains(e.getKey()))
                .filter(e -> e.getValue() >= MIN_REPEATS || JobOffer.looksTechnical(e.getKey()))
                .sorted(byFrequency).map(Map.Entry::getKey).limit(MAX_LISTED).toList();
        return new JobFit(matched, gaps);
    }

    /**
     * Every normalised word the profile says anywhere a reader can see it: headline and summary, skills, jobs,
     * education, projects, evidence, labs, languages and certifications. A word in any of them is not a gap. Only
     * the matching of projects for ordering ({@link #projectWords}) is narrower.
     */
    static Set<String> vocabulary(Profile profile) {
        Set<String> words = new HashSet<>();
        add(words, profile.person().headline(), profile.person().summary());
        profile.skills().forEach(s -> add(words, s.name()));
        profile.experience().forEach(e -> {
            add(words, e.role(), e.company());
            e.highlights().forEach(h -> add(words, h));
            e.technologies().forEach(t -> add(words, t));
        });
        profile.education().forEach(e -> {
            add(words, e.title(), e.institution());
            e.highlights().forEach(h -> add(words, h));
        });
        profile.projects().forEach(p -> words.addAll(projectWords(p)));
        profile.evidence().forEach(e -> add(words, e.title(), e.context(), e.action(), e.result()));
        profile.labs().forEach(l -> add(words, l.name(), l.description()));
        profile.languages().forEach(l -> add(words, l.name(), l.level()));
        profile.certifications().forEach(c -> add(words, c.title(), c.issuer()));
        return words;
    }

    private static boolean satisfies(String level, String target) {
        int wanted = JobOffer.LEVELS.indexOf(target);
        return JobOffer.tokens(level).stream().anyMatch(t -> JobOffer.LEVELS.indexOf(t) >= wanted);
    }

    public record Row(String term, String priority, String source, String status, String proposal,
                      String location, String projectId) {}

    public List<Row> review(Profile profile, String markdown, JobOffer offer) {
        var locations = new java.util.HashMap<String,String>();
        String heading = "Cabecera";
        int number = 0;
        for (String line : markdown.lines().toList()) {
            number++;
            if (line.startsWith("## ")) heading = line.substring(3);
            for (String token : JobOffer.tokens(line.replaceAll("\\]\\([^)]*\\)", "]"))) {
                locations.putIfAbsent(token, heading + " · " + number);
                if (JobOffer.languageRequirement(token)) {
                    String[] pair = token.split(" ");
                    for (String level : JobOffer.LEVELS) {
                        if (satisfies(pair[1], level)) locations.putIfAbsent(pair[0] + " " + level, heading + " · " + number);
                    }
                }
            }
        }
        return Stream.concat(matched.stream(), gaps.stream()).map(term -> {
            var labels = new java.util.LinkedHashSet<String>();
            String projectId = "";
            boolean supported = false;
            for (var job : profile.experience()) {
                if (job.technologies().stream().anyMatch(t -> JobOffer.tokens(t).contains(term))
                        || job.highlights().stream().anyMatch(h -> JobOffer.tokens(h).contains(term))) {
                    labels.add("Empleo · " + job.company());
                }
            }
            for (var pr : profile.projects()) {
                if (projectWords(pr).contains(term)) {
                    labels.add((pr.personal() ? "Proyecto personal · " : "Proyecto · ") + pr.name());
                    if (projectId.isEmpty()) projectId = pr.id();
                }
            }
            for (var e : profile.evidence()) {
                if (JobOffer.tokens(e.action() + " " + e.result()).contains(term)
                        && !e.result().contains("TODO") && !e.action().contains("TODO")) {
                    labels.add("Evidencia · " + e.title());
                    supported = true;
                }
            }
            for (var l : profile.languages()) {
                if (JobOffer.languageRequirement(term) && term.startsWith(JobOffer.language(l.name()) + " "))
                    labels.add(l.name() + " " + (l.level() == null ? "sin nivel" : l.level()));
            }
            boolean missing = gaps.contains(term);
            String location = locations.getOrDefault(term, "");
            String status = missing ? "Sin evidencia suficiente" : supported ? "Con evidencia" : "Mencionado";
            String suggestion = missing ? "¿Tienes experiencia o acreditación que puedas documentar?"
                    : location.isEmpty() ? "Valora incluir la fuente en esta versión"
                    : supported ? "Revisa la relación entre la acción y el resultado" : "Describe un caso y su resultado";
            return new Row(term, offer.priorities().getOrDefault(term, "unspecified"),
                    labels.isEmpty() ? (missing ? "Sin coincidencia" : "Perfil") : String.join(", ", labels),
                    status, suggestion, location.isEmpty() ? "No incluido" : location, projectId);
        }).toList();
    }

    public List<String> explain(Profile profile, String markdown, JobOffer offer) {
        return review(profile, markdown, offer).stream().map(r -> String.join(" | ", r.term(), r.priority(),
                r.source(), r.status(), r.proposal(), r.location())).toList();
    }

    private static void add(Set<String> words, String... texts) {
        Stream.of(texts).filter(s -> s != null).forEach(s -> words.addAll(JobOffer.tokens(s)));
    }

    static Set<String> projectWords(dev.proofstack.core.domain.Project p) {
        Set<String> words = new HashSet<>();
        Stream.of(p.name(), p.summary(), p.problem(), p.solution())
                .filter(s -> s != null)
                .forEach(s -> words.addAll(JobOffer.tokens(s)));
        add(words, p.showcase().get("contribution"), p.showcase().get("decision"));
        Stream.concat(p.techStack().stream(), p.learnings().stream()).forEach(s -> words.addAll(JobOffer.tokens(s)));
        return words;
    }
}

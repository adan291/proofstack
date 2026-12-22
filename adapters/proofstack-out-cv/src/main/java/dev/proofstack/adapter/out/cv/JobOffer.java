package dev.proofstack.adapter.out.cv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of a job posting, counted. Deterministic keyword matching, not a model: it can rank what the profile
 * already proves, but it can never add something the profile does not say.
 *
 * @param terms normalised term (lowercase, no accents) to how many times the posting uses it
 */
public record JobOffer(Map<String, Integer> terms, Map<String, String> priorities) {
    public JobOffer(Map<String, Integer> terms) {
        this(terms, Map.of());
    }

    /** A posting longer than this is not a posting; refuse it instead of silently truncating. */
    public static final int MAX_CHARS = 100_000;

    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N}+#.]*");

    private static final Set<String> STOP = Set.of(
            // español
            "de", "la", "el", "en", "y", "a", "los", "las", "un", "una", "unos", "unas", "del", "al", "con", "para",
            "por", "que", "se", "su", "sus", "es", "son", "como", "o", "u", "e", "lo", "le", "les", "no", "mas",
            "sobre", "entre", "desde", "hasta", "tambien", "ser", "estar", "tener", "hay", "esta", "este", "esto",
            "estos", "estas", "ese", "esa", "nuestro", "nuestra", "nuestros", "tu", "tus", "te", "si", "sin", "muy",
            "ya", "pero", "cada", "otros", "otras", "otro", "otra", "tipo", "anos", "experiencia", "equipo", "trabajo",
            "empresa", "puesto", "oferta", "buscamos", "ofrecemos", "requisitos", "valorable", "valorables",
            "conocimientos", "capacidad", "persona", "personas", "incorporacion", "funciones", "perfil", "nivel",
            "formacion", "dia", "dias", "salario", "jornada", "contrato", "ubicacion", "tareas", "responsabilidades", "habilidades",
            // english
            "the", "and", "of", "to", "in", "for", "with", "on", "an", "is", "are", "be", "as", "or", "we", "you",
            "our", "your", "will", "can", "at", "by", "from", "that", "this", "it", "years", "team", "work", "working",
            "role", "job", "skills", "ability", "strong", "knowledge", "requirements", "required", "plus", "must",
            "have", "has", "experience", "good", "about", "who", "what", "all", "any", "more", "other", "such");

    public JobOffer {
        terms = Map.copyOf(terms);
        priorities = Map.copyOf(priorities);
    }

    public static JobOffer parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("the job posting is empty");
        }
        if (text.length() > MAX_CHARS) {
            throw new IllegalArgumentException("the job posting is longer than " + MAX_CHARS + " characters");
        }
        Map<String, Integer> counts = new LinkedHashMap<>();
        tokens(text).forEach(token -> counts.merge(token, 1, Integer::sum));
        if (counts.isEmpty()) {
            throw new IllegalArgumentException("the job posting has no usable words");
        }
        Map<String,String> labels = new LinkedHashMap<>();
        String priority = "";
        for (String line : text.split("[\\r\\n;]+")) {
            String lower = normalize(line);
            if (lower.matches(".*\\b(optional|nice to have|preferred|deseables?|valorables?|se valora)\\b.*"))
                priority = "preferred";
            else if (lower.matches(".*\\b(mandatory|required|must have|obligatorios?|imprescindibles?|requisitos)\\b.*"))
                priority = "required";
            if (!priority.isEmpty()) {
                for (String word : tokens(line)) {
                    if (priority.equals("required")) labels.put(word, priority);
                    else labels.putIfAbsent(word, priority);
                }
            }
        }
        return new JobOffer(counts, labels);
    }

    /** Normalised, stop-word-free tokens. Keeps {@code c#}, {@code c++} and {@code node.js} whole. */
    static List<String> tokens(String text) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(text);
        while (matcher.find()) {
            String token = normalize(matcher.group().replaceAll("\\.+$", ""));
            // A token that starts with a digit is a version, a salary or a year ("17+", "2024"), never a skill.
            if (token.length() >= 2 && !STOP.contains(token) && Character.isLetter(token.charAt(0))) {
                tokens.add(switch (token) {
                    case "k8s" -> "kubernetes";
                    case "postgres" -> "postgresql";
                    case "nodejs" -> "node.js";
                    case "springboot" -> "spring";
                    default -> token;
                });
                if (token.equals("springboot")) tokens.add("boot");
            }
        }
        String plain = normalize(text);
        var levels = LEVEL.matcher(plain);
        while (levels.find()) {
            tokens.remove(levels.group(2));
            tokens.add(language(levels.group(1)) + " " + levels.group(2));
        }
        var compounds = COMPOUND.matcher(plain);
        while (compounds.find()) {
            tokens.add(switch (compounds.group()) {
                case "springboot" -> "spring boot";
                case "rest api", "restful api" -> "api rest";
                default -> compounds.group();
            });
        }
        return tokens;
    }

    private static final Pattern COMPOUND = Pattern.compile(
            "\\b(?:spring boot|springboot|spring security|spring data|github actions|machine learning|api rest|rest(?:ful)? api|ci/cd|sql server|google cloud|docker compose)\\b");
    private static final Pattern LEVEL = Pattern.compile(
            "\\b(english|ingles|spanish|espanol|french|frances|german|aleman|italian|italiano|portuguese|portugues)\\b[\\s:(\\-]*(?:(?:level|nivel|minimo|minimum)\\s+){0,2}([abc][12])\\b");
    static final List<String> LEVELS = List.of("a1", "a2", "b1", "b2", "c1", "c2");

    static String language(String value) {
        return switch (normalize(value.strip())) {
            case "ingles" -> "english";
            case "espanol" -> "spanish";
            case "frances" -> "french";
            case "aleman" -> "german";
            case "italiano" -> "italian";
            case "portugues" -> "portuguese";
            default -> normalize(value.strip());
        };
    }

    static boolean languageRequirement(String term) {
        return term.matches("[a-z]+ [abc][12]");
    }

    private static String normalize(String raw) {
        return Normalizer.normalize(raw.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
    }

    /** True for terms that are technical on their face (c#, node.js, java17), so a single mention counts. */
    private static final Set<String> TECH = Set.of("kafka", "kubernetes", "docker", "terraform", "aws", "azure",
            "gcp", "postgresql", "mongodb", "mysql", "redis", "rabbitmq", "jenkins", "java", "python", "typescript",
            "javascript", "graphql", "angular", "react", "spring", "hibernate", "maven", "gradle", "git", "linux");

    static boolean looksTechnical(String term) {
        if (TECH.contains(term) || term.contains(" ") || term.equals("ci/cd")) return true;
        return term.matches(".*[#+].*") || term.matches(".*\\d.*") || term.contains(".");
    }
}

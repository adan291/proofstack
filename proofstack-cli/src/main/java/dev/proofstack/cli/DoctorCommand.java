package dev.proofstack.cli;

import dev.proofstack.adapter.yaml.YamlProfileSource;
import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.domain.ProfileValidationException;
import dev.proofstack.core.domain.readiness.PublishReadiness;
import dev.proofstack.core.domain.readiness.PublishReadiness.Finding;
import dev.proofstack.core.domain.readiness.PublishReadiness.Severity;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

import java.io.PrintWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

/** {@code proofstack doctor}: "can I publish this?" Used locally and as a gate in the Pages workflow. */
@Command(name = "doctor", description = {"Check that a valid profile is also ready to be public.",
        "Errors (placeholders, sample links) block publishing; warnings are advice. Exit 1 on errors,",
        "or on warnings too with --strict."})
final class DoctorCommand implements Callable<Integer> {

    @Parameters(index = "0", paramLabel = "PROFILE", description = "Path to profile.yaml")
    Path profile;

    @Option(names = "--strict", description = "Fail on warnings as well")
    boolean strict;

    @Option(names = "--public", description = "Check the actual YAML, including comments, before committing to a public repository")
    boolean publicSource;

    @Option(names = "--check-links", description = "Check public profile links over HTTPS (opt-in)")
    boolean checkLinks;

    @Option(names = "--site", paramLabel = "DIR", description = "Check local files and anchors and list publication contents offline")
    Path site;

    @Option(names = "--compare", paramLabel = "PROFILE", description = "Compare IDs, dates and technologies with a translation")
    Path translation;

    @Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        if (!Files.isRegularFile(profile)) {
            err.println("File not found: " + profile);
            return ProofstackCli.ERROR;
        }
        Profile loaded;
        try {
            loaded = new YamlProfileSource().load(profile);
        } catch (ProfileValidationException e) {
            err.println("The profile is not valid yet; fix this first (proofstack validate):");
            e.violations().forEach(v -> err.println("  - " + v));
            return ProofstackCli.INVALID;
        } catch (UncheckedIOException e) {
            err.println(e.getMessage());
            return ProofstackCli.ERROR;
        }

        List<Finding> findings = PublishReadiness.check(loaded);
        for (Finding f : findings) {
            String level = f.severity() == Severity.ERROR ? "ERROR" : "WARN ";
            out.println(level + " " + f.path() + ": " + f.message());
            if (!f.hint().isEmpty()) {
                out.println("       -> " + f.hint());
            }
        }
        long errors = findings.stream().filter(f -> f.severity() == Severity.ERROR).count();
        long warnings = findings.size() - errors;
        if (publicSource) {
            if (loaded.person().phone() != null) {
                out.println("ERROR person.phone would be visible in Git. Use PROOFSTACK_PHONE for private exports.");
                errors++;
            }
            if (dev.proofstack.core.domain.ProfileTexts.of(loaded).stream().anyMatch(t ->
                    dev.proofstack.core.domain.ProfileTexts.containsPhone(t.value(), System.getenv("PROOFSTACK_PHONE")))) {
                out.println("ERROR Private phone found in text. Review before publishing.");
                errors++;
            }
            try {
                String raw = Files.readString(profile);
                if (java.util.regex.Pattern.compile("(?im)-----BEGIN [A-Z ]*PRIVATE KEY-----|\\b(?:gh[pousr]_|github_pat_)[a-zA-Z0-9_]{20,}|\\b(?:password|api[_-]?key|access[_-]?token)\\s*[:=]\\s*\\S{6,}")
                        .matcher(raw).find()) {
                    out.println("ERROR Possible secret in YAML or comments. Review before publishing.");
                    errors++;
                }
            } catch (java.io.IOException e) {
                err.println("Could not check the public source");
                return ProofstackCli.ERROR;
            }
        }
        if (translation != null) {
            try {
                var differences = compare(loaded, new YamlProfileSource().load(translation));
                differences.forEach(line -> out.println("WARN translation: " + line));
                warnings += differences.size();
            } catch (ProfileValidationException | UncheckedIOException e) {
                err.println(e.getMessage());
                return ProofstackCli.INVALID;
            }
        }
        if (site != null || checkLinks) {
            var audit = new LinkAudit(out);
            if (site != null) audit.site(site);
            if (checkLinks) audit.external(loaded);
            errors += audit.errors;
            warnings += audit.warnings;
        }
        if (errors + warnings == 0) {
            out.println("OK " + profile + " is ready to publish");
        } else {
            out.println();
            out.println(errors + " error(s), " + warnings + " warning(s). "
                    + (errors > 0 ? "Not ready to publish." : "Publishable; warnings are suggestions."));
        }
        return errors > 0 || (strict && warnings > 0) ? ProofstackCli.INVALID : ProofstackCli.OK;
    }

    private static java.util.Map<String, String> facts(Profile p) {
        var facts = new java.util.TreeMap<String, String>();
        p.projects().forEach(x -> facts.put("project/" + x.id(),
                x.techStack().stream().map(DoctorCommand::technology).sorted().toList() + " " + x.evidenceIds().stream().sorted().toList()
                        + " " + x.personal() + " " + new java.util.TreeSet<>(x.showcase().keySet())));
        p.experience().forEach(x -> facts.put("experience/" + x.id(),
                x.period() + " " + x.technologies().stream().map(DoctorCommand::technology).sorted().toList()));
        p.education().forEach(x -> facts.put("education/" + x.id(), x.period().toString()));
        p.evidence().forEach(x -> facts.put("evidence/" + x.id(), x.category().name()));
        return facts;
    }

    private static String technology(String name) {
        return switch (name.strip().toLowerCase(java.util.Locale.ROOT)) {
            case "similitud del coseno", "similitud coseno" -> "cosine similarity";
            case "k8s" -> "kubernetes";
            case "nodejs" -> "node.js";
            case "postgres" -> "postgresql";
            default -> name.strip().toLowerCase(java.util.Locale.ROOT);
        };
    }

    static List<String> compare(Profile profile, Profile translation) {
        var base = facts(profile);
        var other = facts(translation);
        var ids = new java.util.TreeSet<>(base.keySet());
        ids.addAll(other.keySet());
        return ids.stream().filter(id -> !java.util.Objects.equals(base.get(id), other.get(id)))
                .map(id -> id + (!base.containsKey(id) ? " only in translation" :
                        !other.containsKey(id) ? " missing in translation" : " different facts to review")).toList();
    }
}

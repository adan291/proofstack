package dev.proofstack.cli;

import dev.proofstack.core.domain.PersonalInfo;
import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.port.out.PortfolioRenderer;
import java.util.List;
import java.util.Set;

/** Project the public fields before a renderer sees them. Never modifies the source YAML. */
final class ContactPolicy {
    enum Field { phone, email, location, links, message }

    static Set<Field> publicFields(String csv) {
        var fields = java.util.EnumSet.of(Field.phone);
        for (String part : csv.split(",")) if (!part.isBlank()) fields.add(Field.valueOf(part.strip()));
        return fields;
    }

    static PortfolioRenderer filter(PortfolioRenderer target, Set<Field> hidden) {
        if (hidden.isEmpty()) return target;
        return profile -> {
            var p = profile.person();
            var publicPerson = new PersonalInfo(p.name(), p.headline(), p.summary(),
                    hidden.contains(Field.location) ? null : p.location(),
                    hidden.contains(Field.email) ? null : p.email(),
                    hidden.contains(Field.links) ? List.of() : p.links(),
                    hidden.contains(Field.phone) ? null : p.phone(),
                    hidden.contains(Field.message) ? null : p.contactMessage());
            var projected = new Profile(profile.language(), publicPerson, profile.experience(), profile.education(),
                    profile.projects(), profile.skills(), profile.evidence(), profile.labs(), profile.languages(),
                    profile.certifications());
            if (hidden.contains(Field.phone))
                dev.proofstack.core.domain.ProfileTexts.rejectRepeatedPhone(projected, p.phone());
            var artifacts = target.render(projected);
            if (hidden.contains(Field.phone) && p.phone() != null && artifacts.stream()
                    .filter(a -> a.relativePath().matches(".*[.](html|md|js|json|txt|xml)"))
                    .anyMatch(a -> dev.proofstack.core.domain.ProfileTexts.containsPhone(a.content(), p.phone())))
                throw new IllegalArgumentException("Hidden phone repeated in exported text");
            if (hidden.contains(Field.email) && p.email() != null && artifacts.stream()
                    .filter(a -> a.relativePath().matches(".*[.](html|md|js|json|txt|xml)"))
                    .anyMatch(a -> a.content().toLowerCase(java.util.Locale.ROOT)
                            .contains(p.email().toLowerCase(java.util.Locale.ROOT))))
                throw new IllegalArgumentException("Hidden email repeated in public text");
            return artifacts;
        };
    }
}

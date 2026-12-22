package dev.proofstack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Set;

import org.junit.jupiter.api.Test;

class CvAuditTest {
    @Test
    void toleratesLayoutButDetectsLostAccentsAndReorderedSections() {
        var issues = new ArrayList<String>();
        CvAudit.check("PDF", "# Inés\n## Experiencia\n### Analista · ACME\n## Idiomas",
                "Ines\nIdiomas\nEXPERIENCIA\nAnalista\nACME", Set.of(), issues);
        assertThat(issues).containsExactly("PDF · texto distinto o ausente en línea 1 de cv.md",
                "PDF · orden en línea 4 de cv.md");
    }

    @Test
    void checksPdfDestinationsAndWordUrlsWithoutLoggingPersonalDetails() {
        var issues = new ArrayList<String>();
        var source = "[Perfil](https://example.org/cv)";
        CvAudit.check("PDF", source, "Perfil", Set.of("https://example.org"), issues);
        CvAudit.check("DOCX", source, "Perfil: https://example.org/cv", Set.of(), issues);
        assertThat(issues).containsExactly("PDF · enlace en línea 1 de cv.md");
    }
}

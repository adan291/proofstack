package dev.proofstack.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.assertj.core.api.Assertions.assertThat;

class LinkAuditTest {
    @TempDir Path root;

    @Test void checksBothLanguagesAndReportsMissingTargets() throws Exception {
        Files.createDirectory(root.resolve("en"));
        Files.writeString(root.resolve("index.html"), "<a href='en/#work'>EN</a>");
        Files.writeString(root.resolve("en/index.html"), "<a id='work' href='../'>ES</a>");
        var audit = new LinkAudit(new PrintWriter(new StringWriter()));
        audit.site(root);
        assertThat(audit.errors).isZero();
        Files.writeString(root.resolve("en/index.html"), "<a href='../cv/cv.pdf'>CV</a>");
        audit.site(root);
        assertThat(audit.errors).isEqualTo(2);
    }

    @Test void rejectsUnintendedSourcesAndEmptyDocuments() throws Exception {
        Files.writeString(root.resolve("index.html"), "<main>Profile</main>");
        Files.createFile(root.resolve("cv.pdf"));
        Files.writeString(root.resolve("profile.yaml"), "private");
        var audit = new LinkAudit(new PrintWriter(new StringWriter()));
        audit.site(root);
        assertThat(audit.errors).isEqualTo(2);
    }
}

package dev.proofstack.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** {@code build --with-cv}: one command publishes the site and its CV, linked from the hero. */
class BuildWithCvTest {

    private static final Path REPO = Path.of(System.getProperty("proofstack.repoRoot", ".."));
    private static final Path EXAMPLE = REPO.resolve("profiles/example/profile.yaml");

    @TempDir
    Path tmp;

    private StringWriter err = new StringWriter();

    private int run(String... args) {
        err = new StringWriter();
        return ProofstackCli.run(args, new PrintWriter(new StringWriter(), true), new PrintWriter(err, true));
    }

    @Test
    void labelsPersonalProjectsOnlyWhenConfirmedByTheAuthor() throws IOException {
        var site = tmp.resolve("site");
        assertThat(run("build", EXAMPLE.toString(), "--out", site.toString())).isZero();
        assertThat(Files.readString(site.resolve("index.html"))).doesNotContain("data-source=\"project personal\"");
        var copy = Files.writeString(tmp.resolve("personal.yaml"), Files.readString(EXAMPLE)
                .replace("- id: billing-events", "- id: billing-events\n    personal: true"));
        assertThat(run("build", copy.toString(), "--out", site.toString())).as(err.toString()).isZero();
        assertThat(Files.readString(site.resolve("index.html"))).contains("data-source=\"project personal\"")
                .contains("Personal project · Event-driven billing");
    }

    @Test
    void publicSourceGateChecksCommentsAndRepeatedPhoneWithoutEchoingTheValue() throws IOException {
        var source = tmp.resolve("unsafe.yaml");
        var yaml = Files.readString(EXAMPLE).replace("person:", "person:\n  phone: '611 22 33 44'");
        Files.writeString(source, yaml + "\n# api_key: dummy-secret-1234\n");
        assertThat(run("doctor", source.toString(), "--public")).isEqualTo(1);
        assertThat(new dev.proofstack.adapter.yaml.YamlProfileSource().loadForIndex(source).person().phone()).isNull();
        Files.writeString(source, yaml.replace("Jane Doe", "Jane Doe 611223344"));
        assertThat(run("build", source.toString(), "--out", tmp.resolve("out").toString(), "--hide-web", "phone")).isEqualTo(1);
        assertThat(err.toString()).contains("hidden phone").doesNotContain("611");
    }

    @Test
    void projectDetailsAreEscapedAndCredentialsRejected() throws IOException {
        var source = tmp.resolve("project.yaml");
        var yaml = Files.readString(EXAMPLE).replace("- id: billing-events", """
                - id: billing-events
                    showcase:
                      kind: Enterprise API
                      contribution: Implemented billing
                      decision: Outbox
                      request: GET /events
                      response: '<script>fake()</script>'""");
        Files.writeString(source, yaml);
        var site = tmp.resolve("site");
        assertThat(run("build", source.toString(), "--project-pages", "--out", site.toString())).as(err.toString()).isZero();
        assertThat(Files.readString(site.resolve("projects/p-billing-events.html")))
                .contains("Implemented billing", "GET /events", "&lt;script&gt;").doesNotContain("<script>fake");
        Files.writeString(source, yaml.replace("GET /events", "'Authorization: Bearer fake'"));
        assertThat(run("build", source.toString(), "--project-pages", "--out", site.toString())).isNotZero();
    }

    @Test
    void publicContactFieldsCanDifferAcrossDestinations() throws IOException {
        var file = tmp.resolve("public.yaml");
        Files.writeString(file, Files.readString(EXAMPLE).replace("person:", "person:\n  phone: '611 22 33 44'"));
        assertThat(run("build", file.toString(), "--out", tmp.toString(), "--with-cv",
                "--hide-web", "phone,email", "--hide-cv", "phone")).as(err.toString()).isZero();
        assertThat(Files.readString(tmp.resolve("index.html"))).doesNotContain("611 22 33 44", "jane.doe@example.com");
        for (String name : java.util.List.of("cv.md", "cv.html")) {
            assertThat(Files.readString(tmp.resolve("cv").resolve(name))).contains("jane.doe@example.com")
                    .doesNotContain("611 22 33 44");
        }
        try (var zip = new java.util.zip.ZipFile(tmp.resolve("cv/cv.docx").toFile())) {
            String xml = new String(zip.getInputStream(zip.getEntry("word/document.xml")).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            assertThat(xml).contains("jane.doe@example.com").doesNotContain("611 22 33 44");
        }
    }

    @Test
    void variantOrdersSectionsInAllThreeFormats() throws IOException {
        var variant = tmp.resolve("brief.properties");
        Files.writeString(variant, "sections=projects,experience,languages\nstyle=classic\nprojects=1\n");
        assertThat(run("cv", EXAMPLE.toString(), "--out", tmp.toString(), "--variant", variant.toString()))
                .as(err.toString()).isZero();
        String md = Files.readString(tmp.resolve("cv.md"));
        String html = Files.readString(tmp.resolve("cv.html"));
        assertThat(md).containsSubsequence("Selected projects", "Experience").doesNotContain("## Skills");
        assertThat(html).containsSubsequence("Selected projects", "Experience").doesNotContain("<h2>Skills");
        try (var zip = new java.util.zip.ZipFile(tmp.resolve("cv.docx").toFile())) {
            String xml = new String(zip.getInputStream(zip.getEntry("word/document.xml")).readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            assertThat(xml).containsSubsequence("Selected projects", "Experience").doesNotContain(">Skills<");
        }
    }

    @Test
    void publishesOnlyApprovedImagesAndEscapesCaptions() throws IOException {
        var media = Files.createDirectory(tmp.resolve("gallery"));
        var image = media.resolve("demo.png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(5, 5, 1), "png", image.toFile());
        Files.writeString(media.resolve("private.txt"), "not for publication");
        Files.writeString(media.resolve("gallery.tsv"), "billing-events\tdemo.png\t<Diagram>");
        var out = tmp.resolve("site");
        assertThat(run("build", EXAMPLE.toString(), "--out", out.toString(), "--project-pages",
                "--media", media.toString())).as(err.toString()).isZero();
        assertThat(Files.readString(out.resolve("projects/p-billing-events.html"))).contains("&lt;Diagram&gt;");
        assertThat(out.resolve("media/demo.png")).isRegularFile();
        assertThat(out.resolve("media/private.txt")).doesNotExist();
    }

    @Test
    void allThemesBuildBothLanguagesWithoutGithubOrExternalServices() throws IOException {
        for (String lang : java.util.List.of("es", "en")) {
            var profile = tmp.resolve("local-" + lang + ".yaml");
            var summary = "Software development. ".repeat(lang.equals("es") ? 25 : 1);
            Files.writeString(profile, "language: " + lang + "\nperson:\n  name: Ada Ortiz\n  headline: Developer\n"
                    + "  email: ada@proofstack.dev\n  summary: " + summary + "\n");
            for (var theme : dev.proofstack.adapter.out.web.ArchitectureThemeRenderer.Theme.values()) {
                var out = tmp.resolve(lang + "-" + theme);
                assertThat(run("build", profile.toString(), "--out", out.toString(), "--project-pages", "--with-cv",
                        "--theme", theme.name())).as(err.toString()).isZero();
                assertThat(run("doctor", profile.toString(), "--site", out.toString())).as(err.toString()).isZero();
                assertThat(Files.readString(out.resolve("index.html"))).contains("Ada Ortiz");
            }
        }
    }

    @Test
    void rejectsStaleReferencesBeforePublishingAnything() throws IOException {
        var config = tmp.resolve("removed.properties");
        Files.writeString(config, "pin=missing");
        assertThat(run("build", EXAMPLE.toString(), "--with-cv", "--cv-variant", config.toString(),
                "--out", tmp.resolve("site").toString())).isEqualTo(1);
        assertThat(err.toString()).contains("Unknown project");
        assertThat(tmp.resolve("site/index.html")).doesNotExist();
    }

    @Test
    void publicSpotlightHonoursOrderAndKeepsTheCatalog() throws IOException {
        var file = Path.of("src/test/resources/fixtures/content-profile.yaml");
        var site = tmp.resolve("portfolio");
        assertThat(run("build", file.toString(), "--project-pages", "--featured", "proofstack,tomcat-jakarta-migration",
                "--out", site.toString())).as(err.toString()).isZero();
        String html = Files.readString(site.resolve("index.html"));
        assertThat(html.substring(html.indexOf("id=\"featured\""), html.indexOf("id=\"catalog\"")))
                .containsSubsequence("Proofstack", "Migración Tomcat");
        assertThat(site.resolve("projects/p-proofstack.html")).isRegularFile();
    }

    @Test
    void publishesTheCvNextToTheSiteAndLinksIt() throws IOException {
        Path out = tmp.resolve("dist");

        assertThat(run("build", EXAMPLE.toString(), "--out", out.toString(), "--with-cv")).as(err.toString()).isZero();

        assertThat(out.resolve("index.html")).isRegularFile();
        assertThat(out.resolve("cv/cv.html")).isRegularFile();
        assertThat(out.resolve("cv/cv.md")).isRegularFile();
        assertThat(out.resolve("cv/cv.css")).isRegularFile();
        assertThat(out.resolve("cv/cv.docx")).isRegularFile();
        assertThat(Files.readString(out.resolve("index.html"))).contains("href=\"cv/cv.html\"");
    }

    @Test
    void theLinkCanPointToAPdfAddedLater() throws IOException {
        Path out = tmp.resolve("dist");

        assertThat(run("build", EXAMPLE.toString(), "--out", out.toString(), "--with-cv", "--cv-link", "cv/cv.pdf"))
                .as(err.toString()).isZero();

        assertThat(Files.readString(out.resolve("index.html"))).contains("href=\"cv/cv.pdf\"");
    }

    @Test
    void withoutTheFlagThereIsNoCv() throws IOException {
        Path out = tmp.resolve("dist");

        assertThat(run("build", EXAMPLE.toString(), "--out", out.toString())).isZero();

        assertThat(out.resolve("cv")).doesNotExist();
        assertThat(Files.readString(out.resolve("index.html"))).doesNotContain("hero__cv");
    }

    @Test
    void anUnsafeCvLinkIsRejected() {
        assertThat(run("build", EXAMPLE.toString(), "--out", tmp.toString(), "--with-cv", "--cv-link",
                "https://evil.example/cv.pdf")).isEqualTo(1);
        assertThat(err.toString()).contains("relative path");
    }
}

package dev.proofstack.cli;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import com.microsoft.playwright.FrameLocator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** R2: doctor findings next to their field, and the preview of the saved CV and site. */
class StudioPreviewE2E extends StudioE2E {

    @Test
    void reviewsAndDownloadsTheCurrentDraft() throws Exception {
        open();
        page.locator("#review-pdf").click();
        var img = page.locator("#review-images img").first();
        img.waitFor();
        page.waitForFunction("document.querySelector('#review-images img').naturalWidth > 500");
        assertThat(page.locator("#review-word")).containsText("Jane Doe");
        assertThat(page.locator("#review-text")).containsText("Jane Doe");
        var download = page.waitForDownload(page.locator("#review-download")::click);
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(download.path().toFile())) {
            assertThat(page.locator("#review-images img")).hasCount(pdf.getNumberOfPages());
            page.locator("#review-limit").selectOption("1");
            assertThat(page.locator("#review-count")).containsText(
                    pdf.getNumberOfPages() > 1 ? "Supera el objetivo" : "Dentro del objetivo");
        }
        page.locator("#review-close").click();
        assertThat(page.locator("#review-images img")).hasCount(0);
    }

    @Test
    void publicPdfStylesKeepTextInsideA4Margins() throws Exception {
        for (String style : java.util.List.of("developer", "classic", "minimal", "junior", "modern", "executive")) {
            var props = java.nio.file.Files.writeString(tmp.resolve("cv.properties"), "style=" + style);
            var output = new java.io.StringWriter();
            var log = new java.io.PrintWriter(output, true);
            var dir = tmp.resolve(style);
            int result = ProofstackCli.run(new String[]{"build", profile.toString(), "--with-cv", "--audit-cv",
                    "--cv-variant", props.toString(), "--out", dir.toString()}, log, log);
            org.assertj.core.api.Assertions.assertThat(result).as(output.toString()).isZero();
            org.assertj.core.api.Assertions.assertThat(output.toString()).as(style).contains("PDF + DOCX: 0 warnings");
            org.assertj.core.api.Assertions.assertThat(java.nio.file.Files.readString(dir.resolve("index.html")))
                    .contains("cv/cv.pdf");
            try (var pdf = org.apache.pdfbox.Loader.loadPDF(dir.resolve("cv/cv.pdf").toFile())) {
                var renderer = new org.apache.pdfbox.rendering.PDFRenderer(pdf);
                for (int i = 0; i < pdf.getNumberOfPages(); i++) {
                    var image = renderer.renderImageWithDPI(i, 72);
                    int w = image.getWidth(), h = image.getHeight(), ink = 0, outside = 0;
                    org.assertj.core.api.Assertions.assertThat(w).isBetween(593, 598);
                    org.assertj.core.api.Assertions.assertThat(h).isBetween(839, 845);
                    for (int y = 0; y < h; y++) {
                        for (int x = 0; x < w; x++) {
                            if ((image.getRGB(x, y) & 0xff) < 190) {
                                ink++;
                                if (x < 10 || y < 10 || x >= w - 10 || y >= h - 10) outside++;
                            }
                        }
                    }
                    org.assertj.core.api.Assertions.assertThat(ink).as("%s page %s", style, i + 1).isGreaterThan(100);
                    org.assertj.core.api.Assertions.assertThat(outside).as("%s margins", style).isZero();
                }
            }
        }
    }

    @Test
    void explainsPortfolioPicksAndWaitsForConfirmation() {
        open();
        page.locator("#variants summary").first().click();
        page.locator("#version-list").selectOption("1");
        page.locator("#suggest-featured summary").click();
        var suggestions = page.locator("#featured-list");
        assertThat(suggestions).containsText("área backend");
        assertThat(suggestions).containsText("problema y solución");
        var first = page.locator("#top-projects select").first();
        assertThat(first).hasValue("");
        suggestions.locator("button").first().click();
        assertThat(first).hasValue("billing-events");
        assertThat(page.locator("#preview-kind")).hasText("Web");
    }

    @Test
    void offerReviewUsesActiveVariantOnlyAndRequiresApproval() throws Exception {
        open();
        var before = file();
        page.locator("#job-review summary").click();
        page.locator("#job-text").fill("Required: Kafka Kubernetes English B2");
        page.locator("#job-check").click();
        var review = page.locator("#job-rows");
        assertThat(review).containsText("kubernetes · Sin evidencia suficiente");
        assertThat(review).containsText("English C1");
        review.locator("select[aria-label='Prioridad de kafka']").selectOption("preferred");
        review.locator("button").filter(new com.microsoft.playwright.Locator.FilterOptions()
                .setHasText("Priorizar Event-driven billing")).first().click();
        assertThat(page.locator("#project-choice select").first()).hasValue("pin");
        page.locator("#job-clear").click();
        assertThat(review).isEmpty();
        org.assertj.core.api.Assertions.assertThat(file()).isEqualTo(before);
    }

    @Test
    void reusesWordAndMarkdownOnlyAfterSelectingAFragment() throws Exception {
        open();
        String before = file();
        page.locator("#variants summary").first().click();
        page.locator("#reuse-text summary").click();
        for (String kind : java.util.List.of("word", "md")) {
            var download = page.waitForDownload(page.locator("#draft-" + kind)::click);
            var file = tmp.resolve(download.suggestedFilename());
            download.saveAs(file);
            page.locator("#reuse-file").setInputFiles(file);
            assertThat(page.locator("#reuse-status")).containsText("Selecciona el texto");
            var preview = page.locator("#reuse-preview");
            assertThat(preview).hasValue(Pattern.compile("Jane Doe"));
            preview.evaluate("el => { const i = el.value.indexOf('Jane Doe'); el.setSelectionRange(i,i+8) }");
            page.locator("#reuse-headline").click();
            assertThat(page.locator("#cv-headline")).hasValue("Jane Doe");
            page.locator("#undo-version").click();
            page.locator("#reuse-clear").click();
        }
        org.assertj.core.api.Assertions.assertThat(file()).isEqualTo(before);
    }

    @Test
    void keepsContactPoliciesSeparateInDownloadedDraft() throws Exception {
        open();
        page.locator("#publication summary").first().click();
        page.locator("#hide-web input[value=email]").check();
        var download = page.waitForDownload(page.locator("#draft-site")::click);
        try (var zip = new java.util.zip.ZipFile(download.path().toFile())) {
            for (var entry : java.util.List.of("index.html", "cv/cv.md")) {
                var text = new String(zip.getInputStream(zip.getEntry(entry)).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                org.assertj.core.api.Assertions.assertThat(text.contains("jane.doe@example.com")).isEqualTo(entry.startsWith("cv/"));
            }
        }
    }

    @Test
    void portraitAndQrRemainOptionalAndLocal() throws Exception {
        open();
        page.locator("#variants summary").first().click();
        page.locator("#variants details").filter(new com.microsoft.playwright.Locator.FilterOptions()
                .setHasText("Tipografía, color")).locator("summary").first().click();
        var portrait = tmp.resolve("portrait.png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(120, 80, 1), "png", portrait.toFile());
        page.locator("#cv-photo-file").setInputFiles(portrait);
        assertThat(page.locator("#remove-portrait")).isVisible();
        page.locator("#cv-qr").selectOption("GitHub");
        var frame = page.frameLocator("#preview-frame");
        assertThat(frame.locator(".cv-images img")).hasCount(2);
        page.locator("#remove-portrait").click();
        assertThat(frame.locator(".cv-images img")).hasCount(1);
        assertThat(frame.locator(".qr")).isVisible();
    }

    @Test
    void siteFitsNarrowScreensAndFiltersEvidence() {
        page.navigate(studio.url().resolve("/preview/site/").toString());
        for (int width : new int[]{390, 768, 1060, 1440}) {
            page.setViewportSize(width, 880);
            org.assertj.core.api.Assertions.assertThat(page.evaluate("document.documentElement.scrollWidth <= innerWidth"))
                    .as("width %s", width).isEqualTo(true);
        }
        page.locator("#tech-search").fill("Java");
        assertThat(page.locator("#tech-list")).hasAttribute("open", "");
        assertThat(page.locator(".tech-row:visible").first()).isVisible();
        page.locator("#tech-source").selectOption("project");
        page.navigate(page.locator("#tech-share").getAttribute("href"));
        page.reload();
        assertThat(page.locator("#tech-search")).hasValue("Java");
        assertThat(page.locator("#tech-source")).hasValue("project");
        assertThat(page.locator(".tech-row:visible")).hasCount(1);
        assertThat(page.locator(".tech-row:visible a:visible")).containsText("Event-driven billing");
        page.locator("#tech-search").fill("Docker");
        page.locator("#tech-source").selectOption("skill");
        assertThat(page.locator(".tech-row:visible")).containsText("without a linked example");
    }

    @Test
    void exportsTheChosenThemeAndVariantAsAStandaloneSite() throws Exception {
        open();
        page.locator("#variants summary").first().click();
        page.locator("#version-list").selectOption("2");
        page.locator("#portfolio-theme").selectOption("minimal");
        var link = page.locator("#draft-site");
        assertThat(link).isVisible();
        var download = page.waitForDownload(link::click);
        try (var zip = new java.util.zip.ZipFile(download.path().toFile())) {
            org.assertj.core.api.Assertions.assertThat(zip.getEntry("projects/p-billing-events.html")).isNotNull();
            var md = new String(zip.getInputStream(zip.getEntry("cv/cv.md")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            org.assertj.core.api.Assertions.assertThat(md).contains("## Experience").doesNotContain("## Profile");
            var css = new String(zip.getInputStream(zip.getEntry("styles.css")).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            org.assertj.core.api.Assertions.assertThat(css).contains("max-width:920px");
        }
    }

    @Test
    void importsSavedPreferencesAndKeepsSourceUntouched() throws Exception {
        open();
        page.locator("#variants summary").first().click();
        var config = tmp.resolve("saved.properties");
        java.nio.file.Files.writeString(config, "headline=Local candidate\nstyle=classic\nsections=experience,skills");
        page.locator("#import-version").setInputFiles(config);
        var preview = page.frameLocator("#preview-frame");
        assertThat(preview.locator(".headline")).hasText("Local candidate");
        assertThat(preview.locator("section h2")).hasCount(2);
        org.assertj.core.api.Assertions.assertThat(java.nio.file.Files.readString(profile))
                .isEqualTo(java.nio.file.Files.readString(EXAMPLE));
    }

    @Test
    void variantsPreviewAndUndoWithoutSaving() {
        open();
        page.locator("#variants summary").first().click();
        page.locator("#version-list").selectOption("1");
        page.locator("#cv-headline").fill("Backend variant");
        FrameLocator preview = page.frameLocator("#preview-frame");
        assertThat(preview.locator(".headline")).hasText("Backend variant");
        assertThat(page.locator("#draft-downloads")).isVisible();
        page.locator("#undo-version").click();
        assertThat(preview.locator(".headline")).containsText("Backend Engineer");
        page.locator("#version-list").selectOption("2");
        assertThat(preview.locator("section h2").first()).hasText("Experience");
        assertThat(preview.locator("section h2").filter(new com.microsoft.playwright.Locator.FilterOptions()
                .setHasText("Skills"))).hasCount(1);
    }

    @Test
    void findingsAreListedAndLeadToTheirField() {
        open();

        assertThat(page.locator("#issues-count")).hasText(Pattern.compile("2 errores"));
        // The example's sample email is flagged in the list and next to the field.
        assertThat(page.locator("#editor .field-msg--error")).containsText("sample email address");

        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions()
                .setName(Pattern.compile("^\\$\\.certifications\\[0\\]\\.link\\.url"))).click();

        // Inside a closed list item: the item opens, and a URL is a one-line url input.
        assertThat(page.locator("input[type=url][data-path='$.certifications[0].link.url']")).isFocused();
    }

    @Test
    void bothPreviewsLoadStyledAndFollowTheSavedProfile() {
        open();
        FrameLocator preview = page.frameLocator("#preview-frame");

        assertThat(preview.locator("h1")).hasText("Jane Doe");
        assertThat(preview.locator("h1")).hasCSS("font-weight", Pattern.compile("[6-9]00|bold"));

        page.getByRole(AriaRole.TAB, new Page.GetByRoleOptions().setName("Web")).click();
        assertThat(preview.locator("h1")).containsText("Jane Doe");
        assertThat(preview.locator("link[rel=stylesheet]")).hasCount(1);

        page.getByLabel("Nombre *").fill("Grace Hopper");
        page.keyboard().press("Control+S");
        assertThat(status()).hasText(Pattern.compile("^Guardado"));

        assertThat(preview.locator("h1")).containsText("Grace Hopper");
    }
}

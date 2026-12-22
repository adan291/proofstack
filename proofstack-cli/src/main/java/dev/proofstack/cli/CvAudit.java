package dev.proofstack.cli;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

import javax.imageio.ImageIO;
import javax.xml.parsers.DocumentBuilderFactory;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import dev.proofstack.adapter.in.studio.StudioPrinter.Review;
import dev.proofstack.core.port.out.Artifact;

/** Only consumes files from the same internal render. Markdown carries the selected content in reading order. */
final class CvAudit {
    private static final Pattern LINK = Pattern.compile("\\[([^]]+)]\\(([^\\s]+)\\)");

    static void report(java.io.PrintWriter stdout, Review report, int target, boolean showText) {
        stdout.printf("PDF: %d / %d pages. PDF + DOCX: %d warnings%n",
                report.pages().size(), target, report.issues().size());
        if (report.pages().size() > target)
            stdout.println("WARN Over target. Reduce projects or bullets. No content was removed.");
        report.issues().forEach(issue -> stdout.println("WARN " + issue));
        if (showText) {
            report.pages().forEach(stdout::println);
            stdout.println("DOCX");
            stdout.println(report.word());
        }
    }

    static Review printDraft(List<Artifact> snapshot) throws IOException {
        var dir = Files.createTempDirectory("proofstack-review-");
        try {
            for (String file : List.of("cv.html", "cv.css"))
                Files.write(dir.resolve(file), find(snapshot, "cv/" + file).bytes());
            PdfPrinter.print(dir);
            return read(Files.readAllBytes(dir.resolve("cv.pdf")), snapshot, "cv/", true);
        } finally {
            for (String file : List.of("cv.html", "cv.css", "cv.pdf")) Files.deleteIfExists(dir.resolve(file));
            Files.deleteIfExists(dir);
        }
    }

    private static Artifact find(List<Artifact> artifacts, String name) throws IOException {
        return artifacts.stream().filter(a -> a.relativePath().equals(name)).findFirst()
                .orElseThrow(() -> new IOException("Missing " + name));
    }

    static Review read(byte[] pdf, List<Artifact> artifacts, String prefix, boolean preview) throws IOException {
        var word = wordText(find(artifacts, prefix + "cv.docx").bytes());
        var markdown = find(artifacts, prefix + "cv.md").content();
        var pages = new ArrayList<String>();
        var images = new ArrayList<byte[]>();
        var urls = new HashSet<String>();
        try (var doc = Loader.loadPDF(pdf)) {
            var renderer = new PDFRenderer(doc);
            var stripper = new PDFTextStripper();
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                stripper.setStartPage(i + 1);
                stripper.setEndPage(i + 1);
                pages.add(stripper.getText(doc));
                for (var annotation : doc.getPage(i).getAnnotations()) {
                    if (annotation instanceof PDAnnotationLink link && link.getAction() instanceof PDActionURI uri)
                        urls.add(uri.getURI());
                }
                if (preview && i < 6) {
                    var bytes = new ByteArrayOutputStream();
                    ImageIO.write(renderer.renderImageWithDPI(i, 96), "png", bytes);
                    images.add(bytes.toByteArray());
                }
            }
        }
        var issues = new ArrayList<String>();
        check("PDF", markdown, String.join("\n", pages), urls, issues);
        check("DOCX", markdown, word, Set.of(), issues);
        return new Review(pdf, pages, word, issues, images);
    }

    static void check(String format, String markdown, String text, Set<String> urls, List<String> issues) {
        String actual = compact(text);
        int cursor = 0;
        int lineNumber = 0;
        for (String line : markdown.lines().toList()) {
            lineNumber++;
            var links = LINK.matcher(line);
            while (links.find()) {
                String url = links.group(2);
                boolean found = format.equals("PDF") ? urls.contains(url)
                        : text.contains(url) || url.startsWith("mailto:") || url.startsWith("tel:");
                if (!found) issues.add(format + " · enlace en línea " + lineNumber + " de cv.md");
            }
            // Printed contact links may expand into visible URLs between consecutive labels.
            String visible = links.replaceAll("$1");
            for (String part : line.contains("](") ? visible.split(" · ") : new String[]{visible}) {
                String expected = compact(part);
                if (expected.isEmpty()) continue;
                int index = actual.indexOf(expected, cursor);
                if (index >= 0) {
                    cursor = index + expected.length();
                } else {
                    String issue = actual.contains(expected) ? "orden" : "texto distinto o ausente";
                    issues.add(format + " · " + issue + " en línea " + lineNumber + " de cv.md");
                }
            }
        }
    }

    private static String compact(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String wordText(byte[] docx) throws IOException {
        try (var zip = new ZipInputStream(new ByteArrayInputStream(docx))) {
            for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (!entry.getName().equals("word/document.xml")) continue;
                var factory = DocumentBuilderFactory.newNSInstance();
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                var paragraphs = factory.newDocumentBuilder().parse(zip).getElementsByTagNameNS("*", "p");
                var text = new StringBuilder();
                for (int i = 0; i < paragraphs.getLength(); i++)
                    text.append(paragraphs.item(i).getTextContent()).append('\n');
                return text.toString();
            }
        } catch (javax.xml.parsers.ParserConfigurationException | org.xml.sax.SAXException ex) {
            throw new IOException("Invalid Word document", ex);
        }
        throw new IOException("Missing Word content");
    }
}

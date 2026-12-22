package dev.proofstack.adapter.out.cv;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;

import dev.proofstack.core.domain.Profile;
import dev.proofstack.core.port.out.Artifact;
import dev.proofstack.core.port.out.PortfolioRenderer;

/**
 * Driven adapter: renders a one-or-two page CV as {@code cv.md}, {@code cv.html} with {@code cv.css}, and {@code cv.docx}.
 * The HTML is single column, text only, with a print stylesheet, so "Save as PDF" gives an ATS-friendly document.
 */
public final class CvRenderer implements PortfolioRenderer {

    private static final String BASE = "/cv/";

    private final CvOptions options;
    private final Template html;
    private final String css;

    public CvRenderer() {
        this(CvOptions.defaults());
    }

    public CvRenderer(CvOptions options) {
        this.options = Objects.requireNonNull(options, "options");
        // escapeHTML(true) is the default; set explicitly because it is a security property of this adapter.
        Mustache.Compiler compiler = Mustache.compiler().escapeHTML(true).nullValue("").emptyStringIsFalse(true);
        this.html = compiler.compile(template(options.variant()));
        this.css = text("cv.css") + switch (options.variant().style()) {
            case "classic" -> "\n.cv{line-height:1.26}.cv section{margin-top:7pt}.skills strong{margin-right:.5em}.skills li,.langs,.langs li{display:block}.chips{display:inline}.bar{display:none}.chip{padding:0;border:0;background:none}.sep{position:static;width:auto;display:inline;color:inherit;font-size:inherit}.langs__level{margin-left:1em}";
            case "modern" -> "\n.cv{--accent:#006856;font-family:Calibri,Arial,sans-serif}h2{border-left:3pt solid currentColor;padding-left:6pt}";
            case "minimal" -> "\n.cv{font-size:10pt;line-height:1.22}.cv section{margin-top:7pt}.bar{display:none}.langs li{display:flex}";
            case "junior" -> "\n.cv{--accent:#5044a2}.entry h3{font-size:12pt}.cv h2{letter-spacing:.04em}";
            case "executive" -> "\n.cv{font-family:Georgia,serif;--accent:#283448}h1{font-weight:normal}.chip{border:none;background:none}";
            default -> "";
        } + customCss(options.variant());
    }

    private static String customCss(CvVariant v) {
        String spacing = switch (v.density()) {
            case "compact" -> "line-height:1.2;font-size:9.5pt;";
            case "relaxed" -> "line-height:1.5;font-size:11pt;";
            default -> "";
        };
        return "\n.cv{" + spacing + (v.accent().isEmpty() ? "" : "--accent:" + v.accent() + ";")
                + (v.font().isEmpty() ? "" : "font-family:" + v.font() + ",sans-serif;") + "}"
                + (v.margin() == 0 ? "" : "@page{margin:" + v.margin() + "mm}");
    }

    private static String template(CvVariant variant) {
        String source = text("cv.mustache");
        var parts = source.split("<!-- section -->", -1);
        if (parts.length != CvVariant.Section.values().length + 2) throw new IllegalStateException("CV sections");
        var result = new StringBuilder(parts[0]);
        for (var section : variant.sections()) result.append(parts[section.ordinal() + 1]);
        return result.append(parts[parts.length - 1]).toString();
    }

    @Override
    public List<Artifact> render(Profile profile) {
        Cv cv = CvBuilder.build(profile, options, CvText.forLanguage(profile.language()));
        return List.of(
                new Artifact("cv.md", CvMarkdown.render(cv, options.variant().sections())),
                new Artifact("cv.html", CvImages.decorate(html.execute(cv), cv, options.variant())),
                new Artifact("cv.css", css),
                Artifact.binary("cv.docx", CvDocx.render(cv, options.variant().sections())));
    }

    private static InputStream resource(String name) {
        InputStream in = CvRenderer.class.getResourceAsStream(BASE + name);
        if (in == null) {
            throw new IllegalStateException("Missing CV resource " + BASE + name);
        }
        return in;
    }

    private static String text(String name) {
        try (InputStream in = resource(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

package dev.proofstack.cli;

import dev.proofstack.adapter.out.cv.CvOptions;
import dev.proofstack.adapter.out.cv.CvVariant;
import dev.proofstack.core.domain.Area;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

final class CvPreferences {
    static Properties read(Path path) {
        var props = new Properties();
        if (path == null) return props;
        try (var reader = Files.newBufferedReader(path)) {
            props.load(reader);
            return props;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static CvOptions options(Properties props) {
        var focus = props.getProperty("focus", "").strip();
        var area = focus.isEmpty() ? null : Area.valueOf(focus.toUpperCase(Locale.ROOT));
        return new CvOptions(area, Integer.parseInt(props.getProperty("projects", "5")), null, null, CvVariant.from(props));
    }
}

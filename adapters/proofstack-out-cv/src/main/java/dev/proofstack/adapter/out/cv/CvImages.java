package dev.proofstack.adapter.out.cv;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;
import javax.imageio.ImageIO;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.qrcode.QRCodeWriter;

/** Only embed local pixels and QR codes for links that survived contact filtering. */
final class CvImages {
    static String decorate(String html, Cv cv, CvVariant variant) {
        if (variant.photo().isBlank() && variant.qr().isBlank()) return html;
        var images = new StringBuilder("<div class=\"cv-images\">");
        if (!variant.photo().isBlank()) images.append(image("portrait", photo(variant.photo())));
        if (!variant.qr().isBlank()) {
            var url = cv.contact().stream().filter(c -> c.text().equalsIgnoreCase(variant.qr()))
                    .map(Cv.Contact::url).filter(u -> u.startsWith("https://") && u.length() <= 180).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("QR: elige un enlace HTTPS visible de hasta 180 caracteres"));
            images.append(image("qr", qr(url)));
        }
        images.append("</div>");
        return html.replace("default-src 'none';", "default-src 'none'; img-src data:;")
                .replace("<header>", "<header>" + images);
    }

    private static BufferedImage photo(String value) {
        if (value.length() > 90000) throw new IllegalArgumentException("Photo too large");
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(value)))) {
            var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
            try {
                reader.setInput(input, true, true);
                if (reader.getWidth(0) > 400 || reader.getHeight(0) > 400)
                    throw new IllegalArgumentException("Photo must be at most 400 x 400");
                return reader.read(0);
            } finally { reader.dispose(); }
        } catch (IOException | IllegalArgumentException e) {
            throw new IllegalArgumentException("Use a JPEG portrait, at most 400 x 400", e);
        }
    }

    static BufferedImage qr(String url) {
        try {
            var matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 400, 400,
                    Map.of(EncodeHintType.CHARACTER_SET, "UTF-8"));
            var image = new BufferedImage(400, 400, BufferedImage.TYPE_BYTE_BINARY);
            for (int y = 0; y < 400; y++)
                for (int x = 0; x < 400; x++) image.setRGB(x, y, matrix.get(x, y) ? 0 : 0xffffff);
            return image;
        } catch (WriterException e) {
            throw new IllegalArgumentException("Could not encode QR", e);
        }
    }

    private static String image(String css, BufferedImage data) {
        var out = new ByteArrayOutputStream();
        try {
            ImageIO.write(data, "png", out);
        } catch (IOException e) {
            throw new IllegalArgumentException("Could not encode CV image", e);
        }
        return "<img alt=\"\" class=\"" + css + "\" src=\"data:image/png;base64,"
                + Base64.getEncoder().encodeToString(out.toByteArray()) + "\">";
    }
}

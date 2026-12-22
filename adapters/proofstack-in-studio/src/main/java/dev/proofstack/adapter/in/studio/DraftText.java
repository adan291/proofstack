package dev.proofstack.adapter.in.studio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;

/** Bounded plain-text preview, no embedded objects, templates or external relationships. */
final class DraftText {
    private static final String WORD = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";

    static String word(String encoded) throws IOException, XMLStreamException {
        if (encoded.length() > 900000) throw new IOException("Too large");
        try (var zip = new ZipInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(encoded)))) {
            int remaining = 4_000_000;
            for (int i = 0; i < 128; i++) {
                var entry = zip.getNextEntry();
                if (entry == null) break;
                boolean main = "word/document.xml".equals(entry.getName());
                int limit = main ? Math.min(remaining, 1_000_000) : remaining;
                byte[] bytes = zip.readNBytes(limit + 1);
                if (bytes.length > limit) throw new IOException("Expanded file too large");
                remaining -= bytes.length;
                if (main) return extract(bytes);
            }
        }
        throw new IOException("No Word document");
    }

    private static String extract(byte[] bytes) throws XMLStreamException, IOException {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        var reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
        var text = new StringBuilder();
        try {
            int depth = 0;
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.DTD) throw new IOException("Invalid document");
                if (event == XMLStreamConstants.START_ELEMENT) {
                    if (++depth > 100) throw new IOException("Too deep");
                    if (WORD.equals(reader.getNamespaceURI()) && reader.getLocalName().equals("t")) {
                        text.append(reader.getElementText());
                        depth--;
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    depth--;
                    if (WORD.equals(reader.getNamespaceURI()) && reader.getLocalName().equals("p")) text.append('\n');
                }
                if (text.length() > 100000) throw new IOException("Too long");
            }
        } finally { reader.close(); }
        if (text.toString().isBlank()) throw new IOException("No text");
        return text.toString();
    }
}

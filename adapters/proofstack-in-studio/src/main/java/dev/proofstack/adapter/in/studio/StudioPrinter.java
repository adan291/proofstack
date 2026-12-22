package dev.proofstack.adapter.in.studio;

import java.io.IOException;
import java.util.List;

import dev.proofstack.core.port.out.Artifact;

@FunctionalInterface
public interface StudioPrinter {
    record Review(byte[] pdf, List<String> pages, String word, List<String> issues, List<byte[]> images) {}

    Review print(List<Artifact> snapshot) throws IOException;
}

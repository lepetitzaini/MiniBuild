package org.example.minibuild.engine;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;

final class Fingerprint {
    private final MessageDigest digest;

    Fingerprint() {
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    Fingerprint add(String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
        return this;
    }

    void addFiles(Path path) throws IOException {
        add(path.toString());
        if (!Files.exists(path)) {
            add("missing");
            return;
        }
        add(Files.isDirectory(path) ? "directory" : "file");
        try (var paths = Files.walk(path)) {
            for (var file : paths.filter(Files::isRegularFile).sorted().toList()) {
                add(path.relativize(file).toString());
                add(Long.toString(Files.size(file)));
                try (var input = new DigestInputStream(Files.newInputStream(file), digest)) {
                    input.transferTo(OutputStream.nullOutputStream());
                }
            }
        }
    }

    String finish() {
        return HexFormat.of().formatHex(digest.digest());
    }
}

package org.example.minibuild.core;

import java.io.Serial;
import java.nio.file.Path;
import java.util.Objects;

/** A descriptor diagnostic with a one-based source line. */
public final class DescriptorException extends MiniBuildException {
    @Serial
    private static final long serialVersionUID = 1L;

    private final String filePath;
    private final int line;

    public DescriptorException(Path file, int line, String message) {
        super(Objects.requireNonNull(file, "file") + ":" + line + ": "
            + Objects.requireNonNull(message, "message"));
        if (line < 1) {
            throw new IllegalArgumentException("line must be one-based");
        }
        this.filePath = file.toString();
        this.line = line;
    }

    public Path file() {
        return Path.of(filePath);
    }

    public int line() {
        return line;
    }
}

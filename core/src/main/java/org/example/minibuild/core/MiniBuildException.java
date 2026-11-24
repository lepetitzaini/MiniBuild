package org.example.minibuild.core;

import java.io.Serial;

/** Checked failure to load, resolve, or plan a project. Task failures appear in BuildResult. */
public class MiniBuildException extends Exception {
    @Serial
    private static final long serialVersionUID = 1L;

    public MiniBuildException(String message) {
        super(message);
    }

    public MiniBuildException(String message, Throwable cause) {
        super(message, cause);
    }
}

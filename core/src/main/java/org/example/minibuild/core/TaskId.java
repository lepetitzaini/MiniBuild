package org.example.minibuild.core;

import java.util.Objects;

/** Identifies a built-in or custom task within a module, for example app:package. */
public record TaskId(String module, String name) {
    public TaskId {
        Objects.requireNonNull(module, "module");
        Objects.requireNonNull(name, "name");
    }
}

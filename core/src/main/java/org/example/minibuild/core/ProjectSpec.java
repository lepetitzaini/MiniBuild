package org.example.minibuild.core;

import java.nio.file.Path;
import java.util.List;

/** Parsed workspace with module declarations in descriptor order. */
public record ProjectSpec(Path rootDirectory, List<ModuleSpec> modules) {
    public ProjectSpec {
        rootDirectory = rootDirectory.toAbsolutePath().normalize();
        modules = List.copyOf(modules);
    }
}

package org.example.minibuild.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** The module directory is relative to the project root. Dependency order is significant. */
public record ModuleSpec(
    String name,
    Path directory,
    List<DependencySpec> dependencies,
    List<CustomTaskSpec> customTasks
) {
    public ModuleSpec {
        Objects.requireNonNull(name, "name");
        if (directory.isAbsolute()) {
            throw new IllegalArgumentException("module directory must be relative to the project root");
        }
        directory = directory.normalize();
        dependencies = List.copyOf(dependencies);
        customTasks = List.copyOf(customTasks);
    }
}

package org.example.minibuild.architecture;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

/** The same direct dependency policy applies to compiled code and both build graphs. */
final class ModuleRules {
    static final Path ROOT = Path.of("..").toAbsolutePath().normalize();
    static final String BASE = "org.example.minibuild";
    static final Map<String, Set<String>> DEPENDENCIES = Map.of(
            "core", Set.of(),
            "resolver", Set.of("core"),
            "engine", Set.of("core"),
            "bootstrap", Set.of("core", "resolver", "engine"),
            "cli", Set.of("core", "bootstrap"),
            "fx", Set.of("core", "bootstrap"));

    private ModuleRules() {}
}

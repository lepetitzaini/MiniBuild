package org.example.minibuild.core;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Per-module external classpaths for the engine and dependency trees for the frontends.
 * Each tree has a ModuleRef root for its consuming module, including modules with no dependencies.
 */
public record ResolvedProject(
    ProjectSpec project,
    Map<String, List<ResolvedLibrary>> librariesByModule,
    Map<String, DependencyNode> dependencyTreesByModule
) {
    public ResolvedProject {
        Objects.requireNonNull(project, "project");
        var classpaths = new HashMap<String, List<ResolvedLibrary>>();
        librariesByModule.forEach((module, libraries) -> classpaths.put(module, List.copyOf(libraries)));
        librariesByModule = Map.copyOf(classpaths);
        dependencyTreesByModule = Map.copyOf(dependencyTreesByModule);
    }
}

package org.example.minibuild.resolver;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Function;
import org.example.minibuild.core.*;

public final class LocalDependencyResolver implements DependencyResolver {
    private final Function<Path, ArtifactRepository> repositories;

    public LocalDependencyResolver() {
        this(LocalRepository::new);
    }

    public LocalDependencyResolver(Function<Path, ArtifactRepository> repositories) {
        this.repositories = Objects.requireNonNull(repositories);
    }

    @Override
    public ResolvedProject resolve(ProjectSpec project, Path localRepository, ConflictStrategy strategy)
            throws MiniBuildException {
        return resolveWithPolicy(project, localRepository, ConflictResolutionPolicy.forStrategy(strategy));
    }

    /** Allows callers to supply a policy independently of the built-in CLI and GUI choices. */
    public ResolvedProject resolveWithPolicy(ProjectSpec project, Path localRepository,
                                             ConflictResolutionPolicy policy) throws MiniBuildException {
        Objects.requireNonNull(policy, "policy");
        var repository = repositories.apply(localRepository);
        var modules = new LinkedHashMap<String, ModuleSpec>();
        for (var module : project.modules()) {
            if (modules.put(module.name(), module) != null) {
                throw new MiniBuildException("Duplicate module " + module.name());
            }
        }
        var libraries = new LinkedHashMap<String, List<ResolvedLibrary>>();
        var trees = new LinkedHashMap<String, DependencyNode>();
        for (String name : modules.keySet()) {
            var resolution = new ModuleResolution(modules, repository, policy);
            trees.put(name, resolution.resolve(name));
            libraries.put(name, resolution.libraries());
        }
        return new ResolvedProject(project, libraries, trees);
    }
}

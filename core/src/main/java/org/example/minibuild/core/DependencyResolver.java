package org.example.minibuild.core;

import java.nio.file.Path;

/** Resolves the dependency tree and external classpath for each consuming module. */
public interface DependencyResolver {
    ResolvedProject resolve(
        ProjectSpec project,
        Path localRepository,
        ConflictStrategy strategy
    ) throws MiniBuildException;
}

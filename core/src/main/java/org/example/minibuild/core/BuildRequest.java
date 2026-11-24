package org.example.minibuild.core;

import java.util.List;
import java.util.Objects;

/** An empty target list requests the package task of every module. */
public record BuildRequest(ProjectInput project, List<TaskId> targets, int parallelism) {
    public BuildRequest {
        Objects.requireNonNull(project, "project");
        targets = List.copyOf(targets);
        if (parallelism < 1) {
            throw new IllegalArgumentException("parallelism must be positive");
        }
    }
}

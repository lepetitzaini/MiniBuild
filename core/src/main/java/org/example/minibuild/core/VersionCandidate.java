package org.example.minibuild.core;

import java.util.List;
import java.util.Objects;

/** The request, matching local version, and path from the consuming module to the library. */
public record VersionCandidate(
    List<String> dependencyPath,
    String requestedVersion,
    String candidateVersion
) {
    public VersionCandidate {
        dependencyPath = List.copyOf(dependencyPath);
        Objects.requireNonNull(requestedVersion, "requestedVersion");
        Objects.requireNonNull(candidateVersion, "candidateVersion");
    }
}

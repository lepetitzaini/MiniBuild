package org.example.minibuild.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** One selected external JAR and the information used to explain the choice. */
public record ResolvedLibrary(
    ArtifactId artifact,
    String selectedVersion,
    Path jar,
    List<VersionCandidate> candidates,
    boolean conflict,
    String explanation
) {
    public ResolvedLibrary {
        Objects.requireNonNull(artifact, "artifact");
        Objects.requireNonNull(selectedVersion, "selectedVersion");
        jar = jar.toAbsolutePath().normalize();
        candidates = List.copyOf(candidates);
        Objects.requireNonNull(explanation, "explanation");
    }
}

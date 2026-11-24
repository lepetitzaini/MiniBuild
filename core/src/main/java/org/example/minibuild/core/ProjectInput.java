package org.example.minibuild.core;

import java.nio.file.Path;
import java.util.Objects;

/** Files and version-selection rule for one inspection or build. */
public record ProjectInput(Path descriptorFile, Path localRepository, ConflictStrategy strategy) {
    public ProjectInput {
        descriptorFile = descriptorFile.toAbsolutePath().normalize();
        localRepository = localRepository.toAbsolutePath().normalize();
        Objects.requireNonNull(strategy, "strategy");
    }
}

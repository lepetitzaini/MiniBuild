package org.example.minibuild.core;

import java.util.Objects;
import java.util.Set;

/** A declared edge. Its exclusions apply to transitive libraries reached through this edge. */
public sealed interface DependencySpec {
    Set<ArtifactId> exclusions();

    record ModuleRef(String module, Set<ArtifactId> exclusions) implements DependencySpec {
        public ModuleRef {
            Objects.requireNonNull(module, "module");
            exclusions = Set.copyOf(exclusions);
        }
    }

    record LibraryRef(ArtifactId artifact, String versionRequirement, Set<ArtifactId> exclusions)
        implements DependencySpec {
        public LibraryRef {
            Objects.requireNonNull(artifact, "artifact");
            Objects.requireNonNull(versionRequirement, "versionRequirement");
            exclusions = Set.copyOf(exclusions);
        }
    }
}

package org.example.minibuild.core;

import java.util.Objects;

/** Library identity shared by every version of a local artifact. */
public record ArtifactId(String group, String name) {
    public ArtifactId {
        Objects.requireNonNull(group, "group");
        Objects.requireNonNull(name, "name");
    }
}

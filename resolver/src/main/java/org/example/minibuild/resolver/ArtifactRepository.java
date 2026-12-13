package org.example.minibuild.resolver;

import java.nio.file.Path;
import java.util.List;
import org.example.minibuild.core.*;

public interface ArtifactRepository {
    List<Version> versions(ArtifactId id) throws MiniBuildException;
    Path jar(ArtifactId id, Version version) throws MiniBuildException;
    List<DependencySpec.LibraryRef> dependencies(ArtifactId id, Version version) throws MiniBuildException;
}

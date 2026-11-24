package org.example.minibuild.core;

import java.nio.file.Path;

/** Parses a descriptor. Syntax and field errors carry their source location. */
public interface DescriptorReader {
    ProjectSpec read(Path descriptorFile) throws MiniBuildException;
}

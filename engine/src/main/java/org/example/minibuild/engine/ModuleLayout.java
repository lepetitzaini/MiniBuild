package org.example.minibuild.engine;

import java.nio.file.Path;

/** Shared output locations for commands belonging to the same module. */
record ModuleLayout(String name, Path directory) {
    Path buildDirectory() {
        return directory.resolve("target/minibuild");
    }

    Path classes() {
        return buildDirectory().resolve("classes");
    }

    Path testClasses() {
        return buildDirectory().resolve("test-classes");
    }

    Path jar() {
        return directory.resolve("target").resolve(name + ".jar");
    }
}

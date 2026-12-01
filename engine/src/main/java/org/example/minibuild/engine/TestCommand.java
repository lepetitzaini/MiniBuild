package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

record TestCommand(ModuleLayout module, List<Path> classpath, JavaToolchain tools) implements BuildCommand {
    TestCommand {
        classpath = List.copyOf(classpath);
    }

    @Override
    public List<Path> outputs() {
        return List.of(module.testClasses());
    }

    @Override
    public void fingerprintInputs(Fingerprint hash) throws IOException {
        hash.addFiles(module.directory().resolve("src/test/java"));
        for (var path : classpath) {
            hash.addFiles(path);
        }
    }

    @Override
    public void execute(Consumer<String> log) throws Exception {
        tools.test(module.directory(), module.classes(), module.testClasses(), classpath, log);
    }
}

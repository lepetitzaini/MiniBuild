package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

record CompileCommand(ModuleLayout module, List<Path> classpath, JavaToolchain tools) implements BuildCommand {
    CompileCommand {
        classpath = List.copyOf(classpath);
    }

    private Path source() {
        return module.directory().resolve("src/main/java");
    }

    @Override
    public List<Path> outputs() {
        return List.of(module.classes());
    }

    @Override
    public void fingerprintInputs(Fingerprint hash) throws IOException {
        hash.addFiles(source());
        for (var path : classpath) {
            hash.addFiles(path);
        }
    }

    @Override
    public void execute(Consumer<String> log) throws IOException {
        tools.compile(source(), module.classes(), classpath, log);
    }
}

package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

record CleanCommand(ModuleLayout module) implements BuildCommand {
    @Override
    public List<Path> outputs() {
        return List.of();
    }

    @Override
    public boolean orderOnly() {
        return true;
    }

    @Override
    public void execute(Consumer<String> log) throws IOException {
        JavaTasks.remove(module.buildDirectory());
        Files.deleteIfExists(module.jar());
    }
}

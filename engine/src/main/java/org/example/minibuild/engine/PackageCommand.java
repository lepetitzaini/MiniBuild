package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

record PackageCommand(ModuleLayout module, JavaToolchain tools) implements BuildCommand {
    @Override
    public List<Path> outputs() {
        return List.of(module.jar());
    }

    @Override
    public void execute(Consumer<String> log) throws IOException {
        tools.pack(module.classes(), module.jar());
    }
}

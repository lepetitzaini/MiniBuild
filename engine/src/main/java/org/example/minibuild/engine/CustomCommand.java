package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import org.example.minibuild.core.CustomTaskSpec;

record CustomCommand(ModuleLayout module, CustomTaskSpec spec) implements BuildCommand {
    @Override
    public List<Path> outputs() {
        return spec.outputs().stream().map(module.directory()::resolve).toList();
    }

    @Override
    public void fingerprintInputs(Fingerprint hash) throws IOException {
        spec.command().forEach(hash::add);
        hash.add("inputs");
        for (var path : spec.inputs()) {
            hash.addFiles(module.directory().resolve(path));
        }
    }

    @Override
    public void execute(Consumer<String> log) throws Exception {
        JavaTasks.process(module.directory(), spec.command(), log);
    }
}

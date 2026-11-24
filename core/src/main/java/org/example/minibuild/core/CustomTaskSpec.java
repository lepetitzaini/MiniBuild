package org.example.minibuild.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/** Command is an argument list. Inputs and outputs are relative to the module directory. */
public record CustomTaskSpec(
    String name,
    List<TaskId> dependsOn,
    List<String> command,
    List<Path> inputs,
    List<Path> outputs
) {
    public CustomTaskSpec {
        Objects.requireNonNull(name, "name");
        dependsOn = List.copyOf(dependsOn);
        command = List.copyOf(command);
        if (command.isEmpty()) {
            throw new IllegalArgumentException("custom task command must contain an executable");
        }
        inputs = List.copyOf(inputs);
        outputs = List.copyOf(outputs);
        if (inputs.stream().anyMatch(Path::isAbsolute) || outputs.stream().anyMatch(Path::isAbsolute)) {
            throw new IllegalArgumentException("custom task paths must be relative to the module directory");
        }
    }
}

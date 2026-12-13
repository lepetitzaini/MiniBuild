package org.example.minibuild.engine;

import java.util.function.Consumer;
import org.example.minibuild.core.TaskId;
import org.example.minibuild.core.TaskOutcome;

@FunctionalInterface
public interface TaskAction {
    default boolean upToDate(TaskId id) throws Exception {
        return false;
    }

    TaskOutcome run(TaskId id, Consumer<String> log) throws Exception;
}

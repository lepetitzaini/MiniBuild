package org.example.minibuild.engine;

import java.io.IOException;
import java.util.Map;
import java.util.function.Consumer;
import org.example.minibuild.core.TaskId;
import org.example.minibuild.core.TaskOutcome;

/** Adapts the scheduler's task IDs to the commands bound for this build. */
final class ProjectTasks implements TaskAction {
    private final Map<TaskId, BuildCommand> commands;

    ProjectTasks(Map<TaskId, BuildCommand> commands) {
        this.commands = Map.copyOf(commands);
    }

    @Override
    public boolean upToDate(TaskId id) throws IOException {
        return commands.get(id).upToDate();
    }

    @Override
    public TaskOutcome run(TaskId id, Consumer<String> log) throws Exception {
        commands.get(id).execute(log);
        return TaskOutcome.SUCCEEDED;
    }
}

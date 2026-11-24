package org.example.minibuild.core;

import java.util.Map;
import java.util.Objects;

/** Terminal outcome of every planned task and the resolution used by this build. */
public record BuildResult(ResolvedProject resolution, Map<TaskId, TaskOutcome> outcomes) {
    public BuildResult {
        Objects.requireNonNull(resolution, "resolution");
        outcomes = Map.copyOf(outcomes);
    }

    public boolean successful() {
        return !outcomes.containsValue(TaskOutcome.FAILED)
            && !outcomes.containsValue(TaskOutcome.BLOCKED);
    }
}

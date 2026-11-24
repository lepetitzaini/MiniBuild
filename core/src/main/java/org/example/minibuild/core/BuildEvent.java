package org.example.minibuild.core;

import java.time.Instant;
import java.util.Objects;

/** Started and Finished share the same task ID. Skips and blocks emit only Finished. */
public sealed interface BuildEvent {
    TaskId task();
    Instant time();

    record Started(TaskId task, Instant time, String worker) implements BuildEvent {
        public Started {
            Objects.requireNonNull(task, "task");
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(worker, "worker");
        }
    }

    record LogLine(TaskId task, Instant time, String text) implements BuildEvent {
        public LogLine {
            Objects.requireNonNull(task, "task");
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(text, "text");
        }
    }

    record Finished(TaskId task, Instant time, TaskOutcome outcome, String detail) implements BuildEvent {
        public Finished {
            Objects.requireNonNull(task, "task");
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(detail, "detail");
        }
    }
}

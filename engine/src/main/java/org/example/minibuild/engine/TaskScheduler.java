package org.example.minibuild.engine;

import java.util.List;
import java.util.Map;
import org.example.minibuild.core.BuildListener;
import org.example.minibuild.core.MiniBuildException;
import org.example.minibuild.core.TaskId;
import org.example.minibuild.core.TaskOutcome;

/** Execute ready tasks and return the terminal outcome of every planned task. */
@FunctionalInterface
public interface TaskScheduler {
    Map<TaskId, TaskOutcome> execute(Map<TaskId, List<TaskId>> plan, int parallelism,
                                     BuildListener listener, TaskAction action) throws MiniBuildException;
}

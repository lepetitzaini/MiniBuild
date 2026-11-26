package org.example.minibuild.engine;

import java.util.List;
import java.util.Map;
import org.example.minibuild.core.MiniBuildException;
import org.example.minibuild.core.ResolvedProject;
import org.example.minibuild.core.TaskId;

/** Builds a closed prerequisite graph for the requested targets. */
@FunctionalInterface
public interface TaskPlanner {
    Map<TaskId, List<TaskId>> plan(ResolvedProject project, List<TaskId> targets) throws MiniBuildException;
}

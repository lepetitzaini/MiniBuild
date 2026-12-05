package org.example.minibuild.engine;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.example.minibuild.core.*;

/** A single coordinator owns the graph. Workers never wait for prerequisites. */
public final class TaskExecutor implements TaskScheduler {
    private record Completion(TaskId id, TaskOutcome outcome) {}

    @Override
    public Map<TaskId, TaskOutcome> execute(Map<TaskId, List<TaskId>> plan, int parallelism,
                                             BuildListener listener, TaskAction action)
            throws MiniBuildException {
        var outcomes = new LinkedHashMap<TaskId, TaskOutcome>();
        var remaining = new HashMap<TaskId, Integer>();
        var dependents = new HashMap<TaskId, List<TaskId>>();
        var ready = new ArrayDeque<TaskId>();
        plan.forEach((id, deps) -> {
            remaining.put(id, deps.size());
            if (deps.isEmpty()) {
                ready.add(id);
            }
            for (var dep : deps) {
                dependents.computeIfAbsent(dep, key -> new ArrayList<>()).add(id);
            }
        });
        try (var pool = Executors.newFixedThreadPool(parallelism)) {
            var results = new ExecutorCompletionService<Completion>(pool);
            int running = 0;
            while (outcomes.size() < plan.size()) {
                while (!ready.isEmpty() && running < parallelism) {
                    var id = ready.remove();
                    boolean blocked = plan.get(id).stream().map(outcomes::get)
                            .anyMatch(s -> s == TaskOutcome.FAILED || s == TaskOutcome.BLOCKED);
                    results.submit(() -> run(id, blocked, listener, action));
                    running++;
                }
                if (running == 0) {
                    throw new MiniBuildException("Unresolvable task prerequisites");
                }
                var completed = results.take().get();
                running--;
                outcomes.put(completed.id(), completed.outcome());
                for (var next : dependents.getOrDefault(completed.id(), List.of())) {
                    if (remaining.merge(next, -1, Integer::sum) == 0) {
                        ready.add(next);
                    }
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new MiniBuildException("Build interrupted", ex);
        } catch (ExecutionException ex) {
            throw new MiniBuildException("Build worker failed", ex.getCause());
        }
        return Map.copyOf(outcomes);
    }

    private Completion run(TaskId id, boolean blocked, BuildListener listener, TaskAction action) {
        TaskOutcome outcome = TaskOutcome.BLOCKED;
        String detail = "Failed prerequisite";
        if (!blocked) {
            try {
                if (action.upToDate(id)) {
                    outcome = TaskOutcome.SKIPPED;
                } else {
                    listener.onEvent(new BuildEvent.Started(id, Instant.now(), Thread.currentThread().getName()));
                    outcome = action.run(id, text -> listener.onEvent(new BuildEvent.LogLine(id, Instant.now(), text)));
                }
                detail = outcome.name();
            } catch (Exception ex) {
                outcome = TaskOutcome.FAILED;
                detail = ex.toString();
            }
        }
        listener.onEvent(new BuildEvent.Finished(id, Instant.now(), outcome, detail));
        return new Completion(id, outcome);
    }
}

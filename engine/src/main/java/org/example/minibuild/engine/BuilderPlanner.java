package org.example.minibuild.engine;

import java.util.*;
import org.example.minibuild.core.*;

/** Builds a prerequisite graph restricted to the requested targets. */
public final class BuilderPlanner implements TaskPlanner {
    public List<TaskId> directPrerequisites(TaskId task) {
        return switch (task.name()) {
            case "package" -> List.of(new TaskId(task.module(), "test"));
            case "test" -> List.of(new TaskId(task.module(), "compile"));
            case "compile", "clean" -> List.of();
            default -> throw new IllegalArgumentException("Unknown built-in task " + task);
        };
    }

    @Override
    public Map<TaskId, List<TaskId>> plan(ResolvedProject project, List<TaskId> targets)
            throws MiniBuildException {
        var rules = new LinkedHashMap<TaskId, List<TaskId>>();
        var requested = new LinkedHashSet<>(targets);
        for (var module : project.project().modules()) {
            String name = module.name();
            if (targets.isEmpty()) {
                requested.add(new TaskId(name, "package"));
            }
            var compile = new TaskId(name, "compile");
            var dependencies = module.dependencies().stream()
                    .filter(DependencySpec.ModuleRef.class::isInstance)
                    .map(DependencySpec.ModuleRef.class::cast)
                    .map(ref -> new TaskId(ref.module(), "compile")).distinct().toList();
            rules.put(compile, dependencies);
            for (String builtIn : List.of("clean", "test", "package")) {
                var id = new TaskId(name, builtIn);
                rules.put(id, directPrerequisites(id));
            }
            for (var custom : module.customTasks()) {
                var id = new TaskId(name, custom.name());
                if (rules.putIfAbsent(id, custom.dependsOn()) != null) {
                    throw new MiniBuildException("Duplicate task " + id);
                }
            }
        }
        var plan = new LinkedHashMap<TaskId, List<TaskId>>();
        for (var target : requested) {
            include(target, rules, plan, new LinkedHashSet<>());
        }
        // Clean must finish before any task writes back into the same module.
        plan.replaceAll((id, deps) -> {
            var clean = new TaskId(id.module(), "clean");
            if (id.equals(clean) || !plan.containsKey(clean) || deps.contains(clean)) {
                return deps;
            }
            var ordered = new ArrayList<>(deps);
            ordered.addFirst(clean);
            return List.copyOf(ordered);
        });
        return Collections.unmodifiableMap(plan);
    }

    private void include(TaskId id, Map<TaskId, List<TaskId>> rules, Map<TaskId, List<TaskId>> plan,
                         Set<TaskId> visiting) throws MiniBuildException {
        if (plan.containsKey(id)) {
            return;
        }
        if (!rules.containsKey(id)) {
            throw new MiniBuildException("Unknown task " + id);
        }
        if (!visiting.add(id)) {
            throw new MiniBuildException("Task cycle: " + visiting + " -> " + id);
        }
        for (var dependency : rules.get(id)) {
            include(dependency, rules, plan, visiting);
        }
        visiting.remove(id);
        plan.put(id, rules.get(id));
    }
}

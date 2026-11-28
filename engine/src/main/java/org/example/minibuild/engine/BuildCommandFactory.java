package org.example.minibuild.engine;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import org.example.minibuild.core.*;

/** Bind task IDs to commands after planning, before any task can touch the filesystem. */
final class BuildCommandFactory {
    private final ResolvedProject project;
    private final Map<TaskId, List<TaskId>> plan;
    private final Map<String, ModuleLayout> modules = new HashMap<>();

    BuildCommandFactory(ResolvedProject project, Map<TaskId, List<TaskId>> plan) throws MiniBuildException {
        this.project = project;
        this.plan = plan;
        var root = project.project().rootDirectory();
        var used = new HashSet<Path>();
        for (var module : project.project().modules()) {
            var directory = root.resolve(module.directory()).normalize();
            if (!directory.startsWith(root) || !used.add(directory)
                    || !module.name().matches("[\\w-][\\w.-]*")) {
                throw new MiniBuildException("Invalid or duplicate module location for " + module.name());
            }
            var layout = new ModuleLayout(module.name(), directory);
            // Never follow a symlink into an unrelated output tree during clean or compilation.
            Path current = root;
            for (Path part : root.relativize(layout.buildDirectory())) {
                current = current.resolve(part);
                if (Files.isSymbolicLink(current)) {
                    throw new MiniBuildException("Symbolic link in output path: " + current);
                }
            }
            modules.put(module.name(), layout);
        }
    }

    Map<TaskId, BuildCommand> bind(JavaToolchain tools) {
        var commands = new HashMap<TaskId, BuildCommand>();
        for (var spec : project.project().modules()) {
            var name = spec.name();
            var module = modules.get(name);
            var paths = new LinkedHashSet<Path>();
            includeModules(new TaskId(name, "compile"), paths);
            project.librariesByModule().get(name).forEach(library -> paths.add(library.jar()));
            var classpath = List.copyOf(paths);

            commands.put(new TaskId(name, "clean"), new CleanCommand(module));
            commands.put(new TaskId(name, "compile"), new CompileCommand(module, classpath, tools));
            commands.put(new TaskId(name, "test"), new TestCommand(module, classpath, tools));
            commands.put(new TaskId(name, "package"), new PackageCommand(module, tools));
            for (var task : spec.customTasks()) {
                commands.put(new TaskId(name, task.name()), new CustomCommand(module, task));
            }
        }
        commands.keySet().retainAll(plan.keySet());
        return Map.copyOf(commands);
    }

    private void includeModules(TaskId compile, Set<Path> paths) {
        for (var dep : plan.getOrDefault(compile, List.of())) {
            if (dep.name().equals("compile") && paths.add(modules.get(dep.module()).classes())) {
                includeModules(dep, paths);
            }
        }
    }
}

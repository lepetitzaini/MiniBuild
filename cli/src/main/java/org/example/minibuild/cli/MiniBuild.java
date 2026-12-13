package org.example.minibuild.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.*;
import org.example.minibuild.core.*;
import org.example.minibuild.bootstrap.BuildServices;

public final class MiniBuild {
    private final BuildService service;
    private final PrintStream out;
    private final PrintStream errors;

    public MiniBuild(BuildService service, PrintStream out, PrintStream errors) {
        this.service = service;
        this.out = out;
        this.errors = errors;
    }

    public static void main(String[] args) {
        System.exit(new MiniBuild(BuildServices.create(), System.out, System.err).run(args));
    }

    public int run(String... args) {
        if (args.length < 3 || !(args[0].equals("inspect") || args[0].equals("build"))
                || (args[0].equals("inspect") && args.length > 4)) {
            errors.println("Usage: inspect|build DESCRIPTOR REPOSITORY [nearest-wins|highest-version] [module:task ...]");
            return 2;
        }
        try {
            var strategy = args.length < 4 ? ConflictStrategy.NEAREST_WINS
                    : ConflictStrategy.valueOf(args[3].replace('-', '_').toUpperCase(Locale.ROOT));
            var input = new ProjectInput(Path.of(args[1]), Path.of(args[2]), strategy);
            if (args[0].equals("inspect")) {
                printResolution(service.inspect(input));
                return 0;
            }
            var targets = new ArrayList<TaskId>();
            for (int i = 4; i < args.length; i++) {
                String[] parts = args[i].split(":", -1);
                if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank()) {
                    throw new IllegalArgumentException("Expected module:task, got " + args[i]);
                }
                targets.add(new TaskId(parts[0], parts[1]));
            }
            var request = new BuildRequest(input, targets, Runtime.getRuntime().availableProcessors());
            var result = service.build(request, this::printEvent);
            return result.successful() ? 0 : 1;
        } catch (IllegalArgumentException ex) {
            errors.println(ex.getMessage());
            return 2;
        } catch (MiniBuildException ex) {
            errors.println(ex.getMessage());
            return 1;
        }
    }

    private void printEvent(BuildEvent event) {
        String label = event.task().module() + ":" + event.task().name();
        switch (event) {
            case BuildEvent.Started start -> out.println(label + " started on " + start.worker());
            case BuildEvent.LogLine line -> out.println(label + " " + line.text());
            case BuildEvent.Finished end -> out.println(label + " " + end.outcome()
                    + (end.detail().equals(end.outcome().name()) ? "" : " " + end.detail()));
        }
    }

    private void printResolution(ResolvedProject project) {
        for (var module : project.project().modules()) {
            out.println(module.name());
            for (var library : project.librariesByModule().get(module.name())) {
                var id = library.artifact();
                out.printf("  %s:%s:%s  %s%n", id.group(), id.name(), library.selectedVersion(),
                        library.explanation());
                for (var request : library.candidates()) {
                    out.printf("    %s requested %s%n", String.join(" -> ", request.dependencyPath()),
                            request.requestedVersion());
                }
            }
        }
    }
}

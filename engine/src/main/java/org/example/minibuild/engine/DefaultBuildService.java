package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.*;
import java.util.Objects;
import java.util.function.Function;
import org.example.minibuild.core.*;

public final class DefaultBuildService implements BuildService {
    private final DescriptorReader reader;
    private final DependencyResolver resolver;
    private final TaskPlanner planner;
    private final TaskScheduler scheduler;
    private final Function<Path, BuildCache> cacheFactory;
    private final JavaToolchain tools;

    /** The cache is scoped to the resolved project root. Commands and task state are per build. */
    public DefaultBuildService(DescriptorReader reader, DependencyResolver resolver,
                               TaskPlanner planner, TaskScheduler scheduler,
                               Function<Path, BuildCache> cacheFactory, JavaToolchain tools) {
        this.reader = Objects.requireNonNull(reader);
        this.resolver = Objects.requireNonNull(resolver);
        this.planner = Objects.requireNonNull(planner);
        this.scheduler = Objects.requireNonNull(scheduler);
        this.cacheFactory = Objects.requireNonNull(cacheFactory);
        this.tools = Objects.requireNonNull(tools);
    }

    @Override
    public ResolvedProject inspect(ProjectInput input) throws MiniBuildException {
        var spec = reader.read(input.descriptorFile());
        return resolver.resolve(spec, input.localRepository(), input.strategy());
    }

    @Override
    public BuildResult build(BuildRequest request, BuildListener listener) throws MiniBuildException {
        var project = inspect(request.project());
        var plan = planner.plan(project, request.targets());
        var root = project.project().rootDirectory();
        try {
            var lockFile = Files.createDirectories(root.resolve(".minibuild")).resolve("build.lock");
            try (var channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                 var lock = channel.tryLock()) {
                if (lock == null) {
                    throw new MiniBuildException("Build already running in " + root);
                }
                var commands = new BuildCommandFactory(project, plan).bind(tools);
                var incremental = IncrementalCommand.decorate(plan, commands, cacheFactory.apply(root));
                var tasks = new ProjectTasks(incremental);
                var outcomes = scheduler.execute(plan, request.parallelism(), listener, tasks);
                return new BuildResult(project, outcomes);
            }
        } catch (OverlappingFileLockException ex) {
            throw new MiniBuildException("Build already running in " + root, ex);
        } catch (IOException ex) {
            throw new MiniBuildException("Cannot access build state in " + root, ex);
        }
    }
}

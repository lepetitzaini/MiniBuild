package org.example.minibuild.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DependencyInjectionTest {
    @TempDir Path root;

    private ProjectInput input() {
        return new ProjectInput(root.resolve("virtual.json"), root.resolve("repo"), ConflictStrategy.HIGHEST_VERSION);
    }

    @Test
    void inspectionUsesOnlyReaderAndResolver() throws Exception {
        var input = input();
        var spec = new ProjectSpec(root, List.of());
        var expected = new ResolvedProject(spec, Map.of(), Map.of());
        var service = new DefaultBuildService(file -> {
            assertEquals(input.descriptorFile(), file);
            return spec;
        }, (project, repo, strategy) -> {
            assertSame(spec, project);
            assertEquals(input.localRepository(), repo);
            assertEquals(input.strategy(), strategy);
            return expected;
        }, (project, targets) -> fail("planned during inspection"),
           (plan, workers, listener, action) -> fail("scheduled during inspection"),
           path -> fail("created a cache during inspection"), new JavaTasks());

        assertSame(expected, service.inspect(input));
        assertFalse(Files.exists(root.resolve(".minibuild")));
    }

    @Test
    void buildUsesInjectedPlannerSchedulerToolchainAndProjectCache() throws Exception {
        var module = new ModuleSpec("app", Path.of("app"), List.of(), List.of());
        var spec = new ProjectSpec(root.resolve("workspace"), List.of(module));
        var resolved = new ResolvedProject(spec, Map.of("app", List.of()), Map.of());
        var compile = new TaskId("app", "compile");
        var plan = Map.of(compile, List.<TaskId>of());
        var cacheRoots = new ArrayList<Path>();
        var events = new CopyOnWriteArrayList<BuildEvent>();
        BuildListener listener = events::add;
        var service = new DefaultBuildService(file -> spec, (project, repo, strategy) -> resolved,
                (project, targets) -> {
                    assertSame(resolved, project);
                    assertEquals(List.of(compile), targets);
                    return plan;
                },
                (tasks, workers, sink, action) -> {
                    assertSame(plan, tasks);
                    assertEquals(3, workers);
                    assertSame(listener, sink);
                    return new TaskExecutor().execute(tasks, workers, sink, action);
                },
                path -> {
                    cacheRoots.add(path);
                    return new FileBuildCache(path.resolve("alternate"));
                }, new FakeCompiler());

        var request = new BuildRequest(input(), List.of(compile), 3);
        assertEquals(TaskOutcome.SUCCEEDED, service.build(request, listener).outcomes().get(compile));
        assertTrue(events.stream().anyMatch(e -> e instanceof BuildEvent.LogLine line
                && line.text().equals("fake compiler")));
        assertEquals(TaskOutcome.SKIPPED, service.build(request, listener).outcomes().get(compile));
        assertEquals(List.of(spec.rootDirectory(), spec.rootDirectory()), cacheRoots);
        assertTrue(Files.isDirectory(spec.rootDirectory().resolve("alternate/.minibuild/cache")));
        assertFalse(Files.exists(spec.rootDirectory().resolve(".minibuild/cache")));
    }

    @Test
    void projectLockIsAcquiredBeforeOpeningTheCache() throws Exception {
        var spec = new ProjectSpec(root, List.of());
        var lockFile = Files.createDirectories(root.resolve(".minibuild")).resolve("build.lock");
        var service = new DefaultBuildService(file -> spec,
                (project, repository, strategy) -> new ResolvedProject(project, Map.of(), Map.of()),
                new BuilderPlanner(), new TaskExecutor(),
                path -> fail("Opened a cache while another build holds the lock"), new FakeCompiler());

        try (var channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            var request = new BuildRequest(input(), List.of(), 1);
            var failure = assertThrows(MiniBuildException.class, () -> service.build(request, event -> {}));
            assertTrue(failure.getMessage().contains("Build already running"));
        }
    }

    private static final class FakeCompiler implements JavaToolchain {
        @Override
        public void compile(Path source, Path output, List<Path> classpath, Consumer<String> log) throws IOException {
            Files.createDirectories(output);
            log.accept("fake compiler");
        }

        @Override
        public void test(Path module, Path classes, Path output, List<Path> classpath, Consumer<String> log) {
            fail("Unexpected test task");
        }

        @Override
        public void pack(Path classes, Path jar) {
            fail("Unexpected package task");
        }
    }
}

package org.example.minibuild.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildServiceTest {
    @TempDir Path root;

    private ProjectInput input() {
        return new ProjectInput(root.resolve("virtual.json"), root, ConflictStrategy.NEAREST_WINS);
    }

    // These fixtures have module edges only. No descriptor parser or artifact repository is needed.
    private BuildService service(ModuleSpec... modules) {
        var spec = new ProjectSpec(root, List.of(modules));
        var libraries = new HashMap<String, List<ResolvedLibrary>>();
        for (var module : modules) {
            libraries.put(module.name(), List.of());
        }
        return new DefaultBuildService(file -> spec,
                (project, repo, strategy) -> new ResolvedProject(project, libraries, Map.of()),
                new BuilderPlanner(), new TaskExecutor(), FileBuildCache::new, new JavaTasks());
    }

    private CustomTaskSpec task(String name, TaskId... dependencies) {
        return new CustomTaskSpec(name, List.of(dependencies), List.of("unused"), List.of(), List.of());
    }

    @Test
    void planHonorsCustomTasksAndDetectsCycles() throws Exception {
        var app = new ModuleSpec("app", Path.of("app"), List.of(), List.of(
                task("est"), task("a", new TaskId("app", "b")), task("b", new TaskId("app", "a"))));
        var planner = new BuilderPlanner();
        var resolution = service(app).inspect(input());
        var est = new TaskId("app", "est");
        assertEquals(Map.of(est, List.of()), planner.plan(resolution, List.of(est)));
        assertThrows(MiniBuildException.class,
                () -> planner.plan(resolution, List.of(new TaskId("app", "a"))));
        assertThrows(MiniBuildException.class,
                () -> planner.plan(resolution, List.of(new TaskId("app", "missing"))));
    }

    @Test
    void independentTasksOverlapAndFailuresBlockOnlyDependents() throws Exception {
        var left = new TaskId("left", "compile");
        var right = new TaskId("right", "compile");
        var join = new TaskId("app", "compile");
        var barrier = new CyclicBarrier(2);
        var events = new CopyOnWriteArrayList<BuildEvent>();
        var outcomes = new TaskExecutor().execute(Map.of(left, List.of(), right, List.of(),
                join, List.of(left, right)), 2, events::add, (task, log) -> {
            if (task.equals(join)) {
                fail("Blocked action ran");
            }
            barrier.await(5, TimeUnit.SECONDS);
            if (task.equals(left)) {
                throw new Exception("intentional failure");
            }
            return TaskOutcome.SUCCEEDED;
        });
        assertEquals(Map.of(left, TaskOutcome.FAILED, right, TaskOutcome.SUCCEEDED,
                join, TaskOutcome.BLOCKED), outcomes);
        assertEquals(3, events.stream().filter(BuildEvent.Finished.class::isInstance).count());
    }

    @Test
    void buildsSkipsInvalidatesAndRecovers() throws Exception {
        var service = service(
                new ModuleSpec("base", Path.of("base"), List.of(), List.of()),
                new ModuleSpec("app", Path.of("app"),
                        List.of(new DependencySpec.ModuleRef("base", Set.of())), List.of()),
                new ModuleSpec("other", Path.of("other"), List.of(), List.of()));
        Path source = Files.createDirectories(root.resolve("base/src/main/java")).resolve("Base.java");
        Files.writeString(source, "public class Base {}");
        Files.writeString(Files.createDirectories(root.resolve("app/src/main/java")).resolve("App.java"),
                "public class App extends Base {}");
        var request = new BuildRequest(input(), List.of(), 2);
        var events = new CopyOnWriteArrayList<BuildEvent>();
        assertTrue(service.build(request, events::add).successful(), events::toString);
        var second = service.build(request, events::add);
        assertEquals(9, second.outcomes().size());
        assertTrue(second.outcomes().values().stream().allMatch(s -> s == TaskOutcome.SKIPPED));
        Files.writeString(source, "public class Base {} // content changed");
        var rebuilt = service.build(request, events::add);
        rebuilt.outcomes().forEach((id, outcome) -> assertEquals(
                id.module().equals("other") ? TaskOutcome.SKIPPED : TaskOutcome.SUCCEEDED, outcome));
        var jar = root.resolve("app/target/app.jar");
        Files.writeString(jar, "damaged");
        assertEquals(TaskOutcome.SUCCEEDED, service.build(request, events::add)
                .outcomes().get(new TaskId("app", "package")));
        Files.writeString(source, "invalid");
        var failed = service.build(request, events::add);
        assertEquals(TaskOutcome.FAILED, failed.outcomes().get(new TaskId("base", "compile")));
        assertEquals(TaskOutcome.BLOCKED, failed.outcomes().get(new TaskId("app", "package")));
        Files.writeString(source, "public class Base {}");
        assertTrue(service.build(request, events::add).successful());
    }

    @Test
    void cleanPreservesCustomOutputsOutsideTheBuildDirectoryAndTheirCacheEntries() throws Exception {
        var app = Files.createDirectories(root.resolve("app"));
        Files.writeString(app.resolve("config.txt"), "one");
        var marker = Files.writeString(app.resolve("ready.txt"), "ready");
        var probe = new CustomTaskSpec("probe", List.of(), List.of("java", "-version"),
                List.of(Path.of("config.txt")), List.of(Path.of("ready.txt")));
        var service = service(new ModuleSpec("app", Path.of("app"), List.of(), List.of(probe)));
        var id = new TaskId("app", "probe");
        var clean = new TaskId("app", "clean");
        var request = new BuildRequest(input(), List.of(id, clean), 2);

        assertEquals(TaskOutcome.SUCCEEDED, service.build(request, e -> {}).outcomes().get(id));
        var second = service.build(request, e -> {});
        assertEquals(TaskOutcome.SUCCEEDED, second.outcomes().get(clean));
        assertEquals(TaskOutcome.SKIPPED, second.outcomes().get(id));

        Files.delete(marker);
        assertEquals(TaskOutcome.FAILED, service.build(request, e -> {}).outcomes().get(id));
    }

    @Test
    void forkedJunitFailurePreventsPackaging() throws Exception {
        var service = service(new ModuleSpec("app", Path.of("app"), List.of(), List.of()));
        var dir = Files.createDirectories(root.resolve("app/src/test/java"));
        Files.writeString(dir.resolve("ExampleTest.java"), """
            class ExampleTest {
                @org.junit.jupiter.api.Test void fails() { throw new AssertionError("forked"); }
            }
            """);
        var events = new CopyOnWriteArrayList<BuildEvent>();
        var result = service.build(new BuildRequest(input(), List.of(), 1), events::add);
        assertEquals(TaskOutcome.FAILED, result.outcomes().get(new TaskId("app", "test")));
        assertTrue(events.stream().anyMatch(e -> e instanceof BuildEvent.LogLine line
                && line.text().contains("forked")), events::toString);
    }
}

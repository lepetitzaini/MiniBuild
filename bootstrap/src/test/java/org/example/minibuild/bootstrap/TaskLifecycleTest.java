package org.example.minibuild.bootstrap;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TaskLifecycleTest {
    @TempDir Path root;
    private final BuildService service = BuildServices.create();
    private final List<BuildEvent> events = new CopyOnWriteArrayList<>();

    private BuildResult run(String... names) throws Exception {
        var input = new ProjectInput(root.resolve("minibuild.json"), root, ConflictStrategy.NEAREST_WINS);
        var targets = Arrays.stream(names).map(name -> new TaskId("app", name)).toList();
        events.clear();
        return service.build(new BuildRequest(input, targets, 2), events::add);
    }

    @Test
    void customTaskLogsAndCacheHitsHaveDifferentEventSequences() throws Exception {
        Files.writeString(root.resolve("minibuild.json"), """
            {"modules":[{"name":"app","directory":"app","customTasks":[{
              "name":"generate","command":["java","Generate.java","two words"],
              "inputs":["Generate.java","source.txt"],"outputs":["result.txt"]
            }]}]}
            """);
        var app = Files.createDirectories(root.resolve("app"));
        Files.writeString(app.resolve("Generate.java"), """
            import java.nio.file.*;
            class Generate {
                public static void main(String[] args) throws Exception {
                    Files.writeString(Path.of("result.txt"), args[0] + Files.readString(Path.of("source.txt")));
                    System.out.println("generated");
                }
            }
            """);
        Files.writeString(app.resolve("source.txt"), " A");
        assertTrue(run("generate").successful(), events::toString);
        assertEquals("two words A", Files.readString(app.resolve("result.txt")));
        assertInstanceOf(BuildEvent.Started.class, events.getFirst());
        assertTrue(events.stream().anyMatch(e -> e instanceof BuildEvent.LogLine line
                && line.text().equals("generated")));
        assertEquals(TaskOutcome.SUCCEEDED, ((BuildEvent.Finished) events.getLast()).outcome());

        assertTrue(run("generate").successful());
        assertEquals(1, events.size());
        assertEquals(TaskOutcome.SKIPPED, ((BuildEvent.Finished) events.getFirst()).outcome());
        Files.writeString(app.resolve("source.txt"), " B");
        assertTrue(run("generate").successful());
        assertEquals("two words B", Files.readString(app.resolve("result.txt")));
    }

    @Test
    void customTaskReceivesExactArgumentsAndRebuildsOnWhitespaceChanges() throws Exception {
        var app = Files.createDirectories(root.resolve("app"));
        Files.writeString(app.resolve("Echo.java"), """
            import java.nio.file.*;
            class Echo {
                public static void main(String[] args) throws Exception {
                    Files.writeString(Path.of("args.txt"), String.join("|", args));
                }
            }
            """);
        var descriptor = root.resolve("minibuild.json");
        String project = """
            {"modules":[{"name":"app","directory":"app","customTasks":[{
              "name":"echo","command":["java","Echo.java","  hello  ","","  ","end"],
              "inputs":["Echo.java"],"outputs":["args.txt"]
            }]}]}
            """;
        Files.writeString(descriptor, project);
        assertTrue(run("echo").successful(), events::toString);
        assertEquals("  hello  ||  |end", Files.readString(app.resolve("args.txt")));

        Files.writeString(descriptor, project.replace("  hello  ", "hello"));
        assertTrue(run("echo").successful(), events::toString);
        assertEquals("hello||  |end", Files.readString(app.resolve("args.txt")));
    }

    @Test
    void explicitCleanRunsBeforeCompilationEvenWhenRequestedLast() throws Exception {
        Files.writeString(root.resolve("minibuild.json"), """
            {"modules":[{"name":"app","directory":"app"}]}
            """);
        var source = Files.createDirectories(root.resolve("app/src/main/java"));
        Files.writeString(source.resolve("App.java"), "public class App {}");
        assertTrue(run("package").successful());
        var jar = root.resolve("app/target/app.jar");
        assertTrue(Files.exists(jar));
        var result = run("package", "clean");
        assertTrue(result.successful(), events::toString);
        var completed = events.stream().filter(BuildEvent.Finished.class::isInstance)
                .map(e -> e.task().name()).toList();
        assertEquals(List.of("clean", "compile", "test", "package"), completed);
        assertTrue(result.outcomes().values().stream().allMatch(s -> s == TaskOutcome.SUCCEEDED));
        assertTrue(Files.exists(jar));
        assertTrue(run("clean").successful());
        assertFalse(Files.exists(jar));
        assertTrue(Files.exists(source.resolve("App.java")));
    }

    @Test
    void missingDeclaredOutputFailsAndBlocksConsumers() throws Exception {
        Files.createDirectory(root.resolve("app"));
        Files.writeString(root.resolve("minibuild.json"), """
            {"modules":[{"name":"app","directory":"app","customTasks":[
              {"name":"generate","command":["java","-version"],"outputs":["missing.txt"]},
              {"name":"consume","dependsOn":["generate"],"command":["java","-version"]}
            ]}]}
            """);

        var result = run("consume");
        var generate = new TaskId("app", "generate");
        var consume = new TaskId("app", "consume");
        assertEquals(TaskOutcome.FAILED, result.outcomes().get(generate));
        assertEquals(TaskOutcome.BLOCKED, result.outcomes().get(consume));
        assertTrue(events.stream().anyMatch(e -> e instanceof BuildEvent.Finished end
                && end.task().equals(generate) && end.detail().contains("Missing output")));
        assertFalse(events.stream().anyMatch(e -> e instanceof BuildEvent.Started && e.task().equals(consume)));
    }

    @Test
    void outputlessTaskInvalidatesItsConsumerEvenWhenFilesAreUnchanged() throws Exception {
        var app = Files.createDirectory(root.resolve("app"));
        Files.writeString(app.resolve("stable.txt"), "unchanged");
        Files.writeString(root.resolve("minibuild.json"), """
            {"modules":[{"name":"app","directory":"app","customTasks":[
              {"name":"probe","command":["java","-version"]},
              {"name":"consume","dependsOn":["probe"],"command":["java","-version"],"outputs":["stable.txt"]}
            ]}]}
            """);

        assertTrue(run("consume").successful());
        var second = run("consume");
        assertEquals(TaskOutcome.SUCCEEDED, second.outcomes().get(new TaskId("app", "probe")));
        assertEquals(TaskOutcome.SUCCEEDED, second.outcomes().get(new TaskId("app", "consume")));
    }

    @Test
    void changingOnlyTestInputsLeavesCompilationCached() throws Exception {
        var tests = Files.createDirectories(root.resolve("app/src/test/java"));
        Files.writeString(root.resolve("minibuild.json"), """
            {"modules":[{"name":"app","directory":"app"}]}
            """);
        assertTrue(run("package").successful());
        Files.writeString(tests.resolve("fixture.txt"), "changed");
        var result = run("package");
        assertEquals(TaskOutcome.SKIPPED, result.outcomes().get(new TaskId("app", "compile")));
        assertEquals(TaskOutcome.SUCCEEDED, result.outcomes().get(new TaskId("app", "test")));
        assertEquals(TaskOutcome.SUCCEEDED, result.outcomes().get(new TaskId("app", "package")));
    }

    @Test
    void rejectsEscapingModuleBeforeRunningClean() throws Exception {
        Files.createDirectory(root.resolve("workspace"));
        Files.writeString(root.resolve("minibuild.json"), """
            {"rootDirectory":"workspace","modules":[{"name":"app","directory":"../outside"}]}
            """);
        var failure = assertThrows(MiniBuildException.class, () -> run("clean"));
        assertTrue(failure.getMessage().contains("Invalid or duplicate module location"));
        assertTrue(events.isEmpty());
    }
}

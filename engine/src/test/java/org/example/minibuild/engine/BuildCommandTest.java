package org.example.minibuild.engine;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.example.minibuild.core.BuildEvent;
import org.example.minibuild.core.TaskId;
import org.example.minibuild.core.TaskOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildCommandTest {
    @TempDir Path root;

    /** A test-only command exercises the invoker without a compiler or child process. */
    private record CopyCommand(ModuleLayout module) implements BuildCommand {
        private Path source() {
            return module.directory().resolve("source.txt");
        }

        @Override
        public List<Path> outputs() {
            return List.of(module.directory().resolve("copy.txt"));
        }

        @Override
        public void fingerprintInputs(Fingerprint hash) throws IOException {
            hash.addFiles(source());
        }

        @Override
        public void execute(Consumer<String> log) throws IOException {
            Files.writeString(outputs().getFirst(), Files.readString(source()));
            log.accept("copied");
        }
    }

    private final TaskId id = new TaskId("app", "copy");

    private BuildCommand copy() {
        return new CopyCommand(new ModuleLayout("app", root));
    }

    private ProjectTasks tasks() {
        return new ProjectTasks(IncrementalCommand.decorate(
                Map.of(id, List.of()), Map.of(id, copy()), new FileBuildCache(root)));
    }

    @Test
    void sameInvokerWorksWithOrWithoutCaching() throws Exception {
        Files.writeString(root.resolve("source.txt"), "one");
        var plain = new ProjectTasks(Map.of(id, copy()));
        var cached = tasks();
        assertFalse(cached.upToDate(id));
        cached.run(id, message -> {});
        assertTrue(tasks().upToDate(id));
        assertFalse(plain.upToDate(id));
        var messages = new ArrayList<String>();
        plain.run(id, messages::add);
        assertEquals(List.of("copied"), messages);
    }

    @Test
    void directExecutionAlsoChecksTheCacheAndForwardsCommandMetadata() throws Exception {
        Files.writeString(root.resolve("source.txt"), "one");
        var command = copy();
        var plan = Map.of(id, List.<TaskId>of());
        var commands = Map.of(id, command);
        var cache = new FileBuildCache(root);
        var decorated = IncrementalCommand.decorate(plan, commands, cache).get(id);
        assertEquals(command.module(), decorated.module());
        assertEquals(command.outputs(), decorated.outputs());
        assertEquals(command.orderOnly(), decorated.orderOnly());
        var original = new Fingerprint();
        var wrapped = new Fingerprint();
        command.fingerprintInputs(original);
        decorated.fingerprintInputs(wrapped);
        assertEquals(original.finish(), wrapped.finish());

        var messages = new ArrayList<String>();
        decorated.execute(messages::add);
        IncrementalCommand.decorate(plan, commands, cache).get(id).execute(messages::add);
        assertEquals(List.of("copied"), messages);
    }

    @Test
    void cacheHitsPublishFingerprintsToDependentsWithoutStartEvents() throws Exception {
        var other = new TaskId("other", "copy");
        var dir = Files.createDirectory(root.resolve("other"));
        Files.writeString(root.resolve("source.txt"), "first");
        Files.writeString(dir.resolve("source.txt"), "second");
        var plan = Map.of(id, List.<TaskId>of(), other, List.of(id));
        var commands = Map.of(id, copy(), other, new CopyCommand(new ModuleLayout("other", dir)));
        var cache = new FileBuildCache(root);
        var executor = new TaskExecutor();
        var events = new CopyOnWriteArrayList<BuildEvent>();
        var first = executor.execute(plan, 2, events::add,
                new ProjectTasks(IncrementalCommand.decorate(plan, commands, cache)));
        assertEquals(Map.of(id, TaskOutcome.SUCCEEDED, other, TaskOutcome.SUCCEEDED), first);

        events.clear();
        var second = executor.execute(plan, 2, events::add,
                new ProjectTasks(IncrementalCommand.decorate(plan, commands, cache)));
        assertEquals(Map.of(id, TaskOutcome.SKIPPED, other, TaskOutcome.SKIPPED), second);
        assertEquals(2, events.size());
        assertTrue(events.stream().allMatch(BuildEvent.Finished.class::isInstance));

        Files.writeString(root.resolve("source.txt"), "changed");
        var third = executor.execute(plan, 2, events::add,
                new ProjectTasks(IncrementalCommand.decorate(plan, commands, cache)));
        assertEquals(first, third);
    }

    @Test
    void failedPrerequisiteCannotSupplyAReusableFingerprint() throws Exception {
        var consumer = new TaskId("app", "consume");
        var plan = Map.of(id, List.<TaskId>of(), consumer, List.of(id));
        var commands = IncrementalCommand.decorate(plan, Map.of(id, copy(), consumer, copy()),
                new FileBuildCache(root));
        assertThrows(IOException.class, () -> commands.get(id).execute(message -> {}));
        var failure = assertThrows(IllegalStateException.class, () -> commands.get(consumer).upToDate());
        assertTrue(failure.getMessage().contains("Unfinished prerequisite"));
    }

    @Test
    void newCommandGetsCachingLoggingAndOutputValidation() throws Exception {
        var source = Files.writeString(root.resolve("source.txt"), "one");
        var tasks = tasks();
        assertFalse(tasks.upToDate(id));
        var messages = new ArrayList<String>();
        assertEquals(TaskOutcome.SUCCEEDED, tasks.run(id, messages::add));
        assertEquals(List.of("copied"), messages);
        assertTrue(tasks().upToDate(id));

        Files.writeString(root.resolve("copy.txt"), "damaged");
        assertFalse(tasks().upToDate(id));
        Files.writeString(root.resolve("copy.txt"), "one");
        Files.writeString(source, "two");
        assertFalse(tasks().upToDate(id));
    }

    @Test
    void failedCommandInvalidatesTheOldCacheEntry() throws Exception {
        var source = Files.writeString(root.resolve("source.txt"), "one");
        var initial = tasks();
        assertFalse(initial.upToDate(id));
        initial.run(id, message -> {});
        assertTrue(tasks().upToDate(id));

        Files.delete(source);
        var retry = tasks();
        assertFalse(retry.upToDate(id));
        assertThrows(IOException.class, () -> retry.run(id, message -> {}));
        Files.writeString(source, "one");
        assertFalse(tasks().upToDate(id));
    }
}

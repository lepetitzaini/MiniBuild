package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.example.minibuild.core.TaskId;

/** Adds incremental execution to one bound command for the lifetime of a build. */
final class IncrementalCommand implements BuildCommand {
    private final TaskId id;
    private final BuildCommand delegate;
    private final List<TaskId> prerequisites;
    private final BuildCache cache;
    private final Map<TaskId, String> completed;

    // One worker checks and executes this task. Only completed fingerprints cross workers.
    private String pendingInputs;

    private IncrementalCommand(TaskId id, BuildCommand delegate, List<TaskId> prerequisites,
                               BuildCache cache, Map<TaskId, String> completed) {
        this.id = id;
        this.delegate = delegate;
        this.prerequisites = prerequisites;
        this.cache = cache;
        this.completed = completed;
    }

    static Map<TaskId, BuildCommand> decorate(Map<TaskId, List<TaskId>> plan,
                                               Map<TaskId, BuildCommand> commands, BuildCache cache) {
        var completed = new ConcurrentHashMap<TaskId, String>();
        var decorated = new HashMap<TaskId, BuildCommand>();
        plan.forEach((id, dependencies) -> {
            var inputs = dependencies.stream().filter(dep -> !commands.get(dep).orderOnly()).toList();
            decorated.put(id, new IncrementalCommand(id, commands.get(id), inputs, cache, completed));
        });
        return Map.copyOf(decorated);
    }

    @Override
    public ModuleLayout module() {
        return delegate.module();
    }

    @Override
    public List<Path> outputs() {
        return delegate.outputs();
    }

    @Override
    public boolean orderOnly() {
        return delegate.orderOnly();
    }

    @Override
    public void fingerprintInputs(Fingerprint hash) throws IOException {
        delegate.fingerprintInputs(hash);
    }

    private String inputFingerprint() throws IOException {
        var hash = new Fingerprint().add("v1").add(Runtime.version().toString())
                .add(module().directory().toString());
        for (var dep : prerequisites) {
            var fingerprint = completed.get(dep);
            if (fingerprint == null) {
                throw new IllegalStateException("Unfinished prerequisite " + dep + " for " + id);
            }
            hash.add(dep.module()).add(dep.name()).add(fingerprint);
        }
        fingerprintInputs(hash);
        return hash.finish();
    }

    private String fingerprint(String inputs, List<Path> paths) throws IOException {
        var hash = new Fingerprint().add(inputs);
        for (var path : paths) {
            hash.addFiles(path);
        }
        return hash.finish();
    }

    @Override
    public boolean upToDate() throws IOException {
        pendingInputs = null;
        var inputs = inputFingerprint();
        var paths = outputs();
        if (!paths.isEmpty() && paths.stream().allMatch(Files::exists)) {
            var fingerprint = fingerprint(inputs, paths);
            if (cache.matches(id, fingerprint) || delegate.upToDate()) {
                completed.put(id, fingerprint);
                return true;
            }
        }
        pendingInputs = inputs;
        return false;
    }

    @Override
    public void execute(Consumer<String> log) throws Exception {
        // Direct callers may omit the scheduler's preflight. Reuse its snapshot when present.
        if (pendingInputs == null && upToDate()) {
            return;
        }
        var inputs = pendingInputs;
        pendingInputs = null;
        cache.invalidate(id);
        delegate.execute(log);

        var paths = outputs();
        if (paths.isEmpty()) {
            // Outputless commands always invalidate their consumers, except for order-only edges.
            completed.put(id, UUID.randomUUID().toString());
            return;
        }
        for (var path : paths) {
            if (!Files.exists(path)) {
                throw new IOException("Missing output " + path);
            }
        }
        var fingerprint = fingerprint(inputs, paths);
        cache.record(id, fingerprint);
        completed.put(id, fingerprint);
    }
}

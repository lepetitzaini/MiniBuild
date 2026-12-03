package org.example.minibuild.engine;

import java.io.IOException;
import java.nio.file.*;
import org.example.minibuild.core.TaskId;

public final class FileBuildCache implements BuildCache {
    private final Path directory;

    public FileBuildCache(Path root) {
        directory = root.resolve(".minibuild/cache");
    }

    private Path entry(TaskId id) {
        return directory.resolve(new Fingerprint().add(id.module()).add(id.name()).finish());
    }

    @Override
    public boolean matches(TaskId id, String fingerprint) throws IOException {
        var path = entry(id);
        return Files.isRegularFile(path) && Files.readString(path).equals(fingerprint);
    }

    @Override
    public void invalidate(TaskId id) throws IOException {
        Files.deleteIfExists(entry(id));
    }

    @Override
    public void record(TaskId id, String fingerprint) throws IOException {
        Files.createDirectories(directory);
        var temp = Files.createTempFile(directory, "task-", ".tmp");
        try {
            Files.writeString(temp, fingerprint);
            try {
                Files.move(temp, entry(id), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, entry(id), StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}

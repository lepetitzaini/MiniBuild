package org.example.minibuild.engine;

import java.io.IOException;
import org.example.minibuild.core.TaskId;

public interface BuildCache {
    boolean matches(TaskId id, String fingerprint) throws IOException;
    void invalidate(TaskId id) throws IOException;
    void record(TaskId id, String fingerprint) throws IOException;
}

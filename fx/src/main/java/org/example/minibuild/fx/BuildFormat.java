package org.example.minibuild.fx;

import java.time.Duration;
import java.util.Locale;
import org.example.minibuild.core.TaskId;

final class BuildFormat {
    private BuildFormat() {}

    static String task(TaskId id) {
        return id.module() + ":" + id.name();
    }

    static String time(Duration duration) {
        if (duration == null) return "—";
        if (duration.isZero()) return "0 ms";
        if (duration.toMillis() == 0) return duration.toNanos() / 1000 + " µs";
        if (duration.toMillis() < 1000) return duration.toMillis() + " ms";
        return String.format(Locale.ROOT, "%.3f s", duration.toMillis() / 1000.0);
    }
}

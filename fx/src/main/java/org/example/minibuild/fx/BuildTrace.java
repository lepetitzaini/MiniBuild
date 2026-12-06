package org.example.minibuild.fx;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.example.minibuild.core.*;

/** Thread-safe event sink for one build. Only immutable snapshots cross into JavaFX. */
final class BuildTrace implements BuildListener {
    static final int LOG_LIMIT = 5_000;

    /** A missing start means the engine reported only a terminal outcome. */
    record Execution(TaskId id, String worker, Duration start, Duration end, TaskOutcome outcome, String detail) {
        String status() {
            return outcome == null ? "RUNNING" : outcome.name();
        }

        Duration duration(Duration elapsed) {
            if (start == null) return null;
            return (end == null ? elapsed : end).minus(start);
        }
    }

    record Line(Duration time, TaskId task, String worker, String event, String message) {}
    record Sample(Duration elapsed, List<Execution> tasks, List<Line> lines, long lineCount) {
        /** Sweep by start time. The furthest prior end gives the largest intersection at each step. */
        Optional<Duration> overlapCenter() {
            var completed = tasks.stream().filter(t -> t.start() != null && t.end() != null)
                    .sorted(Comparator.comparing(Execution::start)).toList();
            Duration longest = Duration.ZERO;
            Duration center = null;
            Execution latest = null;
            for (var task : completed) {
                if (latest != null && !latest.worker().equals(task.worker())) {
                    var end = latest.end().compareTo(task.end()) < 0 ? latest.end() : task.end();
                    var overlap = end.minus(task.start());
                    if (overlap.compareTo(longest) > 0) {
                        longest = overlap;
                        center = task.start().plus(overlap.dividedBy(2));
                    }
                }
                if (latest == null || latest.end().compareTo(task.end()) < 0) latest = task;
            }
            return Optional.ofNullable(center);
        }
    }

    private final Instant origin;
    private final Map<TaskId, Execution> tasks = new LinkedHashMap<>();
    private final ArrayDeque<Line> pending = new ArrayDeque<>();
    private long lineCount;
    private Duration elapsed = Duration.ZERO;
    private boolean finished;

    BuildTrace(Instant origin) {
        this.origin = origin;
    }

    @Override public synchronized void onEvent(BuildEvent event) {
        if (finished) return;
        var id = event.task();
        var previous = tasks.get(id);
        var worker = previous == null ? null : previous.worker();
        var time = offset(event.time());
        switch (event) {
            case BuildEvent.Started start -> {
                tasks.put(id, new Execution(id, start.worker(), time, null, null, ""));
                append(new Line(time, id, start.worker(), "STARTED", "Task started"));
            }
            case BuildEvent.LogLine line -> append(new Line(time, id, worker, "OUTPUT", line.text()));
            case BuildEvent.Finished end -> {
                var start = previous == null ? null : previous.start();
                if (start != null && time.compareTo(start) < 0) time = start;
                var task = new Execution(id, worker, start, time, end.outcome(), end.detail());
                tasks.put(id, task);
                String message = end.detail().equals(task.status()) ? "" : end.detail();
                if (end.outcome() == TaskOutcome.SKIPPED && message.isBlank()) message = "Up to date";
                if (start != null && message.isBlank()) message = "Duration " + BuildFormat.time(task.duration(time));
                append(new Line(time, id, worker, task.status(), message));
            }
        }
    }

    private void append(Line line) {
        if (pending.size() == LOG_LIMIT) pending.removeFirst();
        pending.addLast(line);
        lineCount++;
    }

    private Duration offset(Instant time) {
        var offset = Duration.between(origin, time);
        if (offset.compareTo(elapsed) > 0) elapsed = offset;
        return offset.isNegative() ? Duration.ZERO : offset;
    }

    synchronized void finish(Instant time) {
        if (finished) return;
        offset(time);
        finished = true;
    }

    /** Drain only new log lines. The task list survives log rotation. */
    synchronized Sample drain(Instant now) {
        if (!finished) offset(now);
        var sample = new Sample(elapsed, List.copyOf(tasks.values()), List.copyOf(pending), lineCount);
        pending.clear();
        return sample;
    }
}

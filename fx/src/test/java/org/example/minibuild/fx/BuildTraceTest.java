package org.example.minibuild.fx;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;

class BuildTraceTest {
    private final Instant zero = Instant.EPOCH;
    private final TaskId parser = new TaskId("parser", "compile");
    private final TaskId report = new TaskId("report", "compile");
    private final BuildTrace trace = new BuildTrace(zero);

    @Test void interleavedWorkersShareOneClockAndFinalDurationsFreeze() {
        trace.onEvent(new BuildEvent.Started(parser, zero.plusMillis(30), "A"));
        trace.onEvent(new BuildEvent.Started(report, zero.plusMillis(10), "B"));
        trace.onEvent(new BuildEvent.LogLine(parser, zero.plusMillis(40), "compiling"));
        var live = trace.drain(zero.plusMillis(50));
        assertEquals(Duration.ofMillis(20), live.tasks().getFirst().duration(live.elapsed()));
        assertEquals("RUNNING", live.tasks().getFirst().status());
        assertEquals("A", live.lines().getLast().worker());
        assertEquals("compiling", live.lines().getLast().message());

        trace.onEvent(new BuildEvent.Finished(report, zero.plusMillis(60), TaskOutcome.FAILED, "missing file"));
        trace.onEvent(new BuildEvent.Finished(parser, zero.plusMillis(70), TaskOutcome.SUCCEEDED, "SUCCEEDED"));
        trace.finish(zero.plusMillis(80));
        var done = trace.drain(zero.plusSeconds(1));
        assertEquals(Duration.ofMillis(80), done.elapsed());
        assertEquals(Duration.ofMillis(45), done.overlapCenter().orElseThrow());
        assertEquals(2, done.lines().size());
        assertEquals("missing file", done.lines().getFirst().message());
        assertEquals(List.of("A", "B"), done.tasks().stream().map(BuildTrace.Execution::worker).toList());
        assertEquals(Duration.ofMillis(30), done.tasks().getFirst().start());
        assertEquals(Duration.ofMillis(40), done.tasks().getFirst().duration(done.elapsed()));
        assertEquals(Duration.ofMillis(50), done.tasks().getLast().duration(done.elapsed()));
        assertTrue(trace.drain(zero.plusSeconds(2)).lines().isEmpty());
    }

    @Test void finishOnlyEventsHaveNoThreadOrRuntime() {
        for (var outcome : List.of(TaskOutcome.SKIPPED, TaskOutcome.BLOCKED, TaskOutcome.FAILED)) {
            trace.onEvent(new BuildEvent.Finished(new TaskId("demo", outcome.name()), zero, outcome, "detail"));
        }
        var sample = trace.drain(zero);
        assertEquals(3, sample.tasks().size());
        assertTrue(sample.overlapCenter().isEmpty());
        for (var task : sample.tasks()) {
            assertNull(task.worker());
            assertNull(task.duration(sample.elapsed()));
            assertNull(task.start());
            assertEquals(task.id().name(), task.status());
        }
    }

    @Test void choosesTheLongestOverlapAndIgnoresTouchingIntervals() {
        trace.onEvent(new BuildEvent.Started(parser, zero, "A"));
        trace.onEvent(new BuildEvent.Finished(parser, zero.plusMillis(10), TaskOutcome.SUCCEEDED, ""));
        trace.onEvent(new BuildEvent.Started(report, zero.plusMillis(10), "B"));
        trace.onEvent(new BuildEvent.Finished(report, zero.plusMillis(90), TaskOutcome.SUCCEEDED, ""));
        assertTrue(trace.drain(zero.plusMillis(90)).overlapCenter().isEmpty());
        var third = new TaskId("app", "compile");
        trace.onEvent(new BuildEvent.Started(third, zero.plusMillis(5), "C"));
        trace.onEvent(new BuildEvent.Finished(third, zero.plusMillis(50), TaskOutcome.SUCCEEDED, ""));
        assertEquals(Duration.ofMillis(30), trace.drain(zero.plusMillis(90)).overlapCenter().orElseThrow());
    }

    @Test void aClockAdjustmentCannotMakeTheChartRunBackwards() {
        trace.onEvent(new BuildEvent.Started(parser, zero.plusMillis(12), "worker"));
        trace.onEvent(new BuildEvent.Finished(parser, zero, TaskOutcome.SUCCEEDED, "SUCCEEDED"));
        trace.finish(zero);
        var sample = trace.drain(zero);
        assertEquals(Duration.ofMillis(12), sample.elapsed());
        assertEquals(Duration.ZERO, sample.tasks().getFirst().duration(sample.elapsed()));
    }

    @Test void noisyWorkersCannotEvictTaskOutcomesOrGrowTheLogWithoutBound() {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (var task : List.of(parser, report)) {
                pool.execute(() -> {
                    trace.onEvent(new BuildEvent.Started(task, zero, task.module()));
                    for (int i = 0; i < BuildTrace.LOG_LIMIT; i++) {
                        trace.onEvent(new BuildEvent.LogLine(task, zero, Integer.toString(i)));
                    }
                    trace.onEvent(new BuildEvent.Finished(task, zero, TaskOutcome.SUCCEEDED, "SUCCEEDED"));
                });
            }
        }
        var result = trace.drain(zero);
        assertEquals(2, result.tasks().size());
        assertTrue(result.tasks().stream().allMatch(task -> task.outcome() == TaskOutcome.SUCCEEDED));
        assertEquals(BuildTrace.LOG_LIMIT, result.lines().size());
        assertEquals(2L * BuildTrace.LOG_LIMIT + 4, result.lineCount());
    }
}

package org.example.minibuild.fx;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import org.example.minibuild.core.TaskId;
import org.example.minibuild.core.TaskOutcome;

import static org.example.minibuild.fx.BuildFormat.*;

/** The entire chart uses the same time axis, including idle gaps between tasks. */
final class WorkerTimeline extends Region {
    private static final int LEFT = 166, RIGHT = 44, HEADER = 32, ROW = 46, TICKS = 5;
    private record Lane(int index, Label name) {}
    private final Map<String, Lane> lanes = new LinkedHashMap<>();
    private final Map<TaskId, Button> bars = new LinkedHashMap<>();
    private final Label[] ticks = new Label[TICKS + 1];
    private final Region[] rules = new Region[TICKS + 1];
    private final Consumer<TaskId> select;
    private BuildTrace.Sample sample;
    private double leftFraction;
    private int zoom = 1;

    void viewport(int zoom, double leftFraction) {
        this.zoom = zoom;
        this.leftFraction = leftFraction;
        requestLayout();
    }

    WorkerTimeline(Consumer<TaskId> select) {
        this.select = select;
        getStyleClass().add("worker-timeline");
        for (int i = 0; i <= TICKS; i++) {
            ticks[i] = new Label();
            ticks[i].setAlignment(Pos.CENTER);
            ticks[i].getStyleClass().add("tick");
            rules[i] = new Region();
            rules[i].getStyleClass().add("grid-rule");
            getChildren().addAll(ticks[i], rules[i]);
        }
    }

    void update(BuildTrace.Sample sample) {
        this.sample = sample;
        for (var run : sample.tasks()) {
            if (run.start() == null) continue;
            lanes.computeIfAbsent(run.worker(), name -> {
                var label = new Label(name);
                label.getStyleClass().add("lane");
                label.setTooltip(new Tooltip(name));
                getChildren().add(label);
                return new Lane(lanes.size(), label);
            });
            var bar = bars.computeIfAbsent(run.id(), this::createBar);
            var duration = time(run.duration(sample.elapsed()));
            String description = task(run.id()) + "  ·  " + run.status() + "\n" + run.worker()
                    + "   /   Start " + time(run.start()) + "   /   Duration " + duration;
            bar.getTooltip().setText(description);
            bar.setAccessibleText(description);
            String color = run.outcome() == null ? "running" :
                    run.outcome() == TaskOutcome.FAILED ? "failed" : "succeeded";
            if (!bar.getStyleClass().contains(color)) {
                bar.getStyleClass().setAll("button", "task-bar", color);
            }
        }
        setPrefHeight(HEADER + ROW * lanes.size() + 8);
        requestLayout();
    }

    private Button createBar(TaskId id) {
        var bar = new Button();
        bar.setMinSize(0, 0);
        bar.setTooltip(new Tooltip());
        bar.getTooltip().setShowDelay(javafx.util.Duration.millis(120));
        bar.setOnAction(event -> select.accept(id));
        getChildren().add(bar);
        return bar;
    }

    @Override protected void layoutChildren() {
        if (sample == null) return;
        double width = Math.max(1, getWidth() - LEFT - RIGHT);
        double total = sample.elapsed().toNanos();
        double first = total * leftFraction;
        double window = Math.max(1, total / zoom);
        for (int i = 0; i <= TICKS; i++) {
            double x = LEFT + width * i / TICKS;
            ticks[i].setText(time(Duration.ofNanos(Math.round(first + window * i / TICKS))));
            ticks[i].resizeRelocate(x - 42, 0, 84, HEADER);
            rules[i].resizeRelocate(x, HEADER, 1, ROW * lanes.size());
        }
        for (var lane : lanes.values()) {
            lane.name().resizeRelocate(20, HEADER + ROW * lane.index(), LEFT - 28, ROW);
        }
        for (var run : sample.tasks()) {
            if (run.start() == null) continue;
            var bar = bars.get(run.id());
            Duration duration = run.duration(sample.elapsed());
            double from = (run.start().toNanos() - first) / window;
            double to = from + duration.toNanos() / window;
            bar.setVisible(to >= 0 && from <= 1);
            if (!bar.isVisible()) continue;
            double x = Math.max(0, Math.min(width - 2, width * from));
            double y = HEADER + ROW * lanes.get(run.worker()).index();
            double pixels = Math.max(2, width * Math.min(1, to) - x);
            String text = pixels < 40 ? "" : pixels < 115 ? run.id().module() : task(run.id());
            if (pixels > 195) text += "   ·   " + time(duration);
            bar.setText(text);
            bar.resizeRelocate(LEFT + x, y + 7, pixels, ROW - 14);
        }
    }
}

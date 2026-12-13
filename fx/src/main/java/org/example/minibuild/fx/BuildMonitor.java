package org.example.minibuild.fx;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Locale;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.Duration;
import org.example.minibuild.core.TaskOutcome;

/** One build per monitor. Refresh on the FX thread in batches, even during verbose test runs. */
final class BuildMonitor extends SplitPane {
    private final BuildDetails details = new BuildDetails();
    private final WorkerTimeline chart = new WorkerTimeline(details::select);
    private final Label clock = new Label();
    private final Label empty = new Label("Resolving dependencies…");
    private final Label running = badge("running");
    private final EnumMap<TaskOutcome, Label> counts = new EnumMap<>(TaskOutcome.class);
    private final Timeline timer = new Timeline();
    private final BuildTrace trace;
    private final ScrollBar pan = new ScrollBar();
    private final Button minus = new Button("−");
    private final Button plus = new Button("+");
    private final Label scale = new Label();
    private final Button focus = new Button();
    private int zoom = 1;

    BuildMonitor(BuildTrace trace) {
        this.trace = trace;
        setOrientation(Orientation.VERTICAL);
        var title = new Label("Build timeline");
        title.getStyleClass().add("heading");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var header = new HBox(10, title, clock, spacer, running);
        for (var outcome : TaskOutcome.values()) {
            var label = badge(outcome.name().toLowerCase(Locale.ROOT));
            counts.put(outcome, label);
            header.getChildren().add(label);
        }
        minus.setAccessibleText("Zoom out");
        plus.setAccessibleText("Zoom in");
        plus.setId("zoom-in");
        minus.setId("zoom-out");
        plus.setOnAction(e -> zoomTo(zoom * 2));
        minus.setOnAction(e -> zoomTo(zoom / 2));
        pan.setAccessibleText("Visible time range");
        pan.managedProperty().bind(pan.visibleProperty());
        pan.valueProperty().addListener(obs -> chart.viewport(zoom, pan.getValue()));
        zoomTo(1);
        plus.setDisable(true);
        focus.setId("overlap");
        focus.setVisible(false);
        focus.managedProperty().bind(focus.visibleProperty());
        header.getChildren().addAll(focus, minus, scale, plus);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("timeline-header");
        var scroll = new ScrollPane(chart);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        empty.setId("timeline-message");
        empty.setWrapText(true);
        empty.getStyleClass().add("hint");
        var content = new StackPane(scroll, empty);
        VBox.setVgrow(content, Priority.ALWAYS);
        var top = new VBox(header, content, pan);
        top.setMinHeight(110);
        details.setMinHeight(125);
        getItems().addAll(top, details);
        setDividerPositions(0.40);
        timer.getKeyFrames().add(new KeyFrame(Duration.millis(100), event -> refresh(false)));
        timer.setCycleCount(Animation.INDEFINITE);
        timer.play();
    }

    // Pan is measured as a fraction of the full build. Keep the center fixed when zooming.
    private void zoomTo(int factor) {
        double center = pan.getValue() + 0.5 / zoom;
        zoom = factor;
        double window = 1.0 / zoom;
        pan.setMax(1 - window);
        pan.setVisibleAmount(window);
        pan.setBlockIncrement(window * 0.8);
        pan.setUnitIncrement(window * 0.1);
        pan.setValue(Math.clamp(center - window / 2, 0, pan.getMax()));
        pan.setVisible(zoom > 1);
        focus.setText(zoom == 1 ? "Show overlap" : "Reset zoom");
        scale.setText(zoom + "×");
        minus.setDisable(zoom == 1);
        plus.setDisable(zoom == 32);
        chart.viewport(zoom, pan.getValue());
    }

    private static Label badge(String style) {
        var label = new Label();
        label.getStyleClass().addAll("outcome", style);
        label.managedProperty().bind(label.visibleProperty());
        label.setVisible(false);
        return label;
    }

    void finish(String error) {
        timer.stop();
        trace.finish(Instant.now());
        refresh(true);
        if (error != null) {
            var message = new Label(error);
            message.getStyleClass().add("build-error");
            message.setWrapText(true);
            details.setBottom(message);
        }
    }

    private void refresh(boolean done) {
        var sample = trace.drain(Instant.now());
        clock.setText(BuildFormat.time(sample.elapsed()));
        var totals = new EnumMap<TaskOutcome, Integer>(TaskOutcome.class);
        int active = 0;
        boolean timed = false;
        for (var task : sample.tasks()) {
            if (task.outcome() == null) active++;
            else totals.merge(task.outcome(), 1, Integer::sum);
            if (task.start() != null) timed = true;
        }
        running.setVisible(active > 0);
        running.setText(active + " running");
        counts.forEach((outcome, label) -> {
            int count = totals.getOrDefault(outcome, 0);
            label.setVisible(count > 0);
            label.setText(count + " " + outcome.name().toLowerCase(Locale.ROOT));
        });
        empty.setVisible(!timed);
        plus.setDisable(!timed || zoom == 32);
        if (done && !timed) {
            empty.setText(!sample.tasks().isEmpty() && totals.getOrDefault(TaskOutcome.SKIPPED, 0) == sample.tasks().size()
                    ? "All tasks are up to date. No worker time to display."
                    : "No tasks started.");
        }
        if (timed) chart.update(sample);
        if (done) {
            sample.overlapCenter().ifPresent(center -> {
                double fraction = (double) center.toNanos() / sample.elapsed().toNanos();
                focus.setVisible(true);
                focus.setOnAction(event -> {
                    if (zoom == 1) {
                        zoomTo(8);
                        pan.setValue(Math.clamp(fraction - 0.5 / zoom, 0, pan.getMax()));
                    } else zoomTo(1);
                });
            });
            details.finish();
        }
        details.update(sample);
    }
}

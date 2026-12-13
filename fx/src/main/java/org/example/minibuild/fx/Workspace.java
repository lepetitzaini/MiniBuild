package org.example.minibuild.fx;

import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import javafx.concurrent.Task;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.util.StringConverter;
import org.example.minibuild.core.*;

/** Coordinates one inspection or build at a time. Only this class calls the build service. */
final class Workspace extends BorderPane {
    static final String SAMPLE = "samples/four-module/minibuild.json";
    private final BuildService service;
    private final TextField descriptor = new TextField();
    private final TextField repository = new TextField();
    private final ComboBox<ConflictStrategy> strategy = new ComboBox<>();
    private final DependencyExplorer explorer = new DependencyExplorer();
    private final Spinner<Integer> workers = new Spinner<>(1, Math.max(2, Runtime.getRuntime().availableProcessors()), 2);
    private final Tab dependencies = new Tab("Dependencies", explorer);
    private final Tab execution = new Tab("Build timeline", new Label("Click Build to see tasks and live output."));
    private final TabPane tabs = new TabPane(dependencies, execution);
    private final Label status = new Label("Ready");
    private final HBox controls = new HBox(12);
    private boolean inspected;

    Workspace(BuildService service) {
        this.service = service;
        var mark = new SVGPath();
        mark.setContent("M1 7 L14 1 L27 7 L14 13 Z M1 13 L14 19 L27 13 M1 19 L14 25 L27 19");
        mark.getStyleClass().add("mark");
        var name = new Label("MiniBuild", mark);
        name.getStyleClass().add("brand");
        name.setGraphicTextGap(12);
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        var header = new HBox(12, name, space, status);
        header.getStyleClass().add("header");
        header.setAlignment(Pos.CENTER_LEFT);
        configureControls();
        setTop(new VBox(header, controls));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        setCenter(tabs);
    }

    void openSample() {
        descriptor.setText(SAMPLE);
        repository.setText("samples/local");
        run(false);
    }

    private void configureControls() {
        descriptor.setId("descriptor");
        repository.setId("repository");
        strategy.setId("strategy");
        status.setId("status");
        strategy.getItems().setAll(ConflictStrategy.values());
        strategy.setValue(ConflictStrategy.NEAREST_WINS);
        strategy.setConverter(new StringConverter<>() {
            @Override public String toString(ConflictStrategy value) {
                if (value == null) return "";
                String name = value.name().replace('_', ' ');
                return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
            }
            @Override public ConflictStrategy fromString(String text) {
                throw new UnsupportedOperationException("Strategy is selected from the list");
            }
        });
        var inspect = new Button("Inspect");
        var build = new Button("Build");
        inspect.setId("inspect");
        build.setId("build");
        inspect.setOnAction(event -> run(false));
        build.setOnAction(event -> run(true));
        build.getStyleClass().add("primary");
        workers.setId("workers");
        workers.setPrefWidth(75);
        workers.setMinWidth(70);
        var workerLabel = new Label("Workers");
        workerLabel.setLabelFor(workers);
        var policy = new Label("Conflict strategy");
        policy.setLabelFor(strategy);
        controls.setAlignment(Pos.BOTTOM_LEFT);
        controls.getStyleClass().add("controls");
        controls.getChildren().addAll(pathField("Project descriptor", descriptor, false),
                pathField("Local repository", repository, true), new VBox(6, policy, strategy),
                new VBox(6, workerLabel, workers), inspect, build);
        descriptor.textProperty().addListener(obs -> invalidate());
        repository.textProperty().addListener(obs -> invalidate());
        strategy.setOnAction(event -> {
            if (inspected) run(false);
        });
    }

    private VBox pathField(String title, TextField field, boolean directory) {
        var label = new Label(title);
        label.setLabelFor(field);
        field.setPromptText(directory ? "Choose a folder" : "Choose a JSON file");
        field.setOnAction(event -> run(false));
        var browse = new Button("…");
        browse.getStyleClass().add("browse");
        browse.setAccessibleText("Browse for " + title);
        browse.setOnAction(event -> {
            var window = getScene().getWindow();
            File selected = directory ? new DirectoryChooser().showDialog(window)
                    : new FileChooser().showOpenDialog(window);
            if (selected != null) field.setText(selected.getAbsolutePath());
        });
        HBox.setHgrow(field, Priority.ALWAYS);
        var box = new VBox(6, label, new HBox(4, field, browse));
        HBox.setHgrow(box, Priority.ALWAYS);
        return box;
    }

    private void invalidate() {
        inspected = false;
        explorer.clear("Click Inspect to load this project.");
        status.setText("Ready");
    }

    private record Result(Inspection inspection, String message) {}

    private void run(boolean build) {
        if (controls.isDisabled()) return;
        String file = descriptor.getText();
        String repo = repository.getText();
        var policy = strategy.getValue();
        int parallelism = workers.getValue();
        var trace = build ? new BuildTrace(Instant.now()) : null;
        var monitor = build ? new BuildMonitor(trace) : null;
        if (build) execution.setContent(monitor);
        tabs.getSelectionModel().select(build ? execution : dependencies);
        inspected = false;
        controls.setDisable(true);
        explorer.clear("Resolving dependencies…");
        status.setText(build ? "Building…" : "Inspecting…");
        var task = new Task<Result>() {
            @Override protected Result call() throws MiniBuildException {
                if (file.isBlank() || repo.isBlank()) {
                    throw new IllegalArgumentException("Choose a project descriptor and a local repository.");
                }
                var input = new ProjectInput(Path.of(file), Path.of(repo), policy);
                if (!build) {
                    return new Result(Inspection.from(service.inspect(input)), "Inspection complete");
                }
                var request = new BuildRequest(input, List.of(), parallelism);
                BuildResult result;
                try {
                    result = service.build(request, trace);
                } finally {
                    trace.finish(Instant.now());
                }
                return new Result(Inspection.from(result.resolution()),
                        result.successful() ? "Build succeeded" : "Build failed");
            }
        };
        task.setOnSucceeded(event -> {
            controls.setDisable(false);
            if (build) monitor.finish(null);
            var result = task.getValue();
            explorer.show(result.inspection());
            status.setText(result.message());
            inspected = true;
        });
        task.setOnFailed(event -> {
            controls.setDisable(false);
            var error = task.getException();
            var message = error.getMessage() == null ? error.toString() : error.getMessage();
            status.setText(build ? "Build failed" : "Inspection failed");
            explorer.clear(message);
            if (build) monitor.finish(message);
        });
        Thread.startVirtualThread(task);
    }
}

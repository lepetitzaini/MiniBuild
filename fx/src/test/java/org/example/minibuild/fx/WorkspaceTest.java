package org.example.minibuild.fx;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.example.minibuild.core.BuildEvent;
import org.example.minibuild.core.TaskId;
import org.example.minibuild.core.TaskOutcome;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.example.minibuild.core.ConflictStrategy;
import org.example.minibuild.bootstrap.BuildServices;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/** Exercise real controls with a display. Azure's Test stage supplies Xvfb. */
@EnabledIfSystemProperty(named = "minibuild.uiTests", matches = "true")
class WorkspaceTest {
    private Stage stage;
    private Workspace workspace;
    private Button inspect;

    @BeforeAll static void startToolkit() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    @AfterAll static void stopToolkit() {
        Platform.exit();
    }

    private static void onFx(Runnable operation) throws Exception {
        var task = new FutureTask<Void>(operation, null);
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @BeforeEach void open() throws Exception {
        onFx(() -> {
            workspace = new Workspace(BuildServices.create());
            var scene = new Scene(workspace, 1000, 700);
            scene.getStylesheets().add(Theme.STYLESHEET);
            stage = new Stage();
            stage.setScene(scene);
            stage.show();
            inspect = (Button) workspace.lookup("#inspect");
        });
    }

    @AfterEach void close() throws Exception {
        onFx(stage::close);
    }

    private void runAndWait(Runnable action) throws Exception {
        var finished = new CountDownLatch(1);
        onFx(() -> {
            inspect.disabledProperty().addListener((obs, old, disabled) -> {
                if (!disabled) finished.countDown();
            });
            action.run();
            assertTrue(inspect.isDisabled());
        });
        assertTrue(finished.await(20, TimeUnit.SECONDS), "Operation did not finish");
    }

    private void inputs(Path file, Path repo) {
        ((TextField) workspace.lookup("#descriptor")).setText(file.toString());
        ((TextField) workspace.lookup("#repository")).setText(repo.toString());
    }

    private String text(String selector) {
        return ((Label) workspace.lookup(selector)).getText();
    }

    @Test void changesStrategyAndClearsStaleResultsOnError(@TempDir Path repo) throws Exception {
        for (String v : List.of("1.0", "2.0")) {
            var dir = Files.createDirectories(repo.resolve("demo/text").resolve(v));
            Files.createFile(dir.resolve("text-" + v + ".jar"));
        }
        runAndWait(() -> {
            inputs(Path.of("../samples/four-module/minibuild.json"), repo);
            inspect.fire();
        });
        runAndWait(() -> {
            assertEquals("demo:text:1.0", text(".title"));
            assertEquals(2, workspace.lookupAll(".request").size());
            var tree = (TreeView<?>) workspace.lookup(".tree-view");
            tree.getSelectionModel().selectPrevious();
            assertEquals("Omitted", text(".current .omitted"));
            ((Button) workspace.lookup(".conflicts")).fire();
            assertEquals("Selected", text(".current .selected-version"));
            var strategy = (ComboBox<?>) workspace.lookup("#strategy");
            strategy.getSelectionModel().select(strategy.getItems().indexOf(ConflictStrategy.HIGHEST_VERSION));
        });
        runAndWait(() -> {
            assertEquals("demo:text:2.0", text(".title"));
            inputs(repo.resolve("missing.json"), repo);
            assertNull(((TreeView<?>) workspace.lookup(".tree-view")).getRoot());
            inspect.fire();
        });
        onFx(() -> {
            assertEquals("Inspection failed", text("#status"));
            assertTrue(text(".hint").contains("missing.json"));
            assertNull(workspace.lookup(".title"));
            assertFalse(inspect.isDisabled());
        });
    }

    @Test void buildPopulatesTreeAndPreservesLog(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("project.json"), """
            {"modules":[{"name":"demo","directory":"demo"}]}
            """);
        runAndWait(() -> {
            inputs(file, root);
            ((Button) workspace.lookup("#build")).fire();
        });
        onFx(() -> {
            assertEquals("Build succeeded", text("#status"));
            var tabs = (TabPane) workspace.lookup(".tab-pane");
            assertEquals(1, tabs.getSelectionModel().getSelectedIndex());
            var log = (TableView<?>) workspace.lookup("#events");
            assertEquals(6, log.getItems().size());
            assertEquals(3, workspace.lookupAll(".task-bar").size());
            var bar = (Button) workspace.lookup(".task-bar");
            bar.fire();
            assertEquals(2, log.getItems().size());
            var first = (BuildTrace.Line) log.getItems().getFirst();
            var last = (BuildTrace.Line) log.getItems().getLast();
            assertEquals(first.task(), last.task());
            assertEquals("SUCCEEDED", last.event());
            ((ComboBox<?>) workspace.lookup("#task-filter")).getSelectionModel().selectFirst();
            assertEquals(6, log.getItems().size());
            ((Button) workspace.lookup("#zoom-in")).fire();
            assertFalse(workspace.lookup("#zoom-out").isDisabled());
            ((Button) workspace.lookup("#zoom-out")).fire();
            assertTrue(workspace.lookup("#zoom-out").isDisabled());
            ((ToggleButton) workspace.lookup("#task-list")).fire();
            assertEquals(3, ((TableView<?>) workspace.lookup("#tasks")).getItems().size());
            tabs.getSelectionModel().select(0);
            assertEquals("demo", text(".title"));
            assertFalse(log.getItems().isEmpty());
        });
        runAndWait(() -> ((Button) workspace.lookup("#build")).fire());
        onFx(() -> {
            assertEquals("Build succeeded", text("#status"));
            assertTrue(workspace.lookupAll(".task-bar").isEmpty());
            assertTrue(text("#timeline-message").contains("up to date"));
            var log = (TableView<?>) workspace.lookup("#events");
            assertEquals(3, log.getItems().size());
            assertTrue(log.getItems().stream().allMatch(row -> ((BuildTrace.Line) row).event().equals("SKIPPED")));
        });
    }

    @Test void failedPrerequisiteHasOneFailedBarAndTwoBlockedRows(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("project.json"), """
            {"modules":[{"name":"broken","directory":"broken"}]}
            """);
        Files.writeString(Files.createDirectories(root.resolve("broken/src/main/java")).resolve("Bad.java"),
                "class Bad {");
        runAndWait(() -> {
            inputs(file, root);
            ((Button) workspace.lookup("#build")).fire();
        });
        onFx(() -> {
            assertEquals("Build failed", text("#status"));
            assertEquals(1, workspace.lookupAll(".task-bar.failed").size());
            assertEquals("2 blocked", text(".outcome.blocked"));
            var log = (TableView<?>) workspace.lookup("#events");
            assertTrue(log.getItems().stream().anyMatch(row -> ((BuildTrace.Line) row).message().contains("Bad.java")));
        });
        runAndWait(() -> {
            inputs(root.resolve("absent.json"), root);
            ((Button) workspace.lookup("#build")).fire();
        });
        onFx(() -> assertTrue(text(".build-error").contains("absent.json")));
    }

    @Test void showsInterleavedWorkOnDifferentLanesBeforeCompletion() throws Exception {
        var origin = Instant.now();
        var trace = new BuildTrace(origin);
        var compile = new TaskId("parser", "compile");
        var test = new TaskId("report", "test");
        var painted = new CountDownLatch(1);
        var view = new FutureTask<BuildMonitor>(() -> {
            var monitor = new BuildMonitor(trace);
            stage.getScene().setRoot(monitor);
            monitor.applyCss();
            monitor.layout();
            var events = (TableView<?>) monitor.lookup("#events");
            events.getItems().addListener((javafx.collections.ListChangeListener<Object>) change -> {
                if (events.getItems().size() >= 3) painted.countDown();
            });
            return monitor;
        });
        Platform.runLater(view);
        var monitor = view.get(10, TimeUnit.SECONDS);
        trace.onEvent(new BuildEvent.Started(compile, origin, "A"));
        trace.onEvent(new BuildEvent.Started(test, origin, "B"));
        trace.onEvent(new BuildEvent.LogLine(test, origin, "test output"));
        assertTrue(painted.await(5, TimeUnit.SECONDS));
        onFx(() -> {
            assertEquals(2, monitor.lookupAll(".task-bar.running").size());
            assertEquals(2, monitor.lookupAll(".lane").size());
            var bars = monitor.lookupAll(".task-bar").stream().toList();
            monitor.applyCss();
            monitor.layout();
            assertEquals(bars.getFirst().getLayoutX(), bars.getLast().getLayoutX());
            assertNotEquals(bars.getFirst().getLayoutY(), bars.getLast().getLayoutY());
            trace.onEvent(new BuildEvent.Finished(compile, Instant.now(), TaskOutcome.SUCCEEDED, "SUCCEEDED"));
            trace.onEvent(new BuildEvent.Finished(test, Instant.now(), TaskOutcome.SUCCEEDED, "SUCCEEDED"));
            monitor.finish(null);
            var focus = (Button) monitor.lookup("#overlap");
            assertTrue(focus.isVisible());
            focus.fire();
            assertFalse(monitor.lookup("#zoom-out").isDisabled());
            focus.fire();
            assertTrue(monitor.lookup("#zoom-out").isDisabled());
            assertEquals(2, monitor.lookupAll(".task-bar.succeeded").size());
            assertEquals(5, ((TableView<?>) monitor.lookup("#events")).getItems().size());
        });
    }
}

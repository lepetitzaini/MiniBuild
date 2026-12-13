package org.example.minibuild.fx;

import java.time.Duration;
import java.util.function.Function;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.*;
import org.example.minibuild.core.TaskId;

import static org.example.minibuild.fx.BuildFormat.*;
import static org.example.minibuild.fx.BuildTrace.*;

/** Virtualized tables for all task outcomes and the bounded stream of log entries. */
final class BuildDetails extends BorderPane {
    private final TableView<Execution> tasks = new TableView<>();
    private final TableView<Line> log = new TableView<>();
    private final ObservableList<Line> lines = FXCollections.observableArrayList();
    private final FilteredList<Line> visible = new FilteredList<>(lines);
    private final ComboBox<String> filter = new ComboBox<>();
    private final CheckBox follow = new CheckBox("Follow");
    private final Label count = new Label();
    private final ToggleButton live = new ToggleButton("Live log");
    private final ToggleButton summary = new ToggleButton("Tasks");
    private Duration elapsed = Duration.ZERO;

    BuildDetails() {
        getStyleClass().add("build-details");
        log.setId("events");
        log.setItems(visible);
        log.setPlaceholder(new Label("Waiting for build events…"));
        column(log, "Elapsed", 94, row -> time(row.time()));
        column(log, "Task", 170, row -> task(row.task()));
        column(log, "Worker", 158, Line::worker);
        column(log, "Event", 115, Line::event);
        column(log, "Message", 350, Line::message);
        log.setOnKeyPressed(event -> {
            var row = log.getSelectionModel().getSelectedItem();
            if (row != null && event.isShortcutDown() && event.getCode() == KeyCode.C) {
                var data = new ClipboardContent();
                data.putString(time(row.time()) + "  " + task(row.task()) + "  " + row.event() + "  " + row.message());
                Clipboard.getSystemClipboard().setContent(data);
            }
        });

        tasks.setId("tasks");
        tasks.setPlaceholder(new Label("No tasks reported"));
        column(tasks, "Task", 185, row -> task(row.id()));
        column(tasks, "Status", 120, Execution::status);
        column(tasks, "Worker", 155, Execution::worker);
        column(tasks, "Start", 95, row -> time(row.start()));
        column(tasks, "Duration", 100, row -> time(row.duration(elapsed)));
        column(tasks, "Detail", 215, row -> row.detail().equals(row.status()) ? "" : row.detail());
        tasks.setRowFactory(table -> {
            var row = new TableRow<Execution>();
            row.setOnMouseClicked(e -> {
                if (e.getClickCount() == 2 && !row.isEmpty()) select(row.getItem().id());
            });
            return row;
        });
        for (var table : new TableView<?>[] {tasks, log}) {
            table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
            table.setFixedCellSize(31);
        }

        filter.getItems().add("All tasks");
        filter.getSelectionModel().selectFirst();
        filter.setId("task-filter");
        filter.setPrefWidth(185);
        filter.setOnAction(e -> {
            String selected = filter.getValue();
            visible.setPredicate(filter.getSelectionModel().getSelectedIndex() <= 0
                    ? null : row -> task(row.task()).equals(selected));
            scrollToLatest();
        });
        follow.setSelected(true);
        follow.setOnAction(e -> scrollToLatest());
        var mode = new ToggleGroup();
        live.setToggleGroup(mode);
        summary.setToggleGroup(mode);
        live.setId("live-log");
        summary.setId("task-list");
        live.setOnAction(e -> showLog(true));
        summary.setOnAction(e -> showLog(false));
        count.getStyleClass().add("muted");
        var space = new Region();
        HBox.setHgrow(space, Priority.ALWAYS);
        var toolbar = new HBox(12, new HBox(live, summary), count, space, filter, follow);
        toolbar.getStyleClass().add("log-toolbar");
        toolbar.setAlignment(Pos.CENTER_LEFT);
        setTop(toolbar);
        showLog(true);
    }

    private static <T> void column(TableView<T> table, String name, int width, Function<T, String> value) {
        var column = new TableColumn<T, String>(name);
        column.setPrefWidth(width);
        column.setSortable(false);
        column.setCellValueFactory(data -> {
            String text = value.apply(data.getValue());
            return new ReadOnlyStringWrapper(text == null ? "—" : text);
        });
        column.setCellFactory(c -> new TableCell<>() {
            @Override protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                if (empty || item == null || item.isEmpty()) {
                    setTooltip(null);
                } else {
                    var tip = new Tooltip(item);
                    tip.setWrapText(true);
                    tip.setMaxWidth(650);
                    setTooltip(tip);
                }
            }
        });
        table.getColumns().add(column);
    }

    void update(Sample sample) {
        elapsed = sample.elapsed();
        for (int i = filter.getItems().size() - 1; i < sample.tasks().size(); i++) {
            filter.getItems().add(task(sample.tasks().get(i).id()));
        }
        if (!tasks.getItems().equals(sample.tasks())) tasks.getItems().setAll(sample.tasks());
        else if (summary.isSelected()) tasks.refresh();

        if (!sample.lines().isEmpty()) {
            int excess = lines.size() + sample.lines().size() - LOG_LIMIT;
            if (excess > 0) lines.remove(0, excess);
            lines.addAll(sample.lines());
            if (live.isSelected()) scrollToLatest();
        }
        count.setText(sample.lineCount() > LOG_LIMIT ? "Latest " + LOG_LIMIT + " of " + sample.lineCount()
                : sample.lineCount() + " events");
    }

    void finish() {
        log.setPlaceholder(new Label("No matching events in the retained log."));
    }

    void select(TaskId id) {
        filter.setValue(task(id));
        showLog(true);
    }

    private void showLog(boolean enabled) {
        (enabled ? live : summary).setSelected(true);
        filter.setVisible(enabled);
        follow.setVisible(enabled);
        count.setVisible(enabled);
        setCenter(enabled ? log : tasks);
        if (enabled) scrollToLatest();
    }

    private void scrollToLatest() {
        if (follow.isSelected() && !visible.isEmpty()) log.scrollTo(visible.size() - 1);
    }
}

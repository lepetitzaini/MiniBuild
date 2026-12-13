package org.example.minibuild.fx;

import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import org.example.minibuild.core.VersionCandidate;

import static org.example.minibuild.fx.Inspection.*;

/** A tree and a selection-driven explanation pane. All mutations run on the FX thread. */
final class DependencyExplorer extends SplitPane {
    private final TreeView<Entry> tree = new TreeView<>();
    private final VBox details = new VBox(12);
    private final ScrollPane scroll = new ScrollPane(details);
    private final Button conflicts = new Button();
    private final Label count = new Label();
    private final Label hint = label("", "hint");
    private List<TreeItem<Entry>> targets = List.of();
    private int next;

    DependencyExplorer() {
        tree.setShowRoot(false);
        tree.setCellFactory(view -> new DependencyCell());
        tree.setFixedCellSize(36);
        tree.setAccessibleText("Dependency tree");
        tree.getSelectionModel().selectedItemProperty().addListener((obs, old, item) -> explain(item));
        conflicts.getStyleClass().add("conflicts");
        conflicts.setOnAction(e -> jumpToConflict());
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var header = new HBox(10, label("Dependency tree", "heading"), count, spacer, conflicts);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("tree-header");
        var content = new StackPane(tree, hint);
        VBox.setVgrow(content, Priority.ALWAYS);
        var left = new VBox(header, content);
        left.setMinWidth(310);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMinWidth(280);
        details.getStyleClass().add("details");
        getItems().addAll(left, scroll);
        setDividerPositions(0.51);
        clear("Choose a descriptor and repository, then click Inspect.");
    }

    void clear(String message) {
        targets = List.of();
        count.setText("");
        conflicts.setVisible(false);
        tree.getSelectionModel().clearSelection();
        tree.setRoot(null);
        hint.setText(message);
        hint.setVisible(true);
        explain(null);
    }

    void show(Inspection view) {
        if (view.root().isLeaf()) {
            clear("No modules in this project.");
            return;
        }
        targets = view.conflicts();
        hint.setVisible(false);
        next = 0;
        count.setText(quantity(view.root().getChildren().size(), "module"));
        conflicts.setVisible(!targets.isEmpty());
        conflicts.setText(quantity(targets.size(), "conflict") + "  →");
        conflicts.setTooltip(new Tooltip("Jump to the next conflicting library"));
        tree.getSelectionModel().clearSelection();
        tree.setRoot(view.root());
        view.root().setExpanded(true);
        if (targets.isEmpty()) {
            var first = view.root().getChildren().getFirst();
            first.setExpanded(true);
            tree.getSelectionModel().select(first);
        } else {
            jumpToConflict();
        }
    }

    private void jumpToConflict() {
        var item = targets.get(next);
        next = (next + 1) % targets.size();
        for (var parent = item.getParent(); parent != null; parent = parent.getParent()) {
            parent.setExpanded(true);
        }
        tree.getSelectionModel().select(item);
        tree.scrollTo(Math.max(0, tree.getRow(item) - 5));
    }

    private void explain(TreeItem<Entry> item) {
        details.getChildren().clear();
        scroll.setVvalue(0);
        if (item == null) {
            details.getChildren().addAll(label("Why this version?", "heading"),
                    label("Select a library to compare its requests and see the resolver’s decision.", "muted"));
            return;
        }
        switch (item.getValue()) {
            case ModuleEntry module -> {
                details.getChildren().addAll(label("MODULE", "caption"), label(module.title(), "title"),
                        label("Consuming module: " + module.consumer(), "muted"),
                        label(quantity(item.getChildren().size(), "direct dependency", "direct dependencies"), "heading"));
                for (var child : item.getChildren()) {
                    var link = new Hyperlink(child.getValue().title());
                    link.setWrapText(true);
                    link.setOnAction(event -> {
                        item.setExpanded(true);
                        tree.getSelectionModel().select(child);
                        tree.scrollTo(tree.getRow(child));
                    });
                    details.getChildren().add(link);
                }
            }
            case Library library -> explainLibrary(library);
        }
    }

    private void explainLibrary(Library library) {
        var result = library.resolution();
        var artifact = result.artifact();
        String consumer = library.request().dependencyPath().getFirst();
        details.getChildren().addAll(label("RESOLVED FOR  /  " + consumer, "caption"),
                label(artifact.group() + ":" + artifact.name() + ":" + result.selectedVersion(), "title"),
                label("Why this version?", "heading"),
                label(result.explanation().replace(" -> ", " → "), "body"),
                new Separator(), label("Dependency paths", "heading"));
        for (var request : result.candidates()) {
            details.getChildren().add(requestCard(request, library));
        }
        details.getChildren().addAll(label("Selected JAR", "heading"), label(result.jar().toString(), "muted"));
    }

    private static VBox requestCard(VersionCandidate request, Library library) {
        boolean selected = request.candidateVersion().equals(library.resolution().selectedVersion());
        String requested = "Requested " + request.requestedVersion();
        if (!request.requestedVersion().equals(request.candidateVersion())) {
            requested += "   →   " + request.candidateVersion();
        }
        int depth = request.dependencyPath().size() - 1;
        var version = label(requested + "   ·   " + (depth == 1 ? "Direct" : "Depth " + depth), "body");
        var line = new HBox(10, badge(selected), version);
        line.setAlignment(Pos.CENTER_LEFT);
        var card = new VBox(8, line, label(String.join(" → ", request.dependencyPath()), "path"));
        card.getStyleClass().add("request");
        if (request.equals(library.request())) {
            card.getStyleClass().add("current");
        }
        return card;
    }

    private static String quantity(int n, String singular) {
        return quantity(n, singular, singular + "s");
    }

    private static String quantity(int n, String singular, String plural) {
        return n + " " + (n == 1 ? singular : plural);
    }

    private static Label label(String text, String style) {
        var label = new Label(text);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    private static Label badge(boolean selected) {
        var badge = label(selected ? "Selected" : "Omitted", selected ? "selected-version" : "omitted");
        badge.setMinWidth(Region.USE_PREF_SIZE);
        return badge;
    }

    private static final class DependencyCell extends TreeCell<Entry> {
        @Override protected void updateItem(Entry entry, boolean empty) {
            super.updateItem(entry, empty);
            setGraphic(null);
            setAccessibleText(null);
            if (empty || entry == null) return;

            var icon = new SVGPath();
            icon.setContent(entry instanceof ModuleEntry
                    ? "M1 3 H6 L8 5 H15 V14 H1 Z" : "M8 1 L15 5 V12 L8 16 L1 12 V5 Z M1 5 L8 9 L15 5 M8 9 V16");
            icon.getStyleClass().add(entry instanceof ModuleEntry ? "module-icon" : "library-icon");
            var row = new HBox(9, icon, new Label(entry.title()));
            row.setAlignment(Pos.CENTER_LEFT);
            String suffix = "";
            if (entry instanceof ModuleEntry module && module.conflicts() > 0) {
                suffix = quantity(module.conflicts(), "conflict");
                row.getChildren().add(label(suffix, "omitted"));
            } else if (entry instanceof Library library && library.resolution().conflict()) {
                var status = badge(library.selected());
                suffix = "version conflict, " + status.getText();
                row.getChildren().add(status);
            }
            setAccessibleText(entry.title() + " " + suffix);
            setGraphic(row);
        }
    }
}

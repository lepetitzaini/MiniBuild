package org.example.minibuild.fx;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javafx.scene.control.TreeItem;
import org.example.minibuild.core.ConflictStrategy;
import org.example.minibuild.core.ProjectInput;
import org.example.minibuild.bootstrap.BuildServices;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class InspectionTest {
    @TempDir Path repo;

    @BeforeEach
    void prepareRepository() throws Exception {
        for (var version : List.of("1.0", "2.0")) {
            var dir = Files.createDirectories(repo.resolve("demo/text").resolve(version));
            Files.createFile(dir.resolve("text-" + version + ".jar"));
        }
    }

    private Inspection inspect(Path file, ConflictStrategy policy) throws Exception {
        var input = new ProjectInput(file, repo, policy);
        return Inspection.from(BuildServices.create().inspect(input));
    }

    private static List<String> titles(TreeItem<Inspection.Entry> parent) {
        return parent.getChildren().stream().map(item -> item.getValue().title()).toList();
    }

    @ParameterizedTest
    @CsvSource({"NEAREST_WINS,1.0,app -> demo:text:1.0", "HIGHEST_VERSION,2.0,app -> report -> demo:text:2.0"})
    void resolvesEachOccurrenceInItsConsumerTree(ConflictStrategy policy, String winner, String path)
            throws Exception {
        var view = inspect(Path.of("../samples/four-module/minibuild.json"), policy);
        assertEquals(List.of("base", "parser", "report", "app"), titles(view.root()));
        var roots = view.root().getChildren();
        assertTrue(roots.getFirst().isLeaf());
        var report = (Inspection.Library) roots.get(2).getChildren().getLast().getValue();
        assertFalse(report.resolution().conflict());
        assertEquals("2.0", report.resolution().selectedVersion());

        var app = roots.getLast();
        assertEquals(List.of("parser", "report", "demo:text:1.0"), titles(app));
        var direct = app.getChildren().getLast();
        var transitive = app.getChildren().get(1).getChildren().getLast();
        var first = (Inspection.Library) direct.getValue();
        var second = (Inspection.Library) transitive.getValue();
        assertEquals("demo:text:2.0", second.title());
        assertSame(first.resolution(), second.resolution());
        assertTrue(first.resolution().conflict());
        assertEquals(winner, first.resolution().selectedVersion());
        assertTrue(first.resolution().explanation().endsWith(path));
        assertEquals(List.of("app", "report", "demo:text:2.0"), second.request().dependencyPath());
        assertEquals(winner.equals("1.0"), first.selected());
        assertNotEquals(first.selected(), second.selected());
        assertEquals(List.of(first.selected() ? direct : transitive), view.conflicts());
    }

    @Test
    void keepsRangeAndRepeatedRequestsDistinctEvenWhenVersionsAgree() throws Exception {
        var file = Files.writeString(repo.resolve("project.json"), """
            {"modules":[{"name":"root","directory":"root","dependencies":[
              {"name":"text","group":"demo","version":"[1.0,2.0)"},
              {"name":"text","group":"demo","version":"1.0"}
            ]}]}
            """);
        var view = inspect(file, ConflictStrategy.NEAREST_WINS);
        var children = view.root().getChildren().getFirst().getChildren();
        assertEquals(2, children.size());
        assertEquals("[1.0,2.0)", ((Inspection.Library) children.getFirst().getValue()).request().requestedVersion());
        assertEquals("1.0", ((Inspection.Library) children.getLast().getValue()).request().requestedVersion());
        assertTrue(view.conflicts().isEmpty());
    }

    @Test
    void handlesAnEmptyWorkspace() throws Exception {
        var file = Files.writeString(repo.resolve("empty.json"), "{\"modules\":[]}");
        var view = inspect(file, ConflictStrategy.NEAREST_WINS);
        assertTrue(view.root().isLeaf());
        assertTrue(view.conflicts().isEmpty());
    }
}

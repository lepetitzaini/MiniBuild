package org.example.minibuild.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CoreContractsTest {
    private static final ModuleSpec APP = new ModuleSpec("app", Path.of("app"), List.of(), List.of());

    @Test
    void projectKeepsAnImmutableSnapshotOfTheModules() {
        var modules = new ArrayList<>(List.of(APP));
        var project = new ProjectSpec(Path.of("."), modules);

        modules.clear();

        assertEquals(List.of(APP), project.modules());
        assertThrows(UnsupportedOperationException.class, () -> project.modules().clear());
    }

    @Test
    void resolutionKeepsTheClasspathsAndTreeAfterTheResolverReusesItsCollections() {
        var id = new ArtifactId("demo", "text");
        var request = new DependencySpec.LibraryRef(id, "1.0", Set.of());
        var leaf = new DependencyNode(request, List.of());
        var children = new ArrayList<>(List.of(leaf));
        var root = new DependencyNode(new DependencySpec.ModuleRef("app", Set.of()), children);
        var candidate = new VersionCandidate(List.of("app", "demo:text"), "1.0", "1.0");
        var library = new ResolvedLibrary(id, "1.0", Path.of("text-1.0.jar"),
            List.of(candidate), false, "Direct dependency of app");

        var jars = new ArrayList<>(List.of(library));
        var classpaths = new HashMap<String, List<ResolvedLibrary>>();
        classpaths.put("app", jars);
        var trees = new HashMap<>(Map.of("app", root));
        var resolution = new ResolvedProject(new ProjectSpec(Path.of("."), List.of(APP)), classpaths, trees);

        jars.clear();
        classpaths.clear();
        children.clear();
        trees.clear();

        assertEquals(List.of(library), resolution.librariesByModule().get("app"));
        assertEquals(List.of(leaf), resolution.dependencyTreesByModule().get("app").children());
        assertThrows(UnsupportedOperationException.class, () -> resolution.librariesByModule().get("app").clear());
    }

    @Test
    void descriptorDiagnosticsExposeTheFileAndOneBasedLine() {
        var file = Path.of("minibuild.json");
        var error = new DescriptorException(file, 4, "missing name");

        assertEquals(file, error.file());
        assertEquals(4, error.line());
        assertEquals("minibuild.json:4: missing name", error.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new DescriptorException(file, 0, "missing name"));
    }

    @Test
    void cacheSkipsSucceedAndFailedOrBlockedTasksFailTheBuild() {
        var project = new ProjectSpec(Path.of("."), List.of(APP));
        var root = new DependencyNode(new DependencySpec.ModuleRef("app", Set.of()), List.of());
        var resolution = new ResolvedProject(project, Map.of("app", List.of()), Map.of("app", root));
        var compile = new TaskId("app", "compile");
        var test = new TaskId("app", "test");

        assertTrue(new BuildResult(resolution, Map.of(compile, TaskOutcome.SKIPPED, test, TaskOutcome.SUCCEEDED))
            .successful());
        assertFalse(new BuildResult(resolution, Map.of(compile, TaskOutcome.FAILED)).successful());
        assertFalse(new BuildResult(resolution, Map.of(test, TaskOutcome.BLOCKED)).successful());
    }
}

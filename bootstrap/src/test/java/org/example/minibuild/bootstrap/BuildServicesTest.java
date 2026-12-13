package org.example.minibuild.bootstrap;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BuildServicesTest {
    private static final TaskId COMPILE = new TaskId("app", "compile");

    private BuildRequest request(Path root, String workspace) throws Exception {
        var file = Files.writeString(root.resolve(workspace + ".json"), """
            {"rootDirectory":"%s","modules":[{"name":"app","directory":"app"}]}
            """.formatted(workspace));
        var input = new ProjectInput(file, root, ConflictStrategy.NEAREST_WINS);
        return new BuildRequest(input, List.of(COMPILE), 1);
    }

    @Test
    void oneServiceKeepsSeparateCachesForDifferentProjectRoots(@TempDir Path root) throws Exception {
        var service = BuildServices.create();
        var first = request(root, "first");
        var second = request(root, "second");
        for (var project : List.of(first, second)) {
            assertEquals(TaskOutcome.SUCCEEDED, service.build(project, event -> {}).outcomes().get(COMPILE));
        }
        for (var project : List.of(first, second)) {
            assertEquals(TaskOutcome.SKIPPED, service.build(project, event -> {}).outcomes().get(COMPILE));
        }
        assertTrue(Files.isDirectory(root.resolve("first/.minibuild/cache")));
        assertTrue(Files.isDirectory(root.resolve("second/.minibuild/cache")));
        assertFalse(Files.exists(root.resolve(".minibuild")));
    }
}

package org.example.minibuild.resolver;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ResolutionTest {
    @TempDir Path repo;
    private final DependencyResolver resolver = new LocalDependencyResolver();

    private void install(String group, String name, String version, String dependencies) throws Exception {
        var dir = Files.createDirectories(repo.resolve(group.replace('.', '/')).resolve(name).resolve(version));
        Files.createFile(dir.resolve(name + "-" + version + ".jar"));
        Files.writeString(dir.resolve("dependencies.json"), "{\"dependencies\":[" + dependencies + "]}");
    }

    private ProjectSpec project(String dependencies) throws Exception {
        var file = Files.writeString(repo.resolve("project.json"), """
            {"modules":[{"name":"app","directory":"app","dependencies":[%s]}]}
            """.formatted(dependencies));
        return new JsonDescriptorReader().read(file);
    }

    @Test
    void choosesPerConsumerAndKeepsBothPaths() throws Exception {
        install("demo", "text", "1.0", "");
        install("demo", "text", "2.0", "");
        install("other", "text", "3.0", "");
        var spec = new JsonDescriptorReader().read(Path.of("../samples/four-module/minibuild.json"));
        var nearest = resolver.resolve(spec, repo, ConflictStrategy.NEAREST_WINS);
        var app = nearest.librariesByModule().get("app").getFirst();
        assertEquals("1.0", app.selectedVersion());
        assertEquals("nearest-wins (shortest path, then declaration order) via app -> demo:text:1.0",
                app.explanation());
        assertTrue(app.conflict());
        assertEquals(2, app.candidates().size());
        assertEquals("2.0", nearest.librariesByModule().get("report").getFirst().selectedVersion());
        var highest = resolver.resolve(spec, repo, ConflictStrategy.HIGHEST_VERSION);
        var selected = highest.librariesByModule().get("app").getFirst();
        assertEquals("2.0", selected.selectedVersion());
        assertEquals("highest-version (numeric comparison) via app -> report -> demo:text:2.0",
                selected.explanation());
        assertEquals(2, new LocalRepository(repo).findCandidates(new ArtifactId("demo", "text")).size());
    }

    @Test
    void prunesRejectedBranchesAndHonorsExclusions() throws Exception {
        install("org.demo", "a", "1", """
            {"name":"b","version":"1"}
            """);
        install("org.demo", "a", "2", """
            {"artifact":{"group":"org.demo","name":"c"},"version":"1"}
            """);
        var spec = project("""
            {"group":"org.demo","name":"a","version":"1","exclusions":[{"group":"org.demo","name":"b"}]},
            {"group":"org.demo","name":"a","version":"[1,3)"}
            """);
        var result = resolver.resolve(spec, repo, ConflictStrategy.NEAREST_WINS);
        assertEquals(List.of("1"), result.librariesByModule().get("app").stream()
            .map(ResolvedLibrary::selectedVersion).toList());
    }

    @Test
    void cyclesHaveAnExplicitPath() throws Exception {
        install("demo", "x", "1", "{\"name\":\"x\",\"version\":\"1\"}");
        var spec = project("{\"group\":\"demo\",\"name\":\"x\",\"version\":\"1\"}");
        var error = assertThrows(MiniBuildException.class,
            () -> resolver.resolve(spec, repo, ConflictStrategy.NEAREST_WINS));
        assertTrue(error.getMessage().contains("demo:x"));
        var module = new ModuleSpec("app", Path.of("app"),
            List.of(new DependencySpec.ModuleRef("app", Set.of())), List.of());
        assertThrows(MiniBuildException.class, () -> resolver.resolve(
            new ProjectSpec(repo, List.of(module)), repo, ConflictStrategy.HIGHEST_VERSION));
    }
}

package org.example.minibuild.cli;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import org.example.minibuild.bootstrap.BuildServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FourModuleTest {
    private static final List<String> MODULES = List.of("base", "parser", "report", "app");
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final PrintStream log = new PrintStream(output);
    private final MiniBuild cli = new MiniBuild(BuildServices.create(), log, log);
    @TempDir Path root;

    private void prepareProject() throws Exception {
        Path fixture = Path.of("../samples/four-module");
        Files.copy(fixture.resolve("minibuild.json"), root.resolve("minibuild.json"));
        for (var module : MODULES) {
            try (var sources = Files.walk(fixture.resolve(module).resolve("src"))) {
                for (var file : sources.filter(Files::isRegularFile).toList()) {
                    Path dest = root.resolve(fixture.relativize(file));
                    Files.createDirectories(dest.getParent());
                    Files.copy(file, dest);
                }
            }
        }
        for (String version : List.of("1.0", "2.0")) {
            var dir = Files.createDirectories(root.resolve("repo/demo/text").resolve(version));
            try (var jar = new JarOutputStream(Files.newOutputStream(dir.resolve("text-" + version + ".jar")))) {
                // Both versions are metadata-only fixtures.
                jar.finish();
            }
        }
    }

    private void buildExpecting(List<String> changed) throws Exception {
        output.reset();
        int code = cli.run("build", root.resolve("minibuild.json").toString(), root.resolve("repo").toString());
        String trace = output.toString();
        assertEquals(0, code, trace);
        for (String module : MODULES) {
            String outcome = changed.contains(module) ? "SUCCEEDED" : "SKIPPED";
            for (String task : List.of("compile", "test", "package")) {
                String expected = module + ":" + task + " " + outcome;
                assertEquals(1, trace.lines().filter(expected::equals).count(), () -> expected + "\n" + trace);
            }
            try (var jar = new JarFile(root.resolve(module + "/target/" + module + ".jar").toFile())) {
                assertTrue(jar.stream().anyMatch(entry -> entry.getName().endsWith(".class")), module);
            }
        }
    }

    @Test
    void skipsUnchangedModulesAndRebuildsOnlyAffectedBranches() throws Exception {
        prepareProject();
        buildExpecting(MODULES);
        buildExpecting(List.of());
        var source = root.resolve("parser/src/main/java/sample/Parser.java");
        Files.writeString(source, Files.readString(source).replace("input.strip()", "input.trim()"));
        buildExpecting(List.of("parser", "app"));
        Files.delete(root.resolve("report/target/report.jar"));
        output.reset();
        assertEquals(0, cli.run("build", root.resolve("minibuild.json").toString(),
                root.resolve("repo").toString(), "nearest-wins", "report:package"));
        assertTrue(output.toString().contains("report:package SUCCEEDED"));
        assertFalse(output.toString().contains("app:"));
    }

    @Test
    void distinguishesUsageAndBuildFailures() throws Exception {
        assertEquals(2, cli.run("inspect"));
        assertEquals(2, cli.run("build", "unused", "unused", "unknown-strategy"));
        assertEquals(2, cli.run("build", "unused", "unused", "nearest-wins", "incomplete"));
        prepareProject();
        Files.writeString(root.resolve("parser/src/main/java/sample/Parser.java"), "broken source");
        assertEquals(1, cli.run("build", root.resolve("minibuild.json").toString(), root.resolve("repo").toString()));
        assertTrue(output.toString().contains("parser:compile FAILED"));
        assertTrue(output.toString().contains("app:package BLOCKED"));
    }
}

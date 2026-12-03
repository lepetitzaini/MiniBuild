package org.example.minibuild.cli;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.example.minibuild.bootstrap.BuildServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MiniBuildTest {
    @Test
    void explainsEitherSelectionAndReturnsAnErrorForMissingArtifacts(@TempDir Path root) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var cli = new MiniBuild(BuildServices.create(), new PrintStream(bytes), new PrintStream(bytes));
        String file = "../samples/four-module/minibuild.json";
        assertEquals(1, cli.run("inspect", file, root.toString()));
        for (var version : new String[] {"1.0", "2.0"}) {
            var dir = Files.createDirectories(root.resolve("demo/text").resolve(version));
            Files.createFile(dir.resolve("text-" + version + ".jar"));
        }
        for (var strategy : new String[] {"nearest-wins", "highest-version"}) {
            bytes.reset();
            assertEquals(0, cli.run("inspect", file, root.toString(), strategy));
            String output = bytes.toString().replace("\r\n", "\n");
            String winner = strategy.equals("nearest-wins") ? "1.0" : "2.0";
            assertTrue(output.contains("app\n  demo:text:" + winner), output);
            assertTrue(output.contains("app -> report -> demo:text:2.0"));
            assertTrue(output.contains("app -> demo:text:1.0"));
        }
    }
}

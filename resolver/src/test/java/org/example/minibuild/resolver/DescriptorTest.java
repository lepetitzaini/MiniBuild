package org.example.minibuild.resolver;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DescriptorTest {
    private final DescriptorReader reader = new JsonDescriptorReader();

    @Test
    void readsBothCheckedInProjects() throws Exception {
        var project = reader.read(Path.of("../minibuild.json"));
        assertEquals(List.of("core", "resolver", "engine", "bootstrap", "cli", "fx"),
                project.modules().stream().map(ModuleSpec::name).toList());
        var app = reader.read(Path.of("../samples/four-module/minibuild.json")).modules().getLast();
        var request = (DependencySpec.LibraryRef) app.dependencies().getLast();
        assertEquals(new ArtifactId("demo", "text"), request.artifact());
        assertEquals("1.0", request.versionRequirement());
    }

    @Test
    void decodesUnicodeEscapesOnceInKeysAndValues(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("project.json"), """
            {"mod\\u0075les":[{"name":"caf\\u00e9\\uD83D\\uDE80","directory":"app",
              "customTasks":[{"name":"show","command":["tool","\\\\u0041","\\u0022ok\\u0022"]}]
            }]}
            """);
        var module = reader.read(file).modules().getFirst();
        assertEquals("café🚀", module.name());
        assertEquals(List.of("tool", "\\u0041", "\"ok\""), module.customTasks().getFirst().command());
    }

    @Test
    void acceptsJsonLiteralsAndNumbersWithoutNumericConversion(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("project.json"), """
            {"extra": [true, false, null, 0, -0, 123, -0.25, 1e+2, 3.5E-4, 1e9999],
             "modules":\t[{"name":"app","directory":"app"}]}
            """);
        assertEquals("app", reader.read(file).modules().getFirst().name());
    }

    @Test
    void preservesArrayArgumentsAndStillSplitsStringCommands(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("project.json"), """
            {"modules":[{"name":"app","directory":"app","customTasks":[
              {"name":"array","command":["my tool","  hello  ","","   ","\\t\\n\\r","\\u001f"]},
              {"name":"string","command":"  tool   one two  "}
            ]}]}
            """);
        var tasks = reader.read(file).modules().getFirst().customTasks();
        assertEquals(List.of("my tool", "  hello  ", "", "   ", "\t\n\r", "\u001f"), tasks.getFirst().command());
        assertEquals(List.of("tool", "one", "two"), tasks.getLast().command());
    }

    @Test
    void readsQualifiedAndLocalTasks(@TempDir Path root) throws Exception {
        var file = Files.writeString(root.resolve("project.json"), """
            {"modules":[{"name":"app","directory":"app","customTasks":[
              {"name":"generate","command":["tool","two words"],
               "dependsOn":[{"module":"base","name":"compile"},"test"]}
            ]}]}
            """);
        var task = reader.read(file).modules().getFirst().customTasks().getFirst();
        assertEquals(List.of(new TaskId("base", "compile"), new TaskId("app", "test")), task.dependsOn());
        assertEquals(List.of("tool", "two words"), task.command());
    }

    @Test
    void errorsIdentifyTheMissingFieldAndTheInvalidVersionLine(@TempDir Path root) throws Exception {
        Path file = root.resolve("project.json");
        Files.writeString(file, "{\"modules\":[\n{\"name\":\"app\"}]}");
        var error = assertThrows(DescriptorException.class, () -> reader.read(file));
        assertEquals(2, error.line());
        assertTrue(error.getMessage().endsWith("Missing required field 'directory'"));
        Files.writeString(file, """
            {"modules":[{"name":"app","directory":"app","dependencies":[
              {"name":"lib",
               "version":"bad"}
            ]}]}
            """);
        error = assertThrows(DescriptorException.class, () -> reader.read(file));
        assertEquals(3, error.line());
        assertTrue(error.getMessage().contains("bad"));
    }

    @ParameterizedTest
    @CsvSource({"1.2.0,1.10.0,-1", "1.0,1.0.0,0", "2.1,2,1"})
    void versions(String left, String right, int order) {
        var a = new Version(left);
        var b = new Version(right);
        assertEquals(order, Integer.signum(a.compareTo(b)));
        if (order == 0) {
            assertEquals(a, b);
            assertEquals(a.hashCode(), b.hashCode());
        }
    }

    @ParameterizedTest
    @CsvSource({"'[1.0,2.0)',1,true", "'[1.0,2.0)',2,false", "'(1,2]',2,true", "1.2,1.20,false"})
    void ranges(String request, String version, boolean expected) {
        assertEquals(expected, VersionRange.parse(request).contains(version));
    }
}

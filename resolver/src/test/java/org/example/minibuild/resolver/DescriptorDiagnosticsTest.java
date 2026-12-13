package org.example.minibuild.resolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.example.minibuild.core.DescriptorException;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class DescriptorDiagnosticsTest {
    private static Stream<Arguments> invalidProjects() {
        String start = "{\n  \"modules\": [\n";
        String app = "{\"name\":\"app\",\"directory\":\"app\"";
        String command = start + app + ",\n\"customTasks\":[{\"name\":\"run\",\"command\":";
        String badEscape = "Invalid Unicode escape: expected four hexadecimal digits";
        return Stream.of(
            Arguments.of("", 1, "Empty JSON document"),
            Arguments.of("{\n  \"mod\\u00G5les\": []}", 2, badEscape),
            Arguments.of(start + "{\"name\":\"\\u12", 3, badEscape),
            Arguments.of(start + "{\"name\":\"\\u12\"}]}", 3, badEscape),
            Arguments.of(start + "{\"name\":\"\\u+041\"}]}", 3, badEscape),
            Arguments.of(start + "{\"name\":\"\\u１２３４\"}]}", 3, badEscape),
            Arguments.of(start + "{\"name\":\"\\u12\n34\"}]}", 3, badEscape),
            Arguments.of(start + "{\"name\":\"\\u000A\",\n\"directory\":\"app\"}]}",
                    3, "Field 'name' must be a non-blank string"),
            Arguments.of("{\n  \"modules\" []\n}", 2, "Expected ':' after key 'modules'"),
            Arguments.of("{\n  \"modules\": {}\n}", 2, "Field 'modules' must be an array"),
            Arguments.of(start + "{\"directory\":\"app\"}]}", 3, "Missing required field 'name'"),
            Arguments.of(start + app + "},\n" + app + "}]}", 4, "Duplicate module name 'app'"),
            Arguments.of(start + app + ",\n\"dependencies\":[{\"module\":\"other\",\"name\":\"x\"}]}]}",
                    4, "Ambiguous module and library reference"),
            Arguments.of(start + app + ",\n\"dependencies\":[{\"name\":\"x\",\n\"version\":\"1..2\"}]}]}",
                    5, "Invalid version or range '1..2': Invalid version segment '' in '1..2'"),
            Arguments.of(command + "\"\\u2003\"}]}]}", 4, "Field 'command' must not be blank"),
            Arguments.of(command + "[]}]}]}", 4, "Field 'command' must not be empty"),
            Arguments.of(command + "[\n\"  \",\"arg\"]}]}]}", 5, "Command executable must not be blank"),
            Arguments.of(command + "[\"tool\",\nfalse]}]}]}", 5, "Command argument must be a string")
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"truue", "TRUE", "Null", "NaN", "Infinity", "+1", "01", "-01",
            ".5", "1.", "1e", "1e+", "1.2.3", "１２", "true\f", "\u2003null"})
    void rejectsInvalidPrimitivesEvenInIgnoredFields(String token, @TempDir Path root) throws Exception {
        assertDiagnostic("{\n\"modules\": [],\n\"extra\": " + token + "}", 3,
                "Invalid JSON value: expected true, false, null or a number", root);
    }

    @ParameterizedTest
    @ValueSource(chars = {'\0', '\t', '\n', '\r', '\f', '\u001f'})
    void rejectsUnescapedControlCharacters(char control, @TempDir Path root) throws Exception {
        assertDiagnostic("{\n\"modules\": [],\n\"extra\": \"before" + control + "after\"}",
                3, "Unescaped control character in JSON string", root);
    }

    @ParameterizedTest
    @MethodSource("invalidProjects")
    void reportsFileLineAndMessage(String json, int line, String message, @TempDir Path root)
            throws Exception {
        assertDiagnostic(json.replace("\n", "\r\n"), line, message, root);
    }

    private static void assertDiagnostic(String json, int line, String message, Path root) throws Exception {
        Path file = Files.writeString(root.resolve("minibuild.json"), json);
        var error = assertThrows(DescriptorException.class, () -> new JsonDescriptorReader().read(file));
        assertEquals(file, error.file());
        assertEquals(line, error.line());
        assertEquals(file + ":" + line + ": " + message, error.getMessage());
    }
}

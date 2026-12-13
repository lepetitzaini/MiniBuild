package org.example.minibuild.resolver;

import org.example.minibuild.core.ArtifactId;
import org.example.minibuild.core.CustomTaskSpec;
import org.example.minibuild.core.DependencySpec;
import org.example.minibuild.core.DescriptorException;
import org.example.minibuild.core.DescriptorReader;
import org.example.minibuild.core.MiniBuildException;
import org.example.minibuild.core.ModuleSpec;
import org.example.minibuild.core.ProjectSpec;
import org.example.minibuild.core.TaskId;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class JsonDescriptorReader implements DescriptorReader {

    @Override
    public ProjectSpec read(Path descriptorFile) throws MiniBuildException {
        Path normalizedFile = descriptorFile.toAbsolutePath().normalize();
        String content;
        try {
            content = Files.readString(normalizedFile, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DescriptorException(normalizedFile, 1, "Unable to read descriptor file: " + e.getMessage());
        }

        JsonParser.JsonObject root = new JsonParser().parseObject(
                content,
                (message, line, cause) -> new DescriptorException(normalizedFile, Math.max(1, line), message)
        );

        Path rootDir = resolveRootDirectory(normalizedFile, root);
        JsonParser.JsonArray modulesArray = requireArray(normalizedFile, root, "modules");

        List<ModuleSpec> modules = new ArrayList<>();
        Set<String> seenNames = new LinkedHashSet<>();

        for (JsonParser.JsonNode item : modulesArray.elements()) {
            JsonParser.JsonObject modObj = requireObjectAt(normalizedFile, item, "modules element");
            String name = requireString(normalizedFile, modObj, "name");
            if (!seenNames.add(name)) {
                throw new DescriptorException(normalizedFile, modObj.line(), "Duplicate module name '" + name + "'");
            }

            Path relativeDir = parseRelativeDirectory(normalizedFile, modObj);
            List<DependencySpec> dependencies = parseDependencies(normalizedFile, modObj);
            List<CustomTaskSpec> customTasks = parseCustomTasks(normalizedFile, modObj, name);

            modules.add(new ModuleSpec(name, relativeDir, dependencies, customTasks));
        }

        return new ProjectSpec(rootDir, modules);
    }

    private Path resolveRootDirectory(Path descriptorFile, JsonParser.JsonObject root) throws DescriptorException {
        JsonParser.JsonNode node = root.fields().get("rootDirectory");
        Path base = descriptorFile.getParent() != null ? descriptorFile.getParent() : Path.of(".");
        if (node == null) {
            return base;
        }
        String raw = requireStringValue(descriptorFile, node, "rootDirectory");
        return base.resolve(parsePath(descriptorFile, node.line(), raw)).normalize();
    }

    private Path parsePath(Path file, int line, String raw) throws DescriptorException {
        try {
            return Path.of(raw);
        } catch (java.nio.file.InvalidPathException ex) {
            throw new DescriptorException(file, line, ex.getMessage());
        }
    }

    private Path parseRelativeDirectory(Path file, JsonParser.JsonObject modObj)
            throws DescriptorException {
        JsonParser.JsonNode dirNode = modObj.fields().get("directory");
        if (dirNode == null) {
            throw new DescriptorException(file, modObj.line(), "Missing required field 'directory'");
        }
        String raw = requireStringValue(file, dirNode, "directory");
        Path path = parsePath(file, dirNode.line(), raw);
        if (path.isAbsolute()) {
            throw new DescriptorException(file, dirNode.line(), "Module directory must be relative to project root");
        }
        return path.normalize();
    }

    private List<DependencySpec> parseDependencies(Path file, JsonParser.JsonObject modObj)
            throws DescriptorException {
        JsonParser.JsonNode depsNode = modObj.fields().get("dependencies");
        if (depsNode == null) {
            return List.of();
        }
        if (!(depsNode instanceof JsonParser.JsonArray depsArray)) {
            throw new DescriptorException(file, depsNode.line(), "Field 'dependencies' must be an array");
        }

        List<DependencySpec> result = new ArrayList<>();
        for (JsonParser.JsonNode elem : depsArray.elements()) {
            JsonParser.JsonObject depObj = requireObjectAt(file, elem, "dependency");
            result.add(parseDependency(file, depObj, "local"));
        }
        return result;
    }

    static DependencySpec parseDependency(Path file, JsonParser.JsonObject obj, String defaultGroup)
            throws DescriptorException {
        var fields = obj.fields();
        var exclusions = parseExclusions(file, obj, defaultGroup);
        if (fields.containsKey("module")) {
            if (fields.containsKey("artifact") || fields.containsKey("name") || fields.containsKey("version")) {
                throw new DescriptorException(file, obj.line(), "Ambiguous module and library reference");
            }
            return new DependencySpec.ModuleRef(requireString(file, obj, "module"), exclusions);
        }
        var coordinates = fields.containsKey("artifact")
                ? requireObjectAt(file, fields.get("artifact"), "artifact") : obj;
        var id = new ArtifactId(optionalString(file, coordinates, "group", defaultGroup),
                requireString(file, coordinates, "name"));
        var version = requireString(file, obj, "version");
        try {
            VersionRange.parse(version);
        } catch (IllegalArgumentException ex) {
            throw new DescriptorException(file, fields.get("version").line(),
                    "Invalid version or range '" + version + "': " + ex.getMessage());
        }
        return new DependencySpec.LibraryRef(id, version, exclusions);
    }

    private static Set<ArtifactId> parseExclusions(Path file, JsonParser.JsonObject depObj, String defaultGroup) throws DescriptorException {
        JsonParser.JsonNode exclNode = depObj.fields().get("exclusions");
        if (exclNode == null) {
            return Set.of();
        }
        if (!(exclNode instanceof JsonParser.JsonArray exclArray)) {
            throw new DescriptorException(file, exclNode.line(), "Field 'exclusions' must be an array");
        }

        Set<ArtifactId> exclusions = new LinkedHashSet<>();
        for (JsonParser.JsonNode elem : exclArray.elements()) {
            if (elem instanceof JsonParser.JsonString str) {
                String raw = str.value().trim();
                if (raw.isEmpty()) {
                    throw new DescriptorException(file, elem.line(), "Exclusion must not be blank");
                }
                if (raw.contains(":")) {
                    String[] parts = raw.split(":", 2);
                    exclusions.add(new ArtifactId(parts[0].trim(), parts[1].trim()));
                } else {
                    exclusions.add(new ArtifactId(defaultGroup, raw));
                }
            } else if (elem instanceof JsonParser.JsonObject exObj) {
                String name = requireString(file, exObj, "name");
                String group = optionalString(file, exObj, "group", defaultGroup);
                exclusions.add(new ArtifactId(group, name));
            } else {
                throw new DescriptorException(file, elem.line(), "Exclusion must be a string or object");
            }
        }
        return Set.copyOf(exclusions);
    }

    private List<CustomTaskSpec> parseCustomTasks(Path file, JsonParser.JsonObject modObj, String module)
            throws DescriptorException {
        JsonParser.JsonNode tasksNode = modObj.fields().get("customTasks");
        if (tasksNode == null) {
            return List.of();
        }
        if (!(tasksNode instanceof JsonParser.JsonArray tasksArray)) {
            throw new DescriptorException(file, tasksNode.line(), "Field 'customTasks' must be an array");
        }

        List<CustomTaskSpec> tasks = new ArrayList<>();
        for (JsonParser.JsonNode elem : tasksArray.elements()) {
            JsonParser.JsonObject taskObj = requireObjectAt(file, elem, "customTask");
            String taskName = requireString(file, taskObj, "name");

            List<TaskId> dependsOn = parseDependsOn(file, taskObj, module);
            List<String> command = parseCommand(file, taskObj, taskObj.line());
            List<Path> inputs = parseRelativePathList(file, taskObj, "inputs");
            List<Path> outputs = parseRelativePathList(file, taskObj, "outputs");

            try {
                tasks.add(new CustomTaskSpec(taskName, dependsOn, command, inputs, outputs));
            } catch (IllegalArgumentException ex) {
                throw new DescriptorException(file, taskObj.line(), ex.getMessage());
            }
        }
        return tasks;
    }

    private List<TaskId> parseDependsOn(Path file, JsonParser.JsonObject taskObj, String module) throws DescriptorException {
        JsonParser.JsonNode depNode = taskObj.fields().get("dependsOn");
        if (depNode == null) {
            return List.of();
        }
        if (!(depNode instanceof JsonParser.JsonArray arr)) {
            throw new DescriptorException(file, depNode.line(), "Field 'dependsOn' must be an array");
        }
        List<TaskId> result = new ArrayList<>();
        for (JsonParser.JsonNode elem : arr.elements()) {
            if (elem instanceof JsonParser.JsonString) {
                result.add(new TaskId(module, requireStringValue(file, elem, "dependsOn element")));
            } else {
                var ref = requireObjectAt(file, elem, "task reference");
                result.add(new TaskId(requireString(file, ref, "module"), requireString(file, ref, "name")));
            }
        }
        return result;
    }

    private List<String> parseCommand(Path file, JsonParser.JsonObject taskObj, int fallbackLine)
            throws DescriptorException {
        JsonParser.JsonNode cmdNode = taskObj.fields().get("command");
        if (cmdNode == null) {
            throw new DescriptorException(file, fallbackLine, "Missing required field 'command'");
        }
        if (cmdNode instanceof JsonParser.JsonString str) {
            String trimmed = str.value().trim();
            if (trimmed.isBlank()) {
                throw new DescriptorException(file, cmdNode.line(), "Field 'command' must not be blank");
            }
            return List.of(trimmed.split("\\s+"));
        }
        if (cmdNode instanceof JsonParser.JsonArray arr) {
            if (arr.elements().isEmpty()) {
                throw new DescriptorException(file, cmdNode.line(), "Field 'command' must not be empty");
            }
            List<String> args = new ArrayList<>();
            for (JsonParser.JsonNode elem : arr.elements()) {
                if (!(elem instanceof JsonParser.JsonString arg)) {
                    throw new DescriptorException(file, elem.line(), "Command argument must be a string");
                }
                if (args.isEmpty() && arg.value().isBlank()) {
                    throw new DescriptorException(file, elem.line(), "Command executable must not be blank");
                }
                args.add(arg.value());
            }
            return args;
        }
        throw new DescriptorException(file, cmdNode.line(), "Field 'command' must be a string or array of strings");
    }

    private List<Path> parseRelativePathList(Path file, JsonParser.JsonObject obj, String field)
            throws DescriptorException {
        JsonParser.JsonNode node = obj.fields().get(field);
        if (node == null) {
            return List.of();
        }
        if (!(node instanceof JsonParser.JsonArray arr)) {
            throw new DescriptorException(file, node.line(), "Field '" + field + "' must be an array");
        }
        List<Path> paths = new ArrayList<>();
        for (JsonParser.JsonNode elem : arr.elements()) {
            String raw = requireStringValue(file, elem, field + " element");
            Path p = parsePath(file, elem.line(), raw);
            if (p.isAbsolute()) {
                throw new DescriptorException(file, elem.line(), "Path in '" + field + "' must be relative");
            }
            paths.add(p.normalize());
        }
        return paths;
    }

    private JsonParser.JsonArray requireArray(Path file, JsonParser.JsonObject obj, String key)
            throws DescriptorException {
        JsonParser.JsonNode node = obj.fields().get(key);
        if (node == null) {
            throw new DescriptorException(file, obj.line(), "Missing required field '" + key + "'");
        }
        if (!(node instanceof JsonParser.JsonArray arr)) {
            throw new DescriptorException(file, node.line(), "Field '" + key + "' must be an array");
        }
        return arr;
    }

    private static JsonParser.JsonObject requireObjectAt(Path file, JsonParser.JsonNode node, String context)
            throws DescriptorException {
        if (!(node instanceof JsonParser.JsonObject obj)) {
            throw new DescriptorException(file, node.line(), "Expected object for " + context);
        }
        return obj;
    }

    private static String requireString(Path file, JsonParser.JsonObject obj, String key) throws DescriptorException {
        JsonParser.JsonNode node = obj.fields().get(key);
        if (node == null) {
            throw new DescriptorException(file, obj.line(), "Missing required field '" + key + "'");
        }
        return requireStringValue(file, node, key);
    }

    private static String optionalString(Path file, JsonParser.JsonObject obj, String key, String defaultValue)
            throws DescriptorException {
        JsonParser.JsonNode node = obj.fields().get(key);
        if (node == null) {
            return defaultValue;
        }
        return requireStringValue(file, node, key);
    }

    private static String requireStringValue(Path file, JsonParser.JsonNode node, String key) throws DescriptorException {
        if (!(node instanceof JsonParser.JsonString str) || str.value().isBlank()) {
            throw new DescriptorException(file, node.line(), "Field '" + key + "' must be a non-blank string");
        }
        return str.value().trim();
    }
}
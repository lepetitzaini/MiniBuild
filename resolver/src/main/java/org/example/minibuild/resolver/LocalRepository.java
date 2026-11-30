package org.example.minibuild.resolver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.example.minibuild.core.*;

public final class LocalRepository implements ArtifactRepository {
    public record CandidateArtifact(ArtifactId artifact, Version version, Path jarPath,
                                    List<DependencySpec.LibraryRef> transitiveDependencies) {}

    private final Path root;

    public LocalRepository(Path repositoryRoot) {
        root = repositoryRoot.toAbsolutePath().normalize();
    }

    private Path directory(ArtifactId id) throws DescriptorException {
        if (!id.group().matches("[\\w-]+(\\.[\\w-]+)*") || !id.name().matches("[\\w-][\\w.-]*")) {
            throw new DescriptorException(root, 1, "Invalid artifact coordinates " + id);
        }
        return root.resolve(id.group().replace('.', '/')).resolve(id.name());
    }

    @Override
    public Path jar(ArtifactId id, Version version) throws DescriptorException {
        return directory(id).resolve(version.raw()).resolve(id.name() + "-" + version.raw() + ".jar");
    }

    @Override
    public List<Version> versions(ArtifactId id) throws DescriptorException {
        Path dir = directory(id);
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        var versions = new ArrayList<Version>();
        try (var children = Files.list(dir)) {
            for (var path : children.filter(Files::isDirectory).toList()) {
                String name = path.getFileName().toString();
                if (name.matches("\\d+(\\.\\d+)*")) {
                    Version version = new Version(name);
                    if (Files.isRegularFile(jar(id, version))) {
                        versions.add(version);
                    }
                }
            }
        } catch (IOException | IllegalArgumentException e) {
            throw new DescriptorException(dir, 1, "Cannot list versions: " + e.getMessage());
        }
        versions.sort(Comparator.<Version>naturalOrder().thenComparing(Version::raw));
        return List.copyOf(versions);
    }

    public List<CandidateArtifact> findCandidates(ArtifactId id) throws DescriptorException {
        var result = new ArrayList<CandidateArtifact>();
        for (var version : versions(id)) {
            result.add(new CandidateArtifact(id, version, jar(id, version), dependencies(id, version)));
        }
        return List.copyOf(result);
    }

    public Optional<Path> findNeighboringDependenciesJson(Path jarPath) {
        return Optional.of(jarPath.resolveSibling("dependencies.json")).filter(Files::isRegularFile);
    }

    @Override
    public List<DependencySpec.LibraryRef> dependencies(ArtifactId id, Version version)
            throws DescriptorException {
        var metadata = findNeighboringDependenciesJson(jar(id, version));
        if (metadata.isEmpty()) {
            return List.of();
        }
        var file = metadata.get();
        String text;
        try {
            text = Files.readString(file);
        } catch (IOException ex) {
            throw new DescriptorException(file, 1, ex.getMessage());
        }
        var rootNode = new JsonParser().parseObject(text,
                (message, line, cause) -> new DescriptorException(file, line, message));
        var node = rootNode.fields().get("dependencies");
        if (node == null) {
            return List.of();
        }
        if (!(node instanceof JsonParser.JsonArray array)) {
            throw new DescriptorException(file, node.line(), "Expected dependencies array");
        }
        var result = new ArrayList<DependencySpec.LibraryRef>();
        for (var item : array.elements()) {
            if (!(item instanceof JsonParser.JsonObject obj)
                    || !(JsonDescriptorReader.parseDependency(file, obj, id.group())
                    instanceof DependencySpec.LibraryRef library)) {
                throw new DescriptorException(file, item.line(), "Expected library dependency");
            }
            result.add(library);
        }
        return List.copyOf(result);
    }
}

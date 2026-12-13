package org.example.minibuild.resolver;

import java.util.*;
import org.example.minibuild.core.*;

/** Resolves one consumer's classpath using the supplied conflict policy. */
final class ModuleResolution {
    private final Map<String, ModuleSpec> modules;
    private final ArtifactRepository repository;
    private final ConflictResolutionPolicy policy;
    private final Map<ArtifactId, List<Version>> available = new HashMap<>();
    private final Map<ArtifactId, List<VersionCandidate>> candidates = new LinkedHashMap<>();
    private final Map<ArtifactId, VersionCandidate> winners = new HashMap<>();
    private Map<ArtifactId, String> selected = Map.of();
    private String cycle;

    ModuleResolution(Map<String, ModuleSpec> modules, ArtifactRepository repository, ConflictResolutionPolicy policy) {
        this.modules = modules;
        this.repository = repository;
        this.policy = policy;
    }

    DependencyNode resolve(String consumer) throws MiniBuildException {
        // A new winner can invalidate an entire transitive branch. Rebuild requests
        // from reachable edges until the effective classpath stops changing.
        var visited = new HashSet<Map<ArtifactId, String>>();
        while (visited.add(selected)) {
            candidates.clear();
            cycle = null;
            var root = visit(new DependencySpec.ModuleRef(consumer, Set.of()), List.of(), Set.of());
            var next = selectVersions();
            if (next.equals(selected)) {
                if (cycle != null) {
                    throw new MiniBuildException("Dependency cycle: " + cycle);
                }
                return root;
            }
            selected = next;
        }
        throw new MiniBuildException("Unstable dependency selection for module " + consumer);
    }

    // Convergence depends on versions alone. Keep the exact winning paths for explanations.
    private Map<ArtifactId, String> selectVersions() throws MiniBuildException {
        var next = new LinkedHashMap<ArtifactId, String>();
        winners.clear();
        for (var entry : candidates.entrySet()) {
            var id = entry.getKey();
            var requests = entry.getValue();
            var choice = policy.select(Collections.unmodifiableList(requests));
            if (!requests.contains(choice)) {
                throw new MiniBuildException("Policy must select an existing candidate for "
                        + id.group() + ":" + id.name());
            }
            winners.put(id, choice);
            next.put(id, choice.candidateVersion());
        }
        return next;
    }

    private Version nominate(DependencySpec.LibraryRef ref) throws MiniBuildException {
        var id = ref.artifact();
        if (!available.containsKey(id)) {
            available.put(id, repository.versions(id));
        }
        var range = VersionRange.parse(ref.versionRequirement());
        return available.get(id).stream().filter(range::contains).max(Comparator.naturalOrder())
                .orElseThrow(() -> new MiniBuildException("No matching JAR for " + id.group() + ":"
                        + id.name() + " " + ref.versionRequirement()));
    }

    private DependencyNode visit(DependencySpec edge, List<String> parents, Set<ArtifactId> excluded)
            throws MiniBuildException {
        var path = new ArrayList<>(parents);
        List<? extends DependencySpec> dependencies;
        if (edge instanceof DependencySpec.ModuleRef ref) {
            var module = modules.get(ref.module());
            if (module == null) {
                throw new MiniBuildException("Unknown module " + ref.module());
            }
            path.add(ref.module());
            dependencies = module.dependencies();
        } else {
            var ref = (DependencySpec.LibraryRef) edge;
            var id = ref.artifact();
            var version = nominate(ref);
            path.add(id.group() + ":" + id.name() + ":" + version);
            candidates.computeIfAbsent(id, key -> new ArrayList<>())
                    .add(new VersionCandidate(path, ref.versionRequirement(), version.raw()));
            if (!version.raw().equals(selected.get(id))) {
                return new DependencyNode(edge, List.of());
            }
            dependencies = repository.dependencies(id, version);
        }
        if (parents.contains(path.getLast())) {
            cycle = String.join(" -> ", path);
            return new DependencyNode(edge, List.of());
        }
        var below = new HashSet<>(excluded);
        below.addAll(edge.exclusions());
        var children = new ArrayList<DependencyNode>();
        for (var child : dependencies) {
            if (child instanceof DependencySpec.LibraryRef ref && below.contains(ref.artifact())) {
                continue;
            }
            children.add(visit(child, path, below));
        }
        return new DependencyNode(edge, children);
    }

    List<ResolvedLibrary> libraries() throws MiniBuildException {
        var libraries = new ArrayList<ResolvedLibrary>();
        for (var entry : candidates.entrySet()) {
            var id = entry.getKey();
            var requests = entry.getValue();
            var choice = winners.get(id);
            String version = choice.candidateVersion();
            boolean conflict = requests.stream().anyMatch(c -> !c.candidateVersion().equals(version));
            libraries.add(new ResolvedLibrary(id, version, repository.jar(id, new Version(version)),
                    requests, conflict, policy.description() + " via " + String.join(" -> ", choice.dependencyPath())));
        }
        return List.copyOf(libraries);
    }
}

package org.example.minibuild.fx;

import java.util.*;
import javafx.scene.control.TreeItem;
import org.example.minibuild.core.*;

/** A detached tree. Only the resolver chooses versions and expands dependencies. */
record Inspection(TreeItem<Entry> root, List<TreeItem<Entry>> conflicts) {
    sealed interface Entry permits ModuleEntry, Library {
        String title();
    }

    record ModuleEntry(String title, String consumer, int conflicts) implements Entry {}

    record Library(ResolvedLibrary resolution, VersionCandidate request) implements Entry {
        @Override public String title() {
            return request.dependencyPath().getLast();
        }

        boolean selected() {
            return request.candidateVersion().equals(resolution.selectedVersion());
        }
    }

    static Inspection from(ResolvedProject project) {
        var root = new TreeItem<Entry>();
        var conflicts = new ArrayList<TreeItem<Entry>>();
        for (var spec : project.project().modules()) {
            String name = spec.name();
            var index = new ConsumerTree(name, project.librariesByModule().get(name));
            root.getChildren().add(index.item(project.dependencyTreesByModule().get(name), List.of()));
            conflicts.addAll(index.conflicts.values());
        }
        return new Inspection(root, List.copyOf(conflicts));
    }

    // The same path may request an artifact twice with different version ranges.
    private record Key(List<String> parents, ArtifactId artifact, String requirement) {}

    private static final class ConsumerTree {
        private final String consumer;
        private final Map<Key, Library> requests = new HashMap<>();
        private final Map<ArtifactId, TreeItem<Entry>> conflicts = new LinkedHashMap<>();
        private final int conflictCount;

        ConsumerTree(String consumer, List<ResolvedLibrary> libraries) {
            this.consumer = consumer;
            conflictCount = (int) libraries.stream().filter(ResolvedLibrary::conflict).count();
            for (var library : libraries) {
                for (var request : library.candidates()) {
                    var path = request.dependencyPath();
                    var parents = path.subList(0, path.size() - 1);
                    requests.put(new Key(parents, library.artifact(), request.requestedVersion()),
                            new Library(library, request));
                }
            }
        }

        TreeItem<Entry> item(DependencyNode node, List<String> parents) {
            Entry entry = switch (node.dependency()) {
                case DependencySpec.ModuleRef ref ->
                        new ModuleEntry(ref.module(), consumer, parents.isEmpty() ? conflictCount : 0);
                case DependencySpec.LibraryRef ref -> Objects.requireNonNull(
                        requests.get(new Key(parents, ref.artifact(), ref.versionRequirement())),
                        "Missing version candidate for " + ref.artifact() + " under " + parents);
            };
            var item = new TreeItem<>(entry);
            if (entry instanceof Library lib && lib.resolution().conflict()) {
                // Reveal both selected and omitted paths without expanding unrelated subtrees.
                item.setExpanded(true);
                if (lib.selected()) conflicts.putIfAbsent(lib.resolution().artifact(), item);
            }
            if (!node.children().isEmpty()) {
                var path = new ArrayList<>(parents);
                path.add(entry.title());
                for (var child : node.children()) {
                    var branch = item(child, path);
                    item.getChildren().add(branch);
                    if (branch.isExpanded()) item.setExpanded(true);
                }
            }
            return item;
        }
    }
}

package org.example.minibuild.core;

import java.util.List;
import java.util.Objects;

/** One occurrence in a module's tree. Sibling order follows the descriptor. */
public record DependencyNode(DependencySpec dependency, List<DependencyNode> children) {
    public DependencyNode {
        Objects.requireNonNull(dependency, "dependency");
        children = List.copyOf(children);
    }
}

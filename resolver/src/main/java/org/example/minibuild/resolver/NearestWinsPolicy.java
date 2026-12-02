package org.example.minibuild.resolver;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.example.minibuild.core.VersionCandidate;

public final class NearestWinsPolicy implements ConflictResolutionPolicy {
    @Override
    public VersionCandidate select(List<VersionCandidate> candidates) {
        return Collections.min(candidates, Comparator.comparingInt(c -> c.dependencyPath().size()));
    }

    @Override
    public String description() {
        return "nearest-wins (shortest path, then declaration order)";
    }
}

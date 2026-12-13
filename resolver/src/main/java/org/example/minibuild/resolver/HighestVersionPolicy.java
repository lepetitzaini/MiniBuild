package org.example.minibuild.resolver;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.example.minibuild.core.VersionCandidate;

public final class HighestVersionPolicy implements ConflictResolutionPolicy {
    @Override
    public VersionCandidate select(List<VersionCandidate> candidates) {
        return Collections.max(candidates, Comparator.comparing(c -> new Version(c.candidateVersion())));
    }

    @Override
    public String description() {
        return "highest-version (numeric comparison)";
    }
}

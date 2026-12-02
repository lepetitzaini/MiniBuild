package org.example.minibuild.resolver;

import java.util.List;
import org.example.minibuild.core.ConflictStrategy;
import org.example.minibuild.core.VersionCandidate;

/** Chooses among requests for one artifact after each version range has been resolved. */
public interface ConflictResolutionPolicy {
    /**
     * Return one of the supplied candidates. The list is nonempty, read-only and in
     * traversal order. An identical list must produce the same choice on each pass.
     */
    VersionCandidate select(List<VersionCandidate> candidates);

    /** Describes the selection rule, without the winning dependency path. */
    String description();

    static ConflictResolutionPolicy forStrategy(ConflictStrategy strategy) {
        return switch (strategy) {
            case NEAREST_WINS -> new NearestWinsPolicy();
            case HIGHEST_VERSION -> new HighestVersionPolicy();
        };
    }
}

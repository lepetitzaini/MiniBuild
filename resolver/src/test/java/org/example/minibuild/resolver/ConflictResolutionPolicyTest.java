package org.example.minibuild.resolver;

import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import org.example.minibuild.core.VersionCandidate;
import org.junit.jupiter.api.Test;

class ConflictResolutionPolicyTest {
    private static final VersionCandidate DIRECT = new VersionCandidate(
            List.of("app", "demo:text:1.2"), "1.2", "1.2");
    private static final VersionCandidate TRANSITIVE = new VersionCandidate(
            List.of("app", "report", "demo:text:1.10"), "[1,2)", "1.10");

    @Test
    void nearestWinsPrefersAShorterPathEvenWhenDiscoveredLater() {
        assertSame(DIRECT, new NearestWinsPolicy().select(List.of(TRANSITIVE, DIRECT)));
    }

    @Test
    void nearestWinsBreaksEqualDepthTiesByDeclarationOrder() {
        var other = new VersionCandidate(List.of("app", "demo:text:2"), "2", "2");
        var policy = new NearestWinsPolicy();
        assertSame(DIRECT, policy.select(List.of(DIRECT, other)));
        assertSame(other, policy.select(List.of(other, DIRECT)));
    }

    @Test
    void highestVersionComparesResolvedVersionsNumericallyAcrossDepths() {
        assertSame(TRANSITIVE, new HighestVersionPolicy().select(List.of(DIRECT, TRANSITIVE)));
    }

    @Test
    void highestVersionKeepsFirstPathForNumericallyEquivalentVersions() {
        var equivalent = new VersionCandidate(List.of("app", "demo:text:1.10.0"), "1.10.0", "1.10.0");
        assertSame(TRANSITIVE, new HighestVersionPolicy().select(List.of(TRANSITIVE, equivalent)));
    }
}

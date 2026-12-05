package org.example.minibuild.resolver;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.example.minibuild.core.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ResolutionPolicyTest {
    private static final ArtifactId TEXT = new ArtifactId("demo", "text");
    private static final ArtifactId OLD = new ArtifactId("demo", "legacy");
    private static final ArtifactId NEW = new ArtifactId("demo", "modern");

    private static DependencySpec.LibraryRef ref(ArtifactId id, String version) {
        return new DependencySpec.LibraryRef(id, version, Set.of());
    }

    private static final ArtifactRepository REPOSITORY = new ArtifactRepository() {
        public List<Version> versions(ArtifactId id) {
            return List.of(new Version("1.2"), new Version("1.10"));
        }

        public Path jar(ArtifactId id, Version version) {
            return Path.of(id.name() + "-" + version + ".jar");
        }

        public List<DependencySpec.LibraryRef> dependencies(ArtifactId id, Version version) {
            if (!id.equals(TEXT)) {
                return List.of();
            }
            return List.of(ref(version.raw().equals("1.2") ? OLD : NEW, "1.2"));
        }
    };

    private ResolvedProject resolve(ConflictStrategy policy, DependencySpec... edges)
            throws MiniBuildException {
        var module = new ModuleSpec("app", Path.of("app"), List.of(edges), List.of());
        var project = new ProjectSpec(Path.of("."), List.of(module));
        return new LocalDependencyResolver(path -> REPOSITORY).resolve(project, Path.of("."), policy);
    }

    @ParameterizedTest
    @CsvSource({"NEAREST_WINS,1.2,legacy", "HIGHEST_VERSION,1.10,modern"})
    void aLosingRequestHasNoTransitiveClasspathEntries(ConflictStrategy policy, String version,
                                                        String child) throws Exception {
        var result = resolve(policy, ref(TEXT, "1.2"), ref(TEXT, "[1,2)"));
        var libraries = result.librariesByModule().get("app");
        assertEquals(List.of(TEXT, new ArtifactId("demo", child)),
                libraries.stream().map(ResolvedLibrary::artifact).toList());
        assertEquals(version, libraries.getFirst().selectedVersion());
        assertEquals(2, libraries.getFirst().candidates().size());
        assertTrue(libraries.getFirst().conflict());
    }

    @Test
    void customPolicyDeterminesBothTheTransitiveBranchAndTheExplanation() throws Exception {
        var lastRequest = new ConflictResolutionPolicy() {
            @Override public VersionCandidate select(List<VersionCandidate> candidates) {
                return candidates.getLast();
            }

            @Override public String description() {
                return "last request";
            }
        };
        var module = new ModuleSpec("app", Path.of("app"),
                List.of(ref(TEXT, "1.10"), ref(TEXT, "1.2")), List.of());
        var project = new ProjectSpec(Path.of("."), List.of(module));
        var result = new LocalDependencyResolver(path -> REPOSITORY)
                .resolveWithPolicy(project, Path.of("."), lastRequest);
        var libraries = result.librariesByModule().get("app");

        assertEquals(List.of(TEXT, OLD), libraries.stream().map(ResolvedLibrary::artifact).toList());
        assertEquals("1.2", libraries.getFirst().selectedVersion());
        assertEquals("last request via app -> demo:text:1.2", libraries.getFirst().explanation());
    }

    @Test
    void rejectsPoliciesThatInventAnUnrequestedVersion() {
        var invalid = new ConflictResolutionPolicy() {
            @Override public VersionCandidate select(List<VersionCandidate> candidates) {
                return new VersionCandidate(List.of("app", "demo:text:99"), "99", "99");
            }

            @Override public String description() {
                return "invalid";
            }
        };
        var module = new ModuleSpec("app", Path.of("app"), List.of(ref(TEXT, "1.2")), List.of());
        var project = new ProjectSpec(Path.of("."), List.of(module));
        var resolver = new LocalDependencyResolver(path -> REPOSITORY);
        var error = assertThrows(MiniBuildException.class,
                () -> resolver.resolveWithPolicy(project, Path.of("."), invalid));
        assertEquals("Policy must select an existing candidate for demo:text", error.getMessage());
    }

    @Test
    void exclusionAppliesToOnlyOneOfTwoPaths() throws Exception {
        var excluded = new DependencySpec.LibraryRef(TEXT, "1.2", Set.of(OLD));
        var result = resolve(ConflictStrategy.NEAREST_WINS, excluded, ref(TEXT, "1.2"));
        var paths = result.dependencyTreesByModule().get("app").children();
        assertTrue(paths.getFirst().children().isEmpty());
        assertEquals(ref(OLD, "1.2"), paths.getLast().children().getFirst().dependency());
        assertFalse(result.librariesByModule().get("app").getFirst().conflict());
    }

    @Test
    void unmatchedRangeIdentifiesTheRequest() {
        var error = assertThrows(MiniBuildException.class,
                () -> resolve(ConflictStrategy.HIGHEST_VERSION, ref(TEXT, "[2,3)")));
        assertTrue(error.getMessage().contains("demo:text [2,3)"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[2,1]", "[1,2", "1.0)", "1.x", "1..2", "[1,2,3)", " "})
    void rejectsInvalidRequirements(String value) {
        assertThrows(IllegalArgumentException.class, () -> VersionRange.parse(value));
    }

    @ParameterizedTest
    @CsvSource({"'(,2]',2,true", "'(,2)',2,false", "'[1,)',1,true", "'(1,)',1.0,false",
                "'[1,2)',1.10,true", "'[1,2)',0.9,false", "1.0,1.0.0,true"})
    void handlesOpenRangesAndEquivalentVersions(String range, String version, boolean expected) {
        assertEquals(expected, VersionRange.parse(range).contains(version));
    }
}

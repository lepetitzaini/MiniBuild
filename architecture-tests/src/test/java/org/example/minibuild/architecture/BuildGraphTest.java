package org.example.minibuild.architecture;

import static org.example.minibuild.architecture.ModuleRules.*;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;
import javax.xml.xpath.XPathNodes;
import org.example.minibuild.core.DependencySpec;
import org.example.minibuild.resolver.JsonDescriptorReader;
import org.junit.jupiter.api.Test;

/** Bytecode checks alone cannot detect an unused dependency in a build descriptor. */
class BuildGraphTest {
    @Test
    void mavenReactorContainsTheProductionModulesAndTheTestSuite() throws Exception {
        var expected = new HashSet<>(DEPENDENCIES.keySet());
        expected.add("architecture-tests");
        assertEquals(expected, values(ROOT, "/project/modules/module"), "pom.xml modules");
    }

    @Test
    void mavenDeclaresOnlyTheExpectedProjectDependencies() throws Exception {
        String internal = "/project/dependencies/dependency[starts-with(artifactId,'minibuild-')]/artifactId";
        assertEquals(Set.of(), values(ROOT, internal), "Internal dependencies inherited from parent");
        for (var entry : DEPENDENCIES.entrySet()) {
            var expected = entry.getValue().stream().map(name -> "minibuild-" + name).collect(Collectors.toSet());
            assertEquals(expected, values(ROOT.resolve(entry.getKey()), internal), entry.getKey() + "/pom.xml");
        }
    }

    @Test
    void onlyTheTestSuiteDeclaresArchUnit() throws Exception {
        String archUnit = "/project/dependencies/dependency[groupId='com.tngtech.archunit']/artifactId";
        assertEquals(Set.of(), values(ROOT, archUnit), "ArchUnit must not be inherited");
        for (String module : DEPENDENCIES.keySet()) {
            assertEquals(Set.of(), values(ROOT.resolve(module), archUnit), module + "/pom.xml");
        }
    }

    @Test
    void selfBuildUsesTheSameProductionGraph() throws Exception {
        var project = new JsonDescriptorReader().read(ROOT.resolve("minibuild.json"));
        var names = new HashSet<String>();
        for (var module : project.modules()) {
            names.add(module.name());
            assertEquals(Path.of(module.name()), module.directory(), "Directory of " + module.name());
            var edges = module.dependencies().stream()
                    .filter(DependencySpec.ModuleRef.class::isInstance)
                    .map(DependencySpec.ModuleRef.class::cast)
                    .map(DependencySpec.ModuleRef::module)
                    .collect(Collectors.toSet());
            assertEquals(DEPENDENCIES.get(module.name()), edges, "minibuild.json dependencies of " + module.name());
        }
        assertEquals(DEPENDENCIES.keySet(), names, "minibuild.json modules");
    }

    private static Set<String> values(Path directory, String expression) throws Exception {
        var factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var document = factory.newDocumentBuilder().parse(directory.resolve("pom.xml").toFile());
        var xpath = XPathFactory.newInstance().newXPath();
        var values = new HashSet<String>();
        for (var node : xpath.evaluateExpression(expression, document, XPathNodes.class)) {
            values.add(node.getTextContent().strip());
        }
        return values;
    }
}

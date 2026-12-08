package org.example.minibuild.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.*;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.*;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.example.minibuild.architecture.ModuleRules.*;
import static org.junit.jupiter.api.Assertions.*;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Stream;
import org.example.minibuild.core.ConflictStrategy;
import org.example.minibuild.engine.*;
import org.example.minibuild.resolver.ConflictResolutionPolicy;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class ArchitectureTest {
    private static JavaClasses production;

    private static Set<String> modules() {
        return DEPENDENCIES.keySet();
    }

    private static Path output(String module) {
        return ROOT.resolve(module).resolve("target/classes");
    }

    @BeforeAll
    static void importProductionClasses() {
        for (String module : modules()) {
            assertTrue(Files.isDirectory(output(module)),
                    "Missing " + output(module) + ". Run mvn -pl architecture-tests -am test");
        }
        production = new ClassFileImporter().importPaths(modules().stream().map(ArchitectureTest::output).toList());
    }

    @Test
    void everyClassBelongsToTheModuleThatCompiledIt() {
        for (var type : production) {
            var path = Path.of(type.getSource().orElseThrow().getUri());
            String module = ROOT.relativize(path).getName(0).toString();
            assertTrue(resideInAPackage(BASE + "." + module + "..").test(type),
                    () -> type.getName() + " was compiled in the wrong module: " + module);
        }
    }

    @ParameterizedTest
    @MethodSource("modules")
    void respectsDirectModuleBoundaries(String module) {
        String[] allowed = Stream.concat(Stream.of(module), DEPENDENCIES.get(module).stream())
                .map(name -> BASE + "." + name + "..").toArray(String[]::new);
        classes().that().resideInAPackage(BASE + "." + module + "..")
                .should().onlyDependOnClassesThat(resideOutsideOfPackage(BASE + "..").or(resideInAnyPackage(allowed)))
                .because("each module may use only its declared MiniBuild dependencies")
                .check(production);
    }

    @Test
    void modulesAreAcyclic() {
        slices().matching(BASE + ".(*)..").should().beFreeOfCycles().check(production);
    }

    @Test
    void onlyTheDesktopModuleUsesJavaFx() {
        noClasses().that().resideOutsideOfPackage(BASE + ".fx..")
                .should().dependOnClassesThat().resideInAnyPackage("javafx..", "com.sun.javafx..")
                .check(production);
    }

    @Test
    void onlyEntryPointsReachTheCompositionRoot() {
        noClasses().that().resideOutsideOfPackage(BASE + ".bootstrap..")
                .and().doNotHaveFullyQualifiedName(BASE + ".cli.MiniBuild")
                .and().doNotHaveFullyQualifiedName(BASE + ".fx.MiniBuildApp")
                .should().dependOnClassesThat().resideInAPackage(BASE + ".bootstrap..")
                .check(production);
    }

    @Test
    void buildServiceDependsOnInjectedContracts() {
        noClasses().that().haveFullyQualifiedName(DefaultBuildService.class.getName())
                .should().dependOnClassesThat(implement(TaskPlanner.class).or(implement(TaskScheduler.class))
                        .or(implement(JavaToolchain.class)).or(implement(BuildCache.class)))
                .check(production);
    }

    @Test
    void traversalDelegatesVersionSelectionToThePolicy() {
        noClasses().that().haveFullyQualifiedName(BASE + ".resolver.ModuleResolution")
                .should().dependOnClassesThat(implement(ConflictResolutionPolicy.class)
                        .or(equivalentTo(ConflictStrategy.class)))
                .check(production);
    }

    @Test
    void onlyTheDecoratorAccessesTheCacheDuringCommandExecution() {
        noClasses().that().implement(BASE + ".engine.BuildCommand")
                .and().doNotHaveFullyQualifiedName(BASE + ".engine.IncrementalCommand")
                .or().haveFullyQualifiedName(BASE + ".engine.ProjectTasks")
                .or().haveFullyQualifiedName(TaskExecutor.class.getName())
                .should().dependOnClassesThat(assignableTo(BuildCache.class))
                .check(production);
    }

    @Test
    void schedulingAndCachingAreIndependentOfConcreteCommands() {
        noClasses().that().haveFullyQualifiedName(BASE + ".engine.ProjectTasks")
                .or().haveFullyQualifiedName(TaskExecutor.class.getName())
                .or().haveFullyQualifiedName(BASE + ".engine.IncrementalCommand")
                .should().dependOnClassesThat().implement(BASE + ".engine.BuildCommand")
                .check(production);
    }
}

package com.audit.system;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import jakarta.persistence.Entity;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static org.assertj.core.api.Assertions.assertThat;

class ArchitectureTest {
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("com.audit.system");

    @Test
    void controllersDoNotAccessRepositories() {
        noClasses().that().resideInAPackage("..controller..")
                .should().dependOnClassesThat().resideInAPackage("..repository..")
                .check(CLASSES);
    }

    @Test
    void servicesDoNotDependOnControllers() {
        noClasses().that().resideInAPackage("..service..")
                .should().dependOnClassesThat().resideInAPackage("..controller..")
                .check(CLASSES);
    }

    @Test
    void controllersDoNotReturnEntitiesEvenInsideGenericResponses() {
        CLASSES.stream().filter(type -> type.getPackageName().contains(".controller"))
                .flatMap(type -> type.getMethods().stream())
                .forEach(method -> assertThat(method.getReturnType().getAllInvolvedRawTypes())
                        .as("Return type of %s", method.getFullName())
                        .noneMatch(type -> type.getBaseComponentType().isAnnotatedWith(Entity.class)));
    }

    @Test
    void featurePackagesAreFreeOfCycles() {
        slices().matching("com.audit.system.(*)..").should().beFreeOfCycles().check(CLASSES);
    }
}

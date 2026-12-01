package com.eadx.salesforce.common.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** sf-common is the shared base: it must not know about the adapter, the Kafka module, the app or the models. */
@AnalyzeClasses(packages = "com.eadx.salesforce.common", importOptions = ImportOption.DoNotIncludeTests.class)
class CommonArchitectureTest {

    @ArchTest
    static final ArchRule commonDoesNotDependOnOtherModules = noClasses()
            .that().resideInAPackage("com.eadx.salesforce.common..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.eadx.salesforce.adapter..",
                    "com.eadx.salesforce.kafka..",
                    "com.eadx.salesforce.app..",
                    "com.eadx.avro..",
                    "com.eadx.mapper..",
                    "com.eadx.mappers..",
                    "com.eadx.context..");
}

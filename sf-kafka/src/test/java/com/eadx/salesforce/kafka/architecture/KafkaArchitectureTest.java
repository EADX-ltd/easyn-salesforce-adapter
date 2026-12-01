package com.eadx.salesforce.kafka.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/** sf-kafka is the shared bottom layer: it knows nothing about Salesforce or the adapter. */
@AnalyzeClasses(packages = "com.eadx.salesforce.kafka", importOptions = ImportOption.DoNotIncludeTests.class)
class KafkaArchitectureTest {

    @ArchTest
    static final ArchRule kafkaDoesNotDependOnAdapter = noClasses()
            .that().resideInAPackage("com.eadx.salesforce.kafka..")
            .should().dependOnClassesThat().resideInAPackage("com.eadx.salesforce.adapter..");

    @ArchTest
    static final ArchRule kafkaDoesNotUseSalesforce = noClasses()
            .that().resideInAPackage("com.eadx.salesforce.kafka..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.apache.camel.component.salesforce..",
                    "org.apache.camel.salesforce.dto..");
}

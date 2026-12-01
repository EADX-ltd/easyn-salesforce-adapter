package com.eadx.salesforce.adapter.architecture;

import com.eadx.salesforce.kafka.watermark.WatermarkConstants;
import com.eadx.salesforce.kafka.watermark.WatermarkStore;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * sf-adapter talks to sf-kafka only through KafkaEndpointProducer (kafka.camel) and the
 * WatermarkStore interface. It never touches Kafka Streams.
 */
@AnalyzeClasses(packages = "com.eadx.salesforce.adapter", importOptions = ImportOption.DoNotIncludeTests.class)
class AdapterArchitectureTest {

    private static final DescribedPredicate<JavaClass> KAFKA_INTERNALS = DescribedPredicate.describe(
            "sf-kafka classes other than kafka.camel.*, WatermarkStore and WatermarkConstants",
            c -> c.getPackageName().startsWith("com.eadx.salesforce.kafka")
                    && !c.getPackageName().startsWith("com.eadx.salesforce.kafka.camel")
                    && !c.isEquivalentTo(WatermarkStore.class)
                    && !c.isEquivalentTo(WatermarkConstants.class));

    @ArchTest
    static final ArchRule adapterDoesNotUseKafkaStreams = noClasses()
            .that().resideInAPackage("com.eadx.salesforce.adapter..")
            .should().dependOnClassesThat().resideInAPackage("org.apache.kafka.streams..");

    @ArchTest
    static final ArchRule adapterUsesOnlyTheKafkaModuleApi = noClasses()
            .that().resideInAPackage("com.eadx.salesforce.adapter..")
            .should().dependOnClassesThat(KAFKA_INTERNALS);
}

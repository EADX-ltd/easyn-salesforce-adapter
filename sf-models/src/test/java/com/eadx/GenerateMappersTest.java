package com.eadx;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link GenerateMappers}: writes a MapStruct mapper interface per DTO that has an Avro class of the same simple name.
 * The DTOs are in {@code com.eadx.testdto.mappers.*}, their Avro stand-ins in {@code com.eadx.testavro.mappers.*}.
 */
class GenerateMappersTest {

    private static void generate(String scenario, Path out) throws Exception {
        GenerateMappers.main(new String[]{
                "com.eadx.testdto.mappers." + scenario, "com.eadx.testavro.mappers." + scenario, out.toString()});
    }

    @Nested
    class Main {

        @Test
        void writesTheExpectedMapper(@TempDir Path out) throws Exception {
            generate("golden", out);

            String expected;
            try (InputStream golden = getClass().getResourceAsStream("/golden/SprocketMapper.java.txt")) {
                expected = new String(golden.readAllBytes(), StandardCharsets.UTF_8);
            }
            assertThat(out.resolve("SprocketMapper.java")).content().isEqualTo(expected);
        }

        @Test
        void createsTheDestinationDirectory(@TempDir Path tmp) throws Exception {
            Path out = tmp.resolve("com/eadx/mappers");

            generate("golden", out);

            assertThat(out.resolve("SprocketMapper.java")).exists();
        }

        @Test
        void skipsDtosWithoutAnAvroClass(@TempDir Path out) throws Exception {
            generate("branches", out);

            try (var files = Files.list(out)) {
                assertThat(files.map(p -> p.getFileName().toString())).containsExactly("SprocketMapper.java");
            }
        }

        @Test
        void mapsFieldsPresentInBothClassesWithNormalisedNames(@TempDir Path out) throws Exception {
            generate("branches", out);

            assertThat(out.resolve("SprocketMapper.java")).content()
                    .contains("@Mapping(source = \"colour__c\", target = \"colourC\")")
                    .contains("@Mapping(source = \"colourC\", target = \"colour__c\")");
        }

        @Test
        void doesNotMapBlacklistedOneSidedOrInvalidFields(@TempDir Path out) throws Exception {
            generate("branches", out);

            assertThat(out.resolve("SprocketMapper.java")).content()
                    .doesNotContain("owner")
                    .doesNotContain("onlyInDto")
                    .doesNotContain("onlyInAvro")
                    .doesNotContain("odd$name");
        }

        @Test
        void ignoresRelationshipFieldsWhenCloningCopyingAndPatchingDtos(@TempDir Path out) throws Exception {
            generate("branches", out);

            String mapper = Files.readString(out.resolve("SprocketMapper.java"));
            assertThat(mapper.split("@Mapping\\(source = \"parent\", target = \"parent\", ignore = true\\)", -1)).hasSize(4);
            assertThat(mapper.split("@Mapping\\(source = \"gears\", target = \"gears\", ignore = true\\)", -1)).hasSize(4);
        }

        /** A primitive field has no superclass; it is mapped like any other scalar field. */
        @Test
        void mapsADtoWithAPrimitiveField(@TempDir Path out) throws Exception {
            GenerateMappers.main(new String[]{"com.eadx.testdto.primitive", "com.eadx.testavro.primitive", out.toString()});

            assertThat(out.resolve("CounterMapper.java")).exists();
        }
    }

    @Nested
    class NormalizeAvroFieldName {

        @ParameterizedTest
        @NullAndEmptySource
        void returnsNullAndEmptyAsIs(String name) {
            assertThat(GenerateMappers.normalizeAvroFieldName(name)).isEqualTo(name);
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({
                // Salesforce suffixes become a capital letter
                "Colour__c, colourC",
                "Parent__r, parentR",
                "Location__s, locationS",
                // a namespace separator is dropped and the next letter capitalised
                "SBQQ__Quantity__c, SBQQQuantityC",
                // single underscores split words, which are capitalised
                "account_Name_1__c, accountName1C",
                // a trailing "__" is not followed by a letter to capitalise and disappears in the split
                "x__, x",
                // empty segments between underscores are skipped
                "_a, a",
                // nothing left after the split: kept as is
                "_, _",
                // standard fields keep their (lower-cased first) name
                "Name, name",
                "IsDeleted, isDeleted",
        })
        void convertsASalesforceNameToTheAvroGetterProperty(String salesforceName, String avroName) {
            assertThat(GenerateMappers.normalizeAvroFieldName(salesforceName)).isEqualTo(avroName);
        }
    }

    @Nested
    class NormalizeDtoFieldName {

        @ParameterizedTest
        @NullAndEmptySource
        void returnsNullAndEmptyAsIs(String name) {
            assertThat(GenerateMappers.normalizeDtoFieldName(name)).isEqualTo(name);
        }

        @Test
        void onlyLowerCasesTheFirstLetter() {
            assertThat(GenerateMappers.normalizeDtoFieldName("Colour__c")).isEqualTo("colour__c");
        }
    }

    @Nested
    class Normalize {

        @ParameterizedTest(name = "\"{0}\" -> \"{1}\"")
        @CsvSource(value = {
                "Ab | ab",
                // an acronym at the start stays, like JavaBeans' decapitalize
                "AB | AB",
                "ab | ab",
                "A  | a",
                "a  | a",
                "'' | ''",
        }, delimiter = '|')
        void lowerCasesTheFirstLetterUnlessTheSecondIsUpperCase(String in, String out) {
            assertThat(GenerateMappers.normalize(in)).isEqualTo(out);
        }
    }
}

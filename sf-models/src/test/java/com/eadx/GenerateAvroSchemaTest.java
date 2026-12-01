package com.eadx;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.avro.LogicalTypes;
import org.apache.avro.Schema;
import org.apache.avro.SchemaBuilder;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link GenerateAvroSchema}: Salesforce DTO classes to {@code .avsc} files.
 * <p>
 * {@link Main} runs the generator end to end on the fake DTOs in {@code com.eadx.testdto.avroschema}. The other nested
 * classes test the JSON passes one by one, on hand-written schema JSON, because many of their branches handle shapes
 * that Jackson's AvroMapper does not produce for the DTOs camel-salesforce generates today.
 */
class GenerateAvroSchemaTest {

    private static final String WIDGETS = "com.eadx.testdto.avroschema";
    private static final ObjectMapper JSON = new ObjectMapper();

    private static ObjectNode object(String json) throws IOException {
        return (ObjectNode) JSON.readTree(json.replace('\'', '"'));
    }

    private static ArrayNode array(String json) throws IOException {
        return (ArrayNode) JSON.readTree(json.replace('\'', '"'));
    }

    private static JsonNode node(String json) throws IOException {
        return JSON.readTree(json.replace('\'', '"'));
    }

    private static Schema parse(Path avsc) throws IOException {
        return new Schema.Parser().parse(avsc.toFile());
    }

    private static List<String> fieldNames(Schema record) {
        return record.getFields().stream().map(Schema.Field::name).toList();
    }

    private static Schema nonNullBranch(Schema.Field field) {
        return field.schema().getTypes().stream().filter(s -> s.getType() != Schema.Type.NULL).findFirst().orElseThrow();
    }

    @Nested
    class Main {

        @Test
        void writesTheExpectedSchemaForADto(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            String expected;
            try (InputStream golden = getClass().getResourceAsStream("/golden/Widget.avsc")) {
                expected = new String(golden.readAllBytes(), StandardCharsets.UTF_8);
            }
            assertThat(out.resolve("Widget.avsc")).content().isEqualTo(expected);
        }

        @Test
        void writesOneFilePerDtoInThePackage(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            try (var files = Files.list(out)) {
                assertThat(files.map(p -> p.getFileName().toString())).containsExactlyInAnyOrder("Widget.avsc", "Plain.avsc");
            }
        }

        @Test
        void createsTheOutputDirectory(@TempDir Path tmp) throws IOException {
            Path out = tmp.resolve("does/not/exist");

            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            assertThat(out.resolve("Plain.avsc")).exists();
        }

        @Test
        void dropsRelationshipAndDescriptionFields(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            assertThat(fieldNames(parse(out.resolve("Widget.avsc"))))
                    .contains("Colour__c", "Quantity")
                    .doesNotContain("Who", "Gear", "Gears", "Info");
        }

        @Test
        void writesStringArrayFieldsAsNullableArraysOfStrings(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            Schema tags = nonNullBranch(parse(out.resolve("Widget.avsc")).getField("Tags"));
            assertThat(tags.getType()).isEqualTo(Schema.Type.ARRAY);
            assertThat(tags.getElementType().getType()).isEqualTo(Schema.Type.STRING);
        }

        @Test
        void writesLocalDateFieldsAsDates(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            Schema widget = parse(out.resolve("Widget.avsc"));
            assertThat(nonNullBranch(widget.getField("DueDate")).getLogicalType()).isEqualTo(LogicalTypes.date());
            // declared on the superclass AbstractSObjectBase
            assertThat(nonNullBranch(widget.getField("LastActivityDate")).getLogicalType()).isEqualTo(LogicalTypes.date());
        }

        @Test
        void writesZonedDateTimeFieldsAsTimestampMillis(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            Schema dueAt = nonNullBranch(parse(out.resolve("Widget.avsc")).getField("DueAt"));
            assertThat(dueAt.getLogicalType()).isEqualTo(LogicalTypes.timestampMillis());
        }

        @Test
        void movesCamelNestedRecordsToTheAvroNamespace(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            Schema attributes = nonNullBranch(parse(out.resolve("Widget.avsc")).getField("attributes"));
            assertThat(attributes.getFullName()).isEqualTo("com.eadx.avro.sf.Attributes");
        }

        @Test
        void makesEveryNullableFieldDefaultToNull(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            assertThat(parse(out.resolve("Widget.avsc")).getFields())
                    .allSatisfy(f -> assertThat(f.defaultVal()).isEqualTo(org.apache.avro.JsonProperties.NULL_VALUE));
        }

        @Test
        void writesNothingWhenThePackageHasNoDtos(@TempDir Path out) throws IOException {
            GenerateAvroSchema.main(new String[]{"com.eadx.testdto.nothinghere", out.toString()});

            try (var files = Files.list(out)) {
                assertThat(files).isEmpty();
            }
        }

        @Test
        void keepsOnlyWhitelistedFieldsWhenADescribeFileExists(@TempDir Path out, @TempDir Path describe) throws IOException {
            Files.writeString(describe.resolve("Widget.describe.json"),
                    "{\"fields\": [{\"name\": \"Colour__c\"}, {\"name\": \"Quantity\"}]}");

            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString(), describe.toString()});

            // Tags (a String[] field) is not in the describe file either
            assertThat(fieldNames(parse(out.resolve("Widget.avsc")))).containsExactly("Colour__c", "Quantity");
        }

        @Test
        void aWhitelistDoesNotCarryOverToTheNextRun(@TempDir Path out, @TempDir Path describe) throws IOException {
            Files.writeString(describe.resolve("Widget.describe.json"), "{\"fields\": [{\"name\": \"Quantity\"}]}");
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString(), describe.toString()});

            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString()});

            assertThat(fieldNames(parse(out.resolve("Widget.avsc")))).contains("Colour__c", "Quantity", "Tags");
        }

        @Test
        void keepsWhitelistedStringArrayFields(@TempDir Path out, @TempDir Path describe) throws IOException {
            Files.writeString(describe.resolve("Widget.describe.json"),
                    "{\"fields\": [{\"name\": \"Quantity\"}, {\"name\": \"Tags\"}]}");

            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString(), describe.toString()});

            assertThat(fieldNames(parse(out.resolve("Widget.avsc")))).containsExactly("Quantity", "Tags");
        }

        @Test
        void usesHeuristicsForDtosWithoutADescribeFile(@TempDir Path out, @TempDir Path describe) throws IOException {
            Files.writeString(describe.resolve("Widget.describe.json"), "{\"fields\": [{\"name\": \"Colour__c\"}]}");

            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString(), describe.toString()});

            assertThat(fieldNames(parse(out.resolve("Plain.avsc")))).contains("Label", "Name", "Id");
        }

        @Test
        void usesHeuristicsWhenTheDescribeDirectoryDoesNotExist(@TempDir Path out, @TempDir Path tmp) throws IOException {
            GenerateAvroSchema.main(new String[]{WIDGETS, out.toString(), tmp.resolve("missing").toString()});

            assertThat(fieldNames(parse(out.resolve("Widget.avsc")))).contains("Colour__c", "Id", "Name");
        }

        @Test
        void rejectsASingleArgument() {
            assertThatThrownBy(() -> GenerateAvroSchema.main(new String[]{WIDGETS}))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Need <basePackage> <outputDir> [describeDir]");
        }

        /** A primitive field has no superclass; it stays in the schema like any other scalar field. */
        @Test
        void keepsAPrimitiveField(@TempDir Path out) throws Exception {
            GenerateAvroSchema.main(new String[]{"com.eadx.testdto.primitive", out.toString()});

            assertThat(Files.readString(out.resolve("Counter.avsc"))).contains("\"name\" : \"Count\"");
        }

        @Test
        void defaultsToTheCamelDtoPackageAndTargetDirectoryWithoutArguments() {
            assertThat(GenerateAvroSchema.withDefaults(new String[0]))
                    .containsExactly("org.apache.camel.salesforce.dto", "./target/generated-avro");
        }

        @Test
        void keepsGivenArguments() {
            String[] args = {"a.b", "/out"};

            assertThat(GenerateAvroSchema.withDefaults(args)).isSameAs(args);
        }
    }

    @Nested
    class FixSchema {

        @Test
        void leavesAPrimitiveSchemaAlone() throws IOException {
            Schema fixed = GenerateAvroSchema.fixSchema(Schema.create(Schema.Type.STRING), null, Set.of("Tags"), Set.of());

            assertThat(fixed).isEqualTo(Schema.create(Schema.Type.STRING));
        }

        @Test
        void leavesANonRecordSchemaAlone() throws IOException {
            Schema array = SchemaBuilder.array().items().stringType();

            Schema fixed = GenerateAvroSchema.fixSchema(array, null, Set.of("Tags"), Set.of());

            assertThat(fixed).isEqualTo(array);
        }
    }

    @Nested
    class RewriteNamespacesAndTypes {

        @Test
        void ignoresNull() {
            GenerateAvroSchema.rewriteNamespacesAndTypes(null);
        }

        @Test
        void movesCamelNamespacesAndTypeNamesToTheAvroNamespace() throws IOException {
            ObjectNode schema = object("{'type': 'record', 'name': 'Account', 'namespace': 'org.apache.camel.salesforce.dto',"
                    + " 'fields': [{'name': 'Parent', 'type': 'org.apache.camel.salesforce.dto.Account'}]}");

            GenerateAvroSchema.rewriteNamespacesAndTypes(schema);

            assertThat(schema).isEqualTo(object("{'type': 'record', 'name': 'Account', 'namespace': 'com.eadx.avro.sf',"
                    + " 'fields': [{'name': 'Parent', 'type': 'com.eadx.avro.sf.Account'}]}"));
        }

        @Test
        void movesCamelTypeNamesInsideUnions() throws IOException {
            ArrayNode union = array("['null', 'org.apache.camel.component.salesforce.api.dto.Attributes', {'type': 'string'}]");

            GenerateAvroSchema.rewriteNamespacesAndTypes(union);

            assertThat(union).isEqualTo(array("['null', 'com.eadx.avro.sf.Attributes', {'type': 'string'}]"));
        }

        @Test
        void turnsZonedDateTimeIntoTimestampMillis() throws IOException {
            ObjectNode type = object("{'type': 'string', 'java-class': 'java.time.ZonedDateTime'}");

            GenerateAvroSchema.rewriteNamespacesAndTypes(type);

            assertThat(type).isEqualTo(object("{'type': 'long', 'logicalType': 'timestamp-millis'}"));
        }

        @Test
        void turnsALocalDateArrayIntoADate() throws IOException {
            ObjectNode type = object("{'type': 'array', 'items': 'int', 'java-class': 'java.time.LocalDate',"
                    + " 'java-element-class': 'java.lang.Integer'}");

            GenerateAvroSchema.rewriteNamespacesAndTypes(type);

            assertThat(type).isEqualTo(object("{'type': 'int', 'logicalType': 'date'}"));
        }

        @Test
        void keepsOtherJavaClasses() throws IOException {
            ObjectNode type = object("{'type': 'int', 'java-class': 'java.lang.Integer'}");

            GenerateAvroSchema.rewriteNamespacesAndTypes(type);

            assertThat(type).isEqualTo(object("{'type': 'int', 'java-class': 'java.lang.Integer'}"));
        }

        @Test
        void keepsObjectsWithoutATypeOrWithANonTextualType() throws IOException {
            ObjectNode field = object("{'name': 'x', 'type': ['null', 'string'], 'doc': {'note': 'no type here'}}");

            GenerateAvroSchema.rewriteNamespacesAndTypes(field);

            assertThat(field).isEqualTo(object("{'name': 'x', 'type': ['null', 'string'], 'doc': {'note': 'no type here'}}"));
        }

        @Test
        void ignoresScalarNodes() throws IOException {
            JsonNode scalar = node("'org.apache.camel.salesforce.dto.Account'");

            GenerateAvroSchema.rewriteNamespacesAndTypes(scalar);

            assertThat(scalar.asText()).isEqualTo("org.apache.camel.salesforce.dto.Account");
        }
    }

    @Nested
    class AddDefaultNullToNullableFields {

        @Test
        void ignoresNull() {
            GenerateAvroSchema.addDefaultNullToNullableFields(null);
        }

        @Test
        void addsDefaultNullToUnionsWithNull() throws IOException {
            ObjectNode record = object("{'type': 'record', 'name': 'R', 'fields': [{'name': 'a', 'type': ['null', 'string']}]}");

            GenerateAvroSchema.addDefaultNullToNullableFields(record);

            assertThat(record.at("/fields/0/default").isNull()).isTrue();
        }

        @Test
        void keepsAnExistingDefault() throws IOException {
            ObjectNode record = object("{'fields': [{'name': 'a', 'type': ['null', 'string'], 'default': 'x'}]}");

            GenerateAvroSchema.addDefaultNullToNullableFields(record);

            assertThat(record.at("/fields/0/default").asText()).isEqualTo("x");
        }

        @Test
        void leavesUnionsWithoutNullAndNonUnionTypesAlone() throws IOException {
            ObjectNode record = object("{'fields': [{'name': 'a', 'type': ['string', 'int']},"
                    + " {'name': 'b', 'type': 'string'}, {'name': 'c'}]}");

            GenerateAvroSchema.addDefaultNullToNullableFields(record);

            assertThat(record).isEqualTo(object("{'fields': [{'name': 'a', 'type': ['string', 'int']},"
                    + " {'name': 'b', 'type': 'string'}, {'name': 'c'}]}"));
        }

        @Test
        void handlesNestedRecordsInsideUnions() throws IOException {
            ArrayNode union = array("['null', {'type': 'record', 'name': 'N', 'fields': [{'name': 'a', 'type': ['null', 'int']}]}]");

            GenerateAvroSchema.addDefaultNullToNullableFields(union);

            assertThat(union.at("/1/fields/0/default").isNull()).isTrue();
        }
    }

    @Nested
    class MapNs {

        @Test
        void mapsTheGeneratedDtoPackage() {
            assertThat(GenerateAvroSchema.mapNs("org.apache.camel.salesforce.dto.Account")).isEqualTo("com.eadx.avro.sf.Account");
        }

        @Test
        void mapsTheCamelApiDtoPackage() {
            assertThat(GenerateAvroSchema.mapNs("org.apache.camel.component.salesforce.api.dto.Attributes"))
                    .isEqualTo("com.eadx.avro.sf.Attributes");
        }

        @Test
        void keepsOtherNames() {
            assertThat(GenerateAvroSchema.mapNs("string")).isEqualTo("string");
        }
    }

    @Nested
    class DropNonColumns {

        @Test
        void ignoresARecordWithoutFields() throws IOException {
            ObjectNode record = object("{'type': 'record', 'name': 'R'}");

            GenerateAvroSchema.dropNonColumns(record, null);

            assertThat(record.has("fields")).isFalse();
        }

        @Test
        void keepsOnlyWhitelistedFields() throws IOException {
            ObjectNode record = object("{'fields': [{'name': 'a'}, {'name': 'b'}]}");

            GenerateAvroSchema.dropNonColumns(record, Set.of("b"));

            assertThat(record).isEqualTo(object("{'fields': [{'name': 'b'}]}"));
        }

        @Test
        void keepsEveryFieldWithoutAWhitelist() throws IOException {
            ObjectNode record = object("{'fields': [{'name': 'Owner'}, {'name': 'OwnerId'}]}");

            GenerateAvroSchema.dropNonColumns(record, null);

            assertThat(record).isEqualTo(object("{'fields': [{'name': 'Owner'}, {'name': 'OwnerId'}]}"));
        }
    }

    @Nested
    class FullName {

        @Test
        void usesANameThatIsAlreadyQualified() throws IOException {
            assertThat(GenerateAvroSchema.fullName(object("{'name': 'a.b.C', 'namespace': 'x.y'}"))).isEqualTo("a.b.C");
        }

        @Test
        void qualifiesANameWithTheNamespace() throws IOException {
            assertThat(GenerateAvroSchema.fullName(object("{'name': 'C', 'namespace': 'x.y'}"))).isEqualTo("x.y.C");
        }

        @Test
        void usesTheSimpleNameWithoutANamespace() throws IOException {
            assertThat(GenerateAvroSchema.fullName(object("{'name': 'C'}"))).isEqualTo("C");
            assertThat(GenerateAvroSchema.fullName(object("{'name': 'C', 'namespace': ''}"))).isEqualTo("C");
        }
    }

    @Nested
    class SanitizeDanglingReferences {

        @Test
        void dropsFieldsThatReferenceUndefinedRecords() throws IOException {
            ObjectNode record = object("{'type': 'record', 'name': 'R', 'namespace': 'n', 'fields': ["
                    + "{'name': 'self', 'type': ['null', 'n.R']},"
                    + "{'name': 'other', 'type': ['null', 'n.Missing']},"
                    + "{'name': 'others', 'type': {'type': 'array', 'items': 'n.Missing'}},"
                    + "{'name': 'plain', 'type': 'string'}]}");

            GenerateAvroSchema.sanitizeDanglingReferences(record);

            assertThat(record.get("fields").findValuesAsText("name")).containsExactly("self", "plain");
        }

        @Test
        void sanitizesNestedRecords() throws IOException {
            ObjectNode record = object("{'type': 'record', 'name': 'R', 'fields': [{'name': 'nested', 'type': "
                    + "{'type': 'record', 'name': 'N', 'fields': [{'name': 'bad', 'type': 'Missing'}]}}]}");

            GenerateAvroSchema.sanitizeDanglingReferences(record);

            assertThat(record.at("/fields/0/type/fields")).isEmpty();
        }

        @Test
        void collectDefinedNamesFindsNamedRecordsAnywhere() throws IOException {
            Set<String> defined = new HashSet<>();

            GenerateAvroSchema.collectDefinedNames(node("[{'type': 'record', 'name': 'A', 'namespace': 'n'},"
                    + " {'type': 'record'}, {'type': 'enum', 'name': 'E'}, 'B']"), defined);

            assertThat(defined).containsExactly("n.A");
        }

        @Test
        void collectDefinedNamesIgnoresNull() {
            Set<String> defined = new HashSet<>();

            GenerateAvroSchema.collectDefinedNames(null, defined);

            assertThat(defined).isEmpty();
        }

        @Test
        void removeUndefinedRefsIgnoresNullAndScalars() throws IOException {
            GenerateAvroSchema.removeUndefinedRefs(null, Set.of());
            JsonNode scalar = node("'Missing'");

            GenerateAvroSchema.removeUndefinedRefs(scalar, Set.of());

            assertThat(scalar.asText()).isEqualTo("Missing");
        }

        @Test
        void removeUndefinedRefsWalksArrays() throws IOException {
            ArrayNode array = array("[{'fields': [{'name': 'bad', 'type': 'Missing'}]}]");

            GenerateAvroSchema.removeUndefinedRefs(array, Set.of());

            assertThat(array.at("/0/fields")).isEmpty();
        }
    }

    @Nested
    class FieldTypeIsUndefined {

        @Test
        void isFalseForNull() {
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(null, Set.of())).isFalse();
        }

        @Test
        void isTrueOnlyForUndefinedNamedTypes() throws IOException {
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("'n.Missing'"), Set.of())).isTrue();
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("'n.Defined'"), Set.of("n.Defined"))).isFalse();
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("'string'"), Set.of())).isFalse();
        }

        @Test
        void looksAtArrayItems() throws IOException {
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("{'type': 'array', 'items': 'Missing'}"), Set.of())).isTrue();
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("{'type': 'array', 'items': 'string'}"), Set.of())).isFalse();
        }

        @Test
        void isFalseForInlineNonArrayTypes() throws IOException {
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("{'type': 'record', 'name': 'Missing'}"), Set.of()))
                    .isFalse();
        }

        @Test
        void isTrueForAUnionWithAnyUndefinedBranch() throws IOException {
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("['null', 'Missing']"), Set.of())).isTrue();
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("['null', 'string']"), Set.of())).isFalse();
        }

        @Test
        void isFalseForOtherNodes() throws IOException {
            assertThat(GenerateAvroSchema.fieldTypeIsUndefined(node("1"), Set.of())).isFalse();
        }
    }

    @Nested
    class FixTypeNode {

        @Test
        void ignoresNull() {
            GenerateAvroSchema.fixTypeNode(null, Set.of());
        }

        @Test
        void removesUndefinedBranchesFromAUnion() throws IOException {
            ArrayNode union = array("['null', 'string', 'Missing', 'n.Defined', {'type': 'array', 'items': 'Missing'},"
                    + " {'type': 'array', 'items': 'n.Defined'}, {'type': 'array', 'items': 'string'},"
                    + " {'type': 'array', 'items': {'type': 'map', 'values': 'string'}}, {'type': 'array'},"
                    + " {'type': 'map', 'values': 'string'}, 1]");

            GenerateAvroSchema.fixTypeNode(union, Set.of("n.Defined"));

            assertThat(union).isEqualTo(array("['null', 'string', 'n.Defined',"
                    + " {'type': 'array', 'items': 'n.Defined'}, {'type': 'array', 'items': 'string'},"
                    + " {'type': 'array', 'items': {'type': 'map', 'values': 'string'}}, {'type': 'array'},"
                    + " {'type': 'map', 'values': 'string'}, 1]"));
        }

        @Test
        void cleansUnionsInsideArrayItems() throws IOException {
            ObjectNode array = object("{'type': 'array', 'items': ['null', 'Missing']}");

            GenerateAvroSchema.fixTypeNode(array, Set.of());

            assertThat(array).isEqualTo(object("{'type': 'array', 'items': ['null']}"));
        }

        @Test
        void leavesOtherTypesAlone() throws IOException {
            ObjectNode map = object("{'type': 'map', 'values': 'Missing'}");
            JsonNode named = node("'Missing'");

            GenerateAvroSchema.fixTypeNode(map, Set.of());
            GenerateAvroSchema.fixTypeNode(named, Set.of());

            assertThat(map).isEqualTo(object("{'type': 'map', 'values': 'Missing'}"));
            assertThat(named.asText()).isEqualTo("Missing");
        }
    }

    @Nested
    class IsNamed {

        @Test
        void treatsQualifiedNamesAsNamed() {
            assertThat(GenerateAvroSchema.isNamed("n.record")).isTrue();
        }

        @Test
        void treatsCapitalisedNamesAsNamed() {
            assertThat(GenerateAvroSchema.isNamed("Account")).isTrue();
        }

        @Test
        void treatsLowerCasePrimitivesAsNotNamed() {
            assertThat(GenerateAvroSchema.isNamed("string")).isFalse();
        }
    }

    @Nested
    class LoadWhitelists {

        @Test
        void readsTheFieldNamesOfEachDescribeFile(@TempDir Path dir) throws IOException {
            Files.writeString(dir.resolve("Account.describe.json"),
                    "{\"fields\": [{\"name\": \"Id\"}, {\"name\": \"Name\"}, {\"label\": \"no name\"}]}");
            Files.writeString(dir.resolve("Event.describe.json"), "{\"fields\": []}");
            Files.writeString(dir.resolve("notes.txt"), "ignored");

            Map<String, Set<String>> whitelists = GenerateAvroSchema.loadWhitelists(dir);

            assertThat(whitelists).isEqualTo(Map.of("Account", Set.of("Id", "Name"), "Event", Set.of()));
        }

        @Test
        void skipsAFileWithoutAnSObjectName(@TempDir Path dir) throws IOException {
            Files.writeString(dir.resolve(".describe.json"), "{\"fields\": [{\"name\": \"Id\"}]}");

            assertThat(GenerateAvroSchema.loadWhitelists(dir)).isEmpty();
        }

        @Test
        void skipsADescribeFileWithoutFields(@TempDir Path dir) throws IOException {
            Files.writeString(dir.resolve("Account.describe.json"), "{}");

            assertThat(GenerateAvroSchema.loadWhitelists(dir)).isEmpty();
        }

        @Test
        void skipsADescribeFileWhoseFieldsIsNotAnArray(@TempDir Path dir) throws IOException {
            Files.writeString(dir.resolve("Account.describe.json"), "{\"fields\": \"Name\"}");

            assertThat(GenerateAvroSchema.loadWhitelists(dir)).isEmpty();
        }
    }

    @Nested
    class RewriteLocalDateFields {

        @Test
        void turnsAnArrayIntoADate() throws IOException {
            ArrayNode fields = array("[{'name': 'D', 'type': {'type': 'array', 'items': 'int'}}]");

            GenerateAvroSchema.rewriteLocalDateFields(fields, Set.of("D"));

            assertThat(fields).isEqualTo(array("[{'name': 'D', 'type': {'type': 'int', 'logicalType': 'date'}}]"));
        }

        @Test
        void turnsAnArrayInsideAUnionIntoADate() throws IOException {
            ArrayNode fields = array("[{'name': 'D', 'type': ['null', {'type': 'array', 'items': 'int'}]}]");

            GenerateAvroSchema.rewriteLocalDateFields(fields, Set.of("D"));

            assertThat(fields).isEqualTo(array("[{'name': 'D', 'type': ['null', {'type': 'int', 'logicalType': 'date'}]}]"));
        }

        @Test
        void leavesNonArrayTypesAlone() throws IOException {
            ArrayNode fields = array("[{'name': 'D'}, {'name': 'E', 'type': {'type': 'int'}},"
                    + " {'name': 'F', 'type': ['null', {'type': 'int'}]}, {'name': 'G', 'type': 'int'}]");

            GenerateAvroSchema.rewriteLocalDateFields(fields, Set.of("D", "E", "F", "G"));

            assertThat(fields).isEqualTo(array("[{'name': 'D'}, {'name': 'E', 'type': {'type': 'int'}},"
                    + " {'name': 'F', 'type': ['null', {'type': 'int'}]}, {'name': 'G', 'type': 'int'}]"));
        }

        @Test
        void leavesOtherFieldsAlone() throws IOException {
            ArrayNode fields = array("[{'name': 'Tags', 'type': {'type': 'array', 'items': 'string'}}]");

            GenerateAvroSchema.rewriteLocalDateFields(fields, Set.of("D"));

            assertThat(fields).isEqualTo(array("[{'name': 'Tags', 'type': {'type': 'array', 'items': 'string'}}]"));
        }
    }
}

package com.eadx.salesforce.codegen;

import com.eadx.salesforce.codegen.GenerateSObjectRoutes.DataModel;
import com.eadx.salesforce.codegen.GenerateSObjectRoutes.DataModelDto;
import com.eadx.context.ModelContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for the build-time generator. Each test writes small stand-in templates and registers them in the
 * template directory's {@value GenerateSObjectRoutes#MANIFEST}, which decides scope (per object / aggregate),
 * target (java / other) and output path.
 */
class GenerateSObjectRoutesTest {

    private static final DataModelDto TWO_MODELS = new DataModelDto(List.of(
            model("Account"), model("Event")));

    @TempDir
    Path templates;
    @TempDir
    Path javaOut;
    @TempDir
    Path otherOut;

    @Test
    void mainRejectsAnythingButThreeArguments() {
        assertThatThrownBy(() -> GenerateSObjectRoutes.main(new String[]{"only-one"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("usage");
    }

    @Test
    void mainGeneratesForEverySObjectInModelContext() throws Exception {
        template("topics.ftl", "AGGREGATE OTHER createTopics.sh",
                "<#list dataModel.dataModels as m>${m.objectNameCamelCase};</#list>");

        GenerateSObjectRoutes.main(new String[]{templates.toString(), javaOut.toString(), otherOut.toString()});

        String expected = Arrays.stream(ModelContext.values())
                .map(c -> GenerateSObjectRoutes.toCamelCase(c.getSObjectName()) + ";")
                .reduce("", String::concat);
        assertThat(otherOut.resolve("createTopics.sh")).hasContent(expected);
    }

    @Test
    void modelsAreBuiltFromModelContext() {
        DataModel account = GenerateSObjectRoutes.models().getDataModels().stream()
                .filter(m -> m.getObjectName().equals(ModelContext.ACCOUNT.getSObjectName()))
                .findFirst().orElseThrow();

        assertThat(account.getObjectNameCamelCase()).isEqualTo("account");
        assertThat(account.getClassNameUpper()).isEqualTo("ACCOUNT");
        assertThat(account.getDtoName()).isEqualTo(ModelContext.ACCOUNT.getDtoName());
        assertThat(account.getAvroName()).isEqualTo(ModelContext.ACCOUNT.getAvroName());
    }

    @Test
    void perObjectTemplateWritesOneJavaFilePerSObject() throws Exception {
        template("repository.ftl", "PER_OBJECT JAVA com/example/repository/{Obj}Repository.java",
                "interface ${dataModel.objectName}Repository {}");

        GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS);

        Path dir = javaOut.resolve("com/example/repository");
        assertThat(dir.resolve("AccountRepository.java")).hasContent("interface AccountRepository {}");
        assertThat(dir.resolve("EventRepository.java")).hasContent("interface EventRepository {}");
        assertThat(otherOut).isEmptyDirectory();
    }

    @Test
    void aggregateJavaTemplateWritesOneFileForAllSObjects() throws Exception {
        template("config.ftl", "AGGREGATE JAVA com/example/config/Config.java",
                "<#list dataModel.dataModels as m>${m.objectName} </#list>");

        GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS);

        assertThat(javaOut.resolve("com/example/config/Config.java"))
                .hasContent("Account Event ");
        assertThat(otherOut).isEmptyDirectory();
    }

    @Test
    void otherTargetTemplateIsWrittenToTheOtherOutputDir() throws Exception {
        template("topics.ftl", "AGGREGATE OTHER createTopics.sh", "topics");

        GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS);

        assertThat(otherOut.resolve("createTopics.sh")).hasContent("topics");
        assertThat(javaOut).isEmptyDirectory();
    }

    @Test
    void nonTemplateFilesInTheTemplateDirAreIgnored() throws Exception {
        template("topics.ftl", "AGGREGATE OTHER createTopics.sh", "topics");
        Files.writeString(templates.resolve("README.md"), "not a template");

        GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS);

        assertThat(otherOut).isDirectoryContaining(p -> p.getFileName().toString().equals("createTopics.sh"));
        assertThat(otherOut.resolve("README.md")).doesNotExist();
        assertThat(otherOut.resolve(GenerateSObjectRoutes.MANIFEST)).doesNotExist();
    }

    @Test
    void emptyTemplateDirFailsTheBuild() {
        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No .ftl templates");
    }

    @Test
    void templateDirWithoutFtlFilesFailsTheBuild() throws IOException {
        Files.writeString(templates.resolve("notes.txt"), "x");

        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No .ftl templates");
    }

    @Test
    void unregisteredTemplateFailsTheBuildInsteadOfBeingSkipped() throws IOException {
        template("topics.ftl", "AGGREGATE OTHER createTopics.sh", "topics");
        Files.writeString(templates.resolve("somethingNew.ftl"), "x");

        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("somethingNew.ftl is not registered in templates.properties");
    }

    @Test
    void templateDirWithoutManifestFailsTheBuild() throws IOException {
        Files.writeString(templates.resolve("topics.ftl"), "topics");

        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No templates.properties in");
    }

    @Test
    void manifestEntryWithoutTemplateFailsTheBuild() throws IOException {
        template("topics.ftl", "AGGREGATE OTHER createTopics.sh", "topics");
        register("gone.ftl", "AGGREGATE OTHER gone.sh");

        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("registers templates that do not exist: [gone.ftl]");
    }

    @Test
    void manifestEntryWithoutThreePartsFailsTheBuild() throws IOException {
        template("topics.ftl", "AGGREGATE createTopics.sh", "topics");

        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("topics.ftl must be '<PER_OBJECT|AGGREGATE> <JAVA|OTHER> <path>'");
    }

    @Test
    void manifestEntryWithUnknownScopeFailsTheBuild() throws IOException {
        template("topics.ftl", "ONCE OTHER createTopics.sh", "topics");

        assertThatThrownBy(() -> GenerateSObjectRoutes.generate(templates, javaOut, otherOut, TWO_MODELS))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("topics.ftl has an unknown scope or target");
    }

    @Test
    void toCamelCaseLowercasesOnlyTheFirstCharacter() {
        assertThat(GenerateSObjectRoutes.toCamelCase("AccountContactRelation")).isEqualTo("accountContactRelation");
        assertThat(GenerateSObjectRoutes.toCamelCase("A")).isEqualTo("a");
    }

    @Test
    void toCamelCaseReturnsNullAndEmptyUnchanged() {
        assertThat(GenerateSObjectRoutes.toCamelCase(null)).isNull();
        assertThat(GenerateSObjectRoutes.toCamelCase("")).isEmpty();
    }

    /** Writes the template {@code name} and registers it with {@code spec} ({@code <scope> <target> <path>}). */
    private void template(String name, String spec, String content) throws IOException {
        Files.writeString(templates.resolve(name), content);
        register(name, spec);
    }

    private void register(String name, String spec) throws IOException {
        Files.writeString(templates.resolve(GenerateSObjectRoutes.MANIFEST), name + " = " + spec + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static DataModel model(String objectName) {
        return DataModel.builder()
                .objectName(objectName)
                .objectNameCamelCase(GenerateSObjectRoutes.toCamelCase(objectName))
                .classNameUpper(objectName.toUpperCase())
                .dtoName(objectName)
                .avroName(objectName)
                .build();
    }
}

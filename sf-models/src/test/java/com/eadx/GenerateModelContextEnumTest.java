package com.eadx;

import com.eadx.GenerateModelContextEnum.DataModel;
import com.eadx.GenerateModelContextEnum.DataModelDto;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link GenerateModelContextEnum}: writes the {@code ModelContext} enum, one constant per DTO, under the module
 * directory given by the {@code models.basedir} system property.
 */
class GenerateModelContextEnumTest {

    private static final String BASEDIR = "models.basedir";
    private static final String OUTPUT = "target/generated-sources/generated-context/com/eadx/context/ModelContext.java";

    @TempDir
    Path moduleDir;

    private String previousBasedir;

    @BeforeEach
    void pointBasedirAtATemporaryModule() {
        previousBasedir = System.getProperty(BASEDIR);
        System.setProperty(BASEDIR, moduleDir.toString());
    }

    @AfterEach
    void restoreBasedir() {
        if (previousBasedir == null) {
            System.clearProperty(BASEDIR);
        } else {
            System.setProperty(BASEDIR, previousBasedir);
        }
    }

    @Test
    void describesEachDtoOfThePackage() throws Exception {
        DataModelDto models = GenerateModelContextEnum.scanDtoClasses("com.eadx.testdto.context", "com.example.avro");

        assertThat(models.getDataModels()).containsExactly(DataModel.builder()
                .classNameUpper("THING")
                .objectName("Thing")
                .dtoName("com.eadx.testdto.context.Thing")
                .avroName("com.example.avro.Thing")
                .dtoClassType("com.eadx.testdto.context.Thing.class")
                .avroClassType("com.example.avro.Thing.class")
                .build());
    }

    @Test
    void skipsClassesNamedLikeQueryRecords() throws Exception {
        DataModelDto models = GenerateModelContextEnum.scanDtoClasses("com.eadx.testdto.context", "com.example.avro");

        assertThat(models.getDataModels()).extracting(DataModel::getObjectName).doesNotContain("QueryRecordsThing");
    }

    @Test
    void writesTheExpectedEnumUnderTheModuleDirectory() throws Exception {
        DataModelDto models = GenerateModelContextEnum.scanDtoClasses("com.eadx.testdto.context", "com.example.avro");

        GenerateModelContextEnum.generateModelContext(models, moduleDir.resolve(OUTPUT).getParent());

        String expected;
        try (InputStream golden = getClass().getResourceAsStream("/golden/ModelContext.java.txt")) {
            expected = new String(golden.readAllBytes(), StandardCharsets.UTF_8);
        }
        assertThat(moduleDir.resolve(OUTPUT)).content().isEqualTo(expected);
    }

    @Test
    void mainWritesAConstantPerGeneratedSalesforceDto() throws Exception {
        GenerateModelContextEnum.main(new String[0]);

        // the pom generates (at least) Account; see salesforce.objects in sf-models/pom.xml
        assertThat(moduleDir.resolve(OUTPUT)).content()
                .contains("public enum ModelContext")
                .contains("ACCOUNT(\"Account\",\"org.apache.camel.salesforce.dto.Account\", \"com.eadx.avro.sf.Account\"");
    }

    @Test
    void mainUsesThePackagesAndOutputDirectoryItIsGiven(@TempDir Path out) throws Exception {
        GenerateModelContextEnum.main(new String[]{"com.eadx.testdto.context", "com.example.avro", out.toString()});

        assertThat(out.resolve("ModelContext.java")).content()
                .contains("THING(\"Thing\",\"com.eadx.testdto.context.Thing\", \"com.example.avro.Thing\"");
    }

    @Test
    void mainResolvesARelativeOutputDirectoryAgainstTheModuleDirectory() throws Exception {
        GenerateModelContextEnum.main(new String[]{"com.eadx.testdto.context", "com.example.avro", "gen"});

        assertThat(moduleDir.resolve("gen/ModelContext.java")).exists();
    }

    @Test
    void mainRejectsAWrongNumberOfArguments() {
        assertThatThrownBy(() -> GenerateModelContextEnum.main(new String[]{"only.one"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Usage:");
    }

    @Test
    void loadsATemplateFromTheClasspath() throws Exception {
        Template template = GenerateModelContextEnum.loadTemplate(classpathConfiguration(), "viewClassTypeEnum.ftl");

        assertThat(template.getName()).isEqualTo("viewClassTypeEnum.ftl");
    }

    @Test
    void fallsBackToTheModuleTemplatesDirectory() throws Exception {
        Path templates = Files.createDirectories(moduleDir.resolve("src/main/resources/templates"));
        Files.writeString(templates.resolve("onlyOnDisk.ftl"), "Hello ${name}");

        Template template = GenerateModelContextEnum.loadTemplate(classpathConfiguration(), "onlyOnDisk.ftl");

        StringWriter out = new StringWriter();
        template.process(Map.of("name", "disk"), out);
        assertThat(out).hasToString("Hello disk");
    }

    @Test
    void failsWhenTheTemplateIsInNeitherPlace() throws Exception {
        Files.createDirectories(moduleDir.resolve("src/main/resources/templates"));

        assertThatThrownBy(() -> GenerateModelContextEnum.loadTemplate(classpathConfiguration(), "missing.ftl"))
                .isInstanceOf(TemplateNotFoundException.class);
    }

    private static Configuration classpathConfiguration() {
        Configuration configuration = new Configuration(Configuration.VERSION_2_3_33);
        configuration.setClassForTemplateLoading(GenerateModelContextEnum.class, GenerateModelContextEnum.TEMPLATES_JAVA_PATH);
        return configuration;
    }
}

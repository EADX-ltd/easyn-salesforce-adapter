package com.eadx;

import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import lombok.Builder;
import lombok.Data;
import org.reflections.Reflections;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class GenerateModelContextEnum {

    public static final String TEMPLATES_JAVA_PATH = "/templates";

    static final String[] DEFAULT_ARGS = {
            "org.apache.camel.salesforce.dto",
            "com.eadx.avro.sf",
            "target/generated-sources/generated-context/com/eadx/context"};

    /**
     * Arguments: {@code <dtoPackage> <avroPackage> <outputDir>}, or none for the defaults ({@link #DEFAULT_ARGS}).
     * A relative output directory is resolved against the module directory ({@code models.basedir}).
     */
    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            args = DEFAULT_ARGS;
        }
        if (args.length != 3) {
            throw new IllegalArgumentException("Usage: GenerateModelContextEnum <dtoPackage> <avroPackage> <outputDir>");
        }
        DataModelDto models = scanDtoClasses(args[0], args[1]);
        generateModelContext(models, moduleDir().resolve(args[2]));
    }

    @Data
    @Builder
    public static class DataModel {
        private String classNameUpper;
        private String objectName;
        private String dtoName;
        private String avroName;
        private String dtoClassType;
        private String avroClassType;
    }

    @Data
    @Builder
    public static class DataModelDto {
        private List<DataModel> dataModels;
    }

    static void generateModelContext(DataModelDto dataModelDto, Path endPath) throws IOException, TemplateException {
        Configuration freemarkerConfig = new Configuration(Configuration.VERSION_2_3_33);

        // Try to load template from classpath first
        freemarkerConfig.setClassForTemplateLoading(GenerateModelContextEnum.class, TEMPLATES_JAVA_PATH);

        Map<String, Object> templateData = new HashMap<>();
        templateData.put("dataModels", dataModelDto.getDataModels());

        Template template = loadTemplate(freemarkerConfig, "viewClassTypeEnum.ftl");

        Files.createDirectories(endPath);

        try (FileWriter writer = new FileWriter(endPath.resolve("ModelContext.java").toString())) {
            template.process(templateData, writer);
        }

        System.out.println("ModelContext.java generated at " + endPath.resolve("ModelContext.java"));
    }


    static Template loadTemplate(Configuration freemarkerConfig, String templateName) throws IOException {
        try {
            return freemarkerConfig.getTemplate(templateName);
        } catch (IOException e) {
            // If template not found in classpath, try to load from file system
            System.out.println("Template not found in classpath, trying file system...");
            Path templatePath = moduleDir().resolve("src/main/resources/templates");
            freemarkerConfig.setDirectoryForTemplateLoading(templatePath.toFile());
            return freemarkerConfig.getTemplate(templateName);
        }
    }

    /**
     * exec:java runs inside Maven's JVM, so relative paths resolve against the directory Maven was started from
     * (the repo root in a multi-module build). The pom passes the module directory as {@code models.basedir}.
     */
    private static Path moduleDir() {
        return Path.of(System.getProperty("models.basedir", "."));
    }

    static DataModelDto scanDtoClasses(String dtoPackage, String avroPackage) throws IOException, ClassNotFoundException {
        Reflections refl = new Reflections(dtoPackage);
        // Every DTO extends AbstractDescribedSObjectBase
        @SuppressWarnings("unchecked")
        Set<Class<?>> dtos = (Set) refl.getSubTypesOf(
                org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase.class);
        List<DataModel> list = new ArrayList<>();

        for (Class<?> dto : dtos) {
            String className = dto.getSimpleName();
            if (className.contains("QueryRecords")) {
                continue;
            }
            String fullDtoClassName = dto.getName();

            // Check if corresponding Avro class exists
            String avroClassName = avroPackage + "." + className;

            list.add(DataModel.builder().classNameUpper(className.toUpperCase())
                    .objectName(className)
                    .dtoName(fullDtoClassName)
                    .avroName(avroClassName)
                    .dtoClassType(fullDtoClassName + ".class")
                    .avroClassType(avroClassName + ".class")
                    .build());
        }

        return DataModelDto.builder().
                dataModels(list).
                build();
    }

    private GenerateModelContextEnum() {
    }
}

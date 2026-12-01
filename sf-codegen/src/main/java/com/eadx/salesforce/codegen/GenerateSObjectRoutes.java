package com.eadx.salesforce.codegen;

import com.eadx.context.ModelContext;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import lombok.Builder;
import lombok.Data;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Build-time code generator. Each module calls it (exec-maven-plugin, generate-sources) with its own
 * template directory, so a module only generates the classes it owns:
 *
 * <pre>
 *   args[0] = template directory   (e.g. ${project.basedir}/src/main/codegen)
 *   args[1] = java output dir      (e.g. ${project.build.directory}/generated-sources/sf-codegen)
 *   args[2] = other output dir     (e.g. ${project.build.directory}/generated-resources/sf-codegen)
 * </pre>
 *
 * The template directory holds the {@code .ftl} files and a {@value #MANIFEST} that registers each of them:
 *
 * <pre>
 *   # template = scope target path
 *   contextTemplate.ftl = PER_OBJECT JAVA com/eadx/salesforce/adapter/routes/context/{Obj}RouteBuilderContext.java
 * </pre>
 *
 * A template missing from the manifest, or a manifest entry without its template, fails the build instead of being
 * skipped silently. Any module, also one built outside this repository, can generate code this way.
 */
public final class GenerateSObjectRoutes {

    /** The file in the template directory that registers its templates. */
    public static final String MANIFEST = "templates.properties";

    enum Scope {
        /** One file per SObject; the template sees {@code dataModel} = one {@link DataModel}. */
        PER_OBJECT,
        /** One file for all SObjects; the template sees {@code dataModel} = {@link DataModelDto}. */
        AGGREGATE
    }

    enum Target { JAVA, OTHER }

    /**
     * @param path output path relative to the target dir. For PER_OBJECT templates, {@code {Obj}} is
     *             replaced with the SObject name.
     */
    record TemplateSpec(Scope scope, Target target, String path) {

        /** Parses {@code <scope> <target> <path>}. */
        static TemplateSpec parse(String template, String value) {
            String[] parts = value.trim().split("\\s+");
            if (parts.length != 3) {
                throw new IllegalStateException(MANIFEST + ": " + template
                        + " must be '<PER_OBJECT|AGGREGATE> <JAVA|OTHER> <path>', was '" + value + "'");
            }
            try {
                return new TemplateSpec(Scope.valueOf(parts[0]), Target.valueOf(parts[1]), parts[2]);
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException(MANIFEST + ": " + template + " has an unknown scope or target: '"
                        + value + "'", e);
            }
        }
    }

    private GenerateSObjectRoutes() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException(
                    "usage: GenerateSObjectRoutes <templateDir> <javaOutDir> <otherOutDir>");
        }
        generate(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]), models());
    }

    static DataModelDto models() {
        return new DataModelDto(Arrays.stream(ModelContext.values()).map(value ->
                        new DataModel(value.getSObjectName(),
                                toCamelCase(value.getSObjectName()),
                                value.getSObjectName().toUpperCase(),
                                value.getDtoName(),
                                value.getAvroName()))
                .toList());
    }

    static void generate(Path templateDir, Path javaOut, Path otherOut, DataModelDto models)
            throws IOException, TemplateException {
        Configuration freemarker = new Configuration(Configuration.VERSION_2_3_33);
        freemarker.setDirectoryForTemplateLoading(templateDir.toFile());

        List<String> templateFiles;
        try (var files = Files.list(templateDir)) {
            templateFiles = files.map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(".ftl"))
                    .sorted()
                    .toList();
        }
        if (templateFiles.isEmpty()) {
            throw new IllegalStateException("No .ftl templates in " + templateDir);
        }
        Map<String, TemplateSpec> specs = readManifest(templateDir);
        Set<String> withoutTemplate = new TreeSet<>(specs.keySet());
        templateFiles.forEach(withoutTemplate::remove);
        if (!withoutTemplate.isEmpty()) {
            throw new IllegalStateException(MANIFEST + " registers templates that do not exist: " + withoutTemplate);
        }

        for (String templateFile : templateFiles) {
            TemplateSpec spec = specs.get(templateFile);
            if (spec == null) {
                throw new IllegalStateException("Template " + templateFile + " is not registered in " + MANIFEST);
            }
            Template template = freemarker.getTemplate(templateFile);
            Path root = spec.target() == Target.JAVA ? javaOut : otherOut;
            if (spec.scope() == Scope.AGGREGATE) {
                write(template, Map.of("dataModel", models), root.resolve(spec.path()));
            } else {
                for (DataModel model : models.getDataModels()) {
                    Path out = root.resolve(spec.path().replace("{Obj}", model.getObjectName()));
                    write(template, Map.of("dataModel", model), out);
                }
            }
        }
    }

    /** The template specs of {@code templateDir}, by template file name. */
    static Map<String, TemplateSpec> readManifest(Path templateDir) throws IOException {
        Path manifest = templateDir.resolve(MANIFEST);
        if (!Files.isRegularFile(manifest)) {
            throw new IllegalStateException("No " + MANIFEST + " in " + templateDir);
        }
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(manifest)) {
            properties.load(reader);
        }
        Map<String, TemplateSpec> specs = new TreeMap<>();
        properties.stringPropertyNames()
                .forEach(name -> specs.put(name, TemplateSpec.parse(name, properties.getProperty(name))));
        return specs;
    }

    private static void write(Template template, Map<String, Object> data, Path out)
            throws IOException, TemplateException {
        Files.createDirectories(out.getParent());
        try (Writer writer = Files.newBufferedWriter(out)) {
            template.process(data, writer);
        }
        System.out.println("[sf-codegen] " + template.getName() + " -> " + out);
    }

    public static String toCamelCase(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        return input.substring(0, 1).toLowerCase() + input.substring(1);
    }

    @Data
    @Builder
    public static class DataModel {
        private String objectName;
        private String objectNameCamelCase;
        private String classNameUpper;
        private String dtoName;
        private String avroName;
    }

    @Data
    @Builder
    public static class DataModelDto {
        private List<DataModel> dataModels;
    }
}

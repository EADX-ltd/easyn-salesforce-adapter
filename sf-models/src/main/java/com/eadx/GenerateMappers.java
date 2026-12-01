package com.eadx;

import com.eadx.templates.dto.MapperTemplateDto;
import com.eadx.templates.dto.MappingFieldsDto;
import freemarker.template.Configuration;
import freemarker.template.Template;
import freemarker.template.TemplateException;
import lombok.extern.slf4j.Slf4j;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.AbstractQueryRecordsBase;
import org.reflections.Reflections;

import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
public class GenerateMappers {

    private static final Pattern ALLOWED = Pattern.compile("^[a-zA-Z0-9_]+$");

    private static final Set<String> BLACKLISTED_FIELDS = Set.of("DECODER", "serialVersionUID", "ENCODER",
            "Owner", "SBQQ__DefaultOpportunity__r", "LastModifiedBy", "CreatedBy", "RecordType");

    public static final String TEMPLATES_JAVA_PATH = "/templates";
    public static final Class<AbstractDescribedSObjectBase> ABSTRACT_DESCRIBED_S_OBJECT_BASE_CLASS = AbstractDescribedSObjectBase.class;
    public static final Class<AbstractQueryRecordsBase> ABSTRACT_QUERY_RECORDS_BASE_CLASS = AbstractQueryRecordsBase.class;

    public static void main(String[] args) throws Exception {
//          for testing purposes.
//        args = new String[3];
//        args[0] = "org.apache.camel.salesforce.dto";
//        args[1] = "com.eadx.avro.sf";
//        args[2] = "./target/generated-sources/generated-mappers/com/eadx/mappers";
//        log.info("Will create mapper between {} and {} located under {}", args[0], args[1], args[2]);
        String dtoPackage = args[0];
        String avroPackage = args[1];
        String endPath = args[2];
        generateMapper(dtoPackage, avroPackage, endPath);
//        normalizeAvroFieldName("Contract_Manufacturer__c");

    }

    static void generateMapper(String dtoPackage, String avroPackage, String destination) throws IOException, TemplateException {
        Configuration freemarkerConfig = new Configuration(Configuration.VERSION_2_3_33);
        freemarkerConfig.setClassForTemplateLoading(GenerateMappers.class, TEMPLATES_JAVA_PATH);

        Reflections refl = new Reflections(dtoPackage);
        // Every DTO extends AbstractDescribedSObjectBase
        @SuppressWarnings("unchecked")
        Set<Class<?>> dtos = (Set) refl.getSubTypesOf(
                org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase.class);
        MapperTemplateDto dto = null;

        for (Class<?> dtoClass : dtos) {
            String avroClassName =String.join(".",avroPackage , dtoClass.getSimpleName());
            Class<?> avroClass = null;
            try {
                avroClass = Class.forName(avroClassName);
            } catch (ClassNotFoundException e) {
                System.err.println("Warning: Avro class not found for DTO " + dtoClass.getName() + " expected at " + avroClassName);
                continue; // Skip if no Avro class found
            }


            Set<String> referenceTypeFieldNames = Arrays.stream(dtoClass.getDeclaredFields())
                    .filter(field -> (field.getType().equals(ABSTRACT_DESCRIBED_S_OBJECT_BASE_CLASS) ||
                            ABSTRACT_DESCRIBED_S_OBJECT_BASE_CLASS.equals(field.getType().getSuperclass()) ||
                            ABSTRACT_QUERY_RECORDS_BASE_CLASS.equals(field.getType().getSuperclass())))
                    .map(Field::getName)
                    .collect(Collectors.toSet());

            Set<String> fieldNamesInDto =
                    Arrays.stream(dtoClass.getDeclaredFields())
                            .map(Field::getName)
                            .filter(field -> !referenceTypeFieldNames.contains(field))
                            .filter(ALLOWED.asPredicate())
                            .collect(Collectors.toSet());

            Set<String> matchingFieldNames = Arrays.stream(avroClass.getDeclaredFields())
                    .parallel()
                    .map(Field::getName)
                    .filter(ALLOWED.asPredicate())
                    .filter(fieldNamesInDto::contains)
                    .filter(name -> !BLACKLISTED_FIELDS.contains(name))
                    .collect(Collectors.toSet());


            dto = MapperTemplateDto
                    .builder()
                    .dtoName(dtoClass.getSimpleName())
                    .dtoClassName(dtoClass.getName())
                    .avroClassName(avroClass.getName())
                    .mappingFields(matchingFieldNames
                            .stream()
                            .map(field -> MappingFieldsDto
                                    .builder()
                                    .dtoName(normalizeDtoFieldName(field))
                                    .avroName(normalizeAvroFieldName(field))
                                    .build())
                            .toList())
                    .referenceMappingFields(referenceTypeFieldNames
                            .stream()
                            .map(field -> MappingFieldsDto
                                    .builder()
                                    .dtoName(normalizeDtoFieldName(field))
                                    .avroName(normalizeAvroFieldName(field))
                                    .build())
                            .toList())
                    .build();


            Map<String, Object> dataModel = new HashMap<>();
            dataModel.put("mapperTemplateData", dto);
            Template template = freemarkerConfig.getTemplate("MapperTemplate.ftl");
            Path endPath = Path.of(destination);
            String mapperName = dtoClass.getSimpleName() + "Mapper.java";
            Files.createDirectories(endPath);
            try (FileWriter writer = new FileWriter(endPath.resolve(Path.of(mapperName)).toString())) {
                template.process(dataModel, writer);
            }
            log.info("Mapper {} written to {}", mapperName, endPath);
        }
    }

    static String normalizeAvroFieldName(String originalName) {
        if (originalName == null || originalName.isEmpty()) {
            return originalName;
        }

        String normalized = originalName;

        if (normalized.endsWith("__c")) {
            normalized = normalized.substring(0, normalized.length() - 3) + "C";
        }
        if (normalized.endsWith("__r")) {
            normalized = normalized.substring(0, normalized.length() - 3) + "R";
        }
        if (normalized.endsWith("__s")) {
            normalized = normalized.substring(0, normalized.length() - 3) + "S";
        }

//        normalized = normalized.replace("__", "");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            if (i + 2 < normalized.length()
                && normalized.charAt(i) == '_'
                && normalized.charAt(i + 1) == '_') {
                char next = normalized.charAt(i + 2);
                sb.append(Character.toUpperCase(next));
                i += 2; // skip "__" and the consumed char
            } else {
                sb.append(normalized.charAt(i));
            }
        }
        normalized = sb.toString();
        String[] split = normalized.split("_");
        if (split.length > 0) {
            normalized = Arrays.stream(split)
                    .filter(s -> !s.isEmpty()) // Filter out empty segments
                    .map(s -> Character.toUpperCase(s.charAt(0)) + s.substring(1))
                    .reduce("", (result, s) -> result + s);

        }


        return normalize(normalized);
    }

    static String normalizeDtoFieldName(String originalName) {
        if (originalName == null || originalName.isEmpty()) {
            return originalName;
        }

        String normalized = originalName;


        return normalize(normalized);
    }

    static String normalize(String normalized) {
        if (normalized.length() > 1 &&
                Character.isUpperCase(normalized.charAt(0)) &&
                !Character.isUpperCase(normalized.charAt(1))) {

            normalized = Character.toLowerCase(normalized.charAt(0)) + normalized.substring(1);
        } else if (normalized.length() == 1 && Character.isUpperCase(normalized.charAt(0))) {
            normalized = Character.toLowerCase(normalized.charAt(0)) + normalized.substring(1);
        }

        return normalized;
    }

    private GenerateMappers() {
    }
}

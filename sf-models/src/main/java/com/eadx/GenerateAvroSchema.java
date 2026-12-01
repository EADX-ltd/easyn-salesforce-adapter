package com.eadx;

import com.fasterxml.jackson.databind.BeanDescription;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationConfig;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.databind.ser.BeanPropertyWriter;
import com.fasterxml.jackson.databind.ser.BeanSerializerModifier;
import com.fasterxml.jackson.databind.ser.impl.SimpleBeanPropertyFilter;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.fasterxml.jackson.dataformat.avro.AvroMapper;
import com.fasterxml.jackson.dataformat.avro.AvroSchema;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.apache.avro.Schema;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.apache.camel.component.salesforce.api.dto.AbstractQueryRecordsBase;
import org.apache.camel.component.salesforce.api.dto.SObjectDescription;
import org.reflections.Reflections;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Generate Avro schemas from Camel Salesforce DTOs but:
 * - Keep only real SObject columns (filter out relationship wrappers)
 * - Ensure no dangling named-type references remain (avoid SchemaParseException)
 * <p>
 * Usage:
 * args[0] = base package to scan      (e.g. "org.apache.camel.salesforce.dto")
 * args[1] = output directory          (e.g. "${project.build.directory}/generated-avro")
 * args[2] = OPTIONAL describe dir     (folder with <SObject>.describe.json files)
 */
public final class GenerateAvroSchema {

    private static final String NEW_NS = "com.eadx.avro.sf";

    private static final List<String> OLD_PREFIXES = List.of(
            "org.apache.camel.salesforce.dto",
            "org.apache.camel.component.salesforce.api.dto"
    );

    private static final ObjectMapper M = new ObjectMapper();

    // Avro keys
    private static final String NAMESPACE = "namespace";
    private static final String TYPE = "type";
    private static final String NAME = "name";
    private static final String JAVA_CLASS = "java-class";
    private static final String LOGICALTYPE = "logicalType";
    private static final String FIELDS = "fields";
    private static final String DEFAULT = "default";

    public static void main(String[] args) throws IOException {
        args = withDefaults(args);

        if (args.length < 2) {
            throw new IllegalArgumentException("Need <basePackage> <outputDir> [describeDir]");
        }
        String basePackage = args[0];
        Path outputDir = Path.of(args[1]);
        Files.createDirectories(outputDir);

        // optional: SObject -> allowed field names, from describe JSONs
        Map<String, Set<String>> whitelists = Collections.emptyMap();
        if (args.length >= 3) {
            Path describeDir = Path.of(args[2]);
            if (Files.isDirectory(describeDir)) {
                whitelists = loadWhitelists(describeDir);
                System.out.printf("Loaded whitelists for %d SObjects%n", whitelists.size());
            } else {
                System.out.println("Describe dir not found or not a dir. Using heuristics only.");
            }
        } else {
            System.out.println("No describe dir provided. Using heuristics only.");
        }

        /* ---------- Configure AvroMapper ---------- */
        SimpleModule avroFixModule = new SimpleModule();

        // Strip relationship/wrapper fields and String[] fields before schema
        // traversal.  Relationship fields would cause the AvroMapper to descend
        // into nested SObjects, and String[] is unsupported by AvroMapper's
        // schema generator.  Both are handled in post-processing instead.
        avroFixModule.setSerializerModifier(new BeanSerializerModifier() {
            @Override
            public java.util.List<BeanPropertyWriter> changeProperties(
                    SerializationConfig config, BeanDescription beanDesc,
                    java.util.List<BeanPropertyWriter> props) {
                props.removeIf(p -> {
                    Class<?> raw = p.getType().getRawClass();
                    return AbstractDescribedSObjectBase.class.isAssignableFrom(raw)
                           || AbstractQueryRecordsBase.class.isAssignableFrom(raw)
                           || SObjectDescription.class.isAssignableFrom(raw)
                           || raw == String[].class;
                });
                return props;
            }
        });

        AvroMapper mapper = AvroMapper.builder()
                .addModule(new JavaTimeModule())
                .addModule(avroFixModule)
                .filterProvider(new SimpleFilterProvider()
                        .addFilter("fieldsToNull", SimpleBeanPropertyFilter.serializeAll())
                        .setFailOnUnknownId(false))
                .build();

        /* ---------- Find DTOs ---------- */
        Reflections refl = new Reflections(basePackage);
        @SuppressWarnings("unchecked")
        Set<Class<?>> dtos = (Set) refl.getSubTypesOf(
                org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase.class);

        if (dtos.isEmpty()) {
            System.out.println("No DTOs found under " + basePackage);
            return;
        }

        /* ---------- Generate .avsc per DTO ---------- */
        for (Class<?> dto : dtos) {
            // Collect String[] field names stripped by BeanSerializerModifier
            Set<String> stringArrayFieldNames = Arrays.stream(dto.getDeclaredFields())
                    .filter(f -> f.getType() == String[].class)
                    .map(Field::getName)
                    .collect(Collectors.toSet());

            // Collect LocalDate field names (similar to what you do for String[])
            Set<String> localDateFieldNames = Arrays.stream(dto.getDeclaredFields())
                    .filter(f -> f.getType() == LocalDate.class)
                    .map(Field::getName)
                    .collect(Collectors.toSet());

// Also check superclass fields
            Class<?> superClass = dto.getSuperclass();
            while (superClass != null) {
                Arrays.stream(superClass.getDeclaredFields())
                        .filter(f -> f.getType() == LocalDate.class)
                        .map(Field::getName)
                        .forEach(localDateFieldNames::add);
                superClass = superClass.getSuperclass();
            }
            String sObjName = dto.getSimpleName();
            AvroSchema avroSchema = mapper.schemaFor(dto);
            System.out.println("RAW: " + avroSchema.getAvroSchema().toString(true));
            Schema finalSchema = fixSchema(avroSchema.getAvroSchema(), whitelists.get(sObjName), stringArrayFieldNames, localDateFieldNames);

            Path file = outputDir.resolve(sObjName + ".avsc");
            Files.writeString(file, finalSchema.toString(true));
            System.out.println("✓  " + file.getFileName());
        }
    }

    /**
     * No arguments: the defaults for running it by hand from the module directory.
     */
    static String[] withDefaults(String[] args) {
        if (args.length == 0) {
            return new String[]{
                    "org.apache.camel.salesforce.dto",
                    "./target/generated-avro"
            };
        }
        return args;
    }

    /**
     * Full pipeline for a single DTO schema:
     * 1) parse -> JSON
     * 2) rewrite namespaces & logical types
     * 3) filter fields using whitelist or heuristics
     * 4) sanitize dangling references
     * 5) parse back -> Avro Schema
     */
    static Schema fixSchema(Schema src, Set<String> allowed, Set<String> stringArrayFieldNames, Set<String> localDateFieldNames) throws IOException {
        JsonNode root = M.readTree(src.toString());

        // 1. rewrite namespaces/ types / ZonedDateTime
        rewriteNamespacesAndTypes(root);

        // 2. drop non-column fields on the *root* record
        if (root.isObject() && "record".equals(root.path(TYPE).asText())) {
            dropNonColumns((ObjectNode) root, allowed);
        }

        // 3. re-inject String[] fields that were stripped from AvroMapper
        if (root.isObject() && root.has(FIELDS) && !stringArrayFieldNames.isEmpty()) {
            ArrayNode fields = (ArrayNode) root.get(FIELDS);
            for (String fieldName : stringArrayFieldNames) {
                if (allowed != null && !allowed.contains(fieldName)) {
                    continue; // the describe-file whitelist applies to String[] fields too
                }
                ObjectNode field = M.createObjectNode();
                field.put(NAME, fieldName);
                ArrayNode unionType = M.createArrayNode();
                unionType.add("null");
                ObjectNode arrayType = M.createObjectNode();
                arrayType.put(TYPE, "array");
                arrayType.put("items", "string");
                unionType.add(arrayType);
                field.set(TYPE, unionType);
                field.put(DEFAULT, (String) null);
                fields.add(field);
            }
        }
        // NEW: fix LocalDate fields by name
        if (root.isObject() && root.has(FIELDS)) {
            rewriteLocalDateFields((ArrayNode) root.get(FIELDS), localDateFieldNames);
        }
        addDefaultNullToNullableFields(root);
        // 4. sanitize undefined named references (remove or fallback)
        sanitizeDanglingReferences(root);

        // 5. parse back to Avro
        return new Schema.Parser().parse(M.writeValueAsString(root));
    }

    /* ============================================================
       PASS 1: namespace rewrite & ZonedDateTime logical type fix
       ============================================================ */
    static void rewriteNamespacesAndTypes(JsonNode node) {
        if (node == null) return;

        if (node.isObject()) {
            ObjectNode o = (ObjectNode) node;

            if (o.has(NAMESPACE)) {
                o.put(NAMESPACE, mapNs(o.path(NAMESPACE).asText()));
            }

            JsonNode typeNode = o.get(TYPE);
            if (typeNode != null && typeNode.isTextual()) {
                o.put(TYPE, mapNs(typeNode.asText()));
            }

            if (ZonedDateTime.class.getCanonicalName().equals(o.path(JAVA_CLASS).asText())) {
                o.remove(JAVA_CLASS);
                o.put(TYPE, "long");
                o.put(LOGICALTYPE, "timestamp-millis");
            }
            // FIX: Handle LocalDate — covers BOTH cases:
            // Case 1: node has java-class = "java.time.LocalDate" directly
            // Case 2: node is array type with java-class on the array node
            if (LocalDate.class.getCanonicalName().equals(o.path(JAVA_CLASS).asText())) {
                o.remove(JAVA_CLASS);
                // Remove array-related fields if present
                o.remove("items");
                o.remove("java-element-class");
                o.put(TYPE, "int");
                o.put(LOGICALTYPE, "date");
                return; // Don't recurse — node is fully rewritten
            }

            Iterator<String> it = o.fieldNames();
            while (it.hasNext()) {
                String f = it.next();
                rewriteNamespacesAndTypes(o.get(f));
            }
        } else if (node.isArray()) {
            ArrayNode arr = (ArrayNode) node;
            for (int i = 0; i < arr.size(); i++) {
                JsonNode el = arr.get(i);
                if (el.isTextual()) {
                    String mapped = mapNs(el.asText());
                    if (!mapped.equals(el.asText())) {
                        arr.set(i, TextNode.valueOf(mapped));
                        continue;
                    }
                }
                rewriteNamespacesAndTypes(el);
            }
        }
    }

    /* New: Add default: null to nullable fields */
    static void addDefaultNullToNullableFields(JsonNode node) {
        if (node == null) return;
        if (node.isObject()) {
            ObjectNode o = (ObjectNode) node;
            if (o.has(FIELDS)) {
                ArrayNode fields = (ArrayNode) o.get(FIELDS);
                for (JsonNode f : fields) {
                    ObjectNode field = (ObjectNode) f;
                    JsonNode typeNode = field.get(TYPE);
                    if (typeNode != null && typeNode.isArray()) {
                        // Check if union contains "null"
                        boolean hasNull = false;
                        for (JsonNode t : typeNode) {
                            if ("null".equals(t.asText())) {
                                hasNull = true;
                                break;
                            }
                        }
                        if (hasNull && !field.has(DEFAULT)) {
                            field.put(DEFAULT, (String) null); // Set default: null
                        }
                    }
                }
            }
            o.fields().forEachRemaining(e -> addDefaultNullToNullableFields(e.getValue()));
        } else if (node.isArray()) {
            for (JsonNode n : node) {
                addDefaultNullToNullableFields(n);
            }
        }
    }

    static String mapNs(String fqcnOrNs) {
        for (String old : OLD_PREFIXES) {
            if (fqcnOrNs.startsWith(old)) {
                return NEW_NS + fqcnOrNs.substring(old.length());
            }
        }
        return fqcnOrNs;
    }

    /* ============================================================
       PASS 2: Filter out non-column fields
       ============================================================ */
    /**
     * With a describe-file whitelist, keeps only the whitelisted fields. Without one, keeps every field:
     * relationship and describe fields never reach the schema (the {@code BeanSerializerModifier} in {@link #main}
     * removes them).
     */
    static void dropNonColumns(ObjectNode record, Set<String> whitelist) {
        ArrayNode fields = (ArrayNode) record.get(FIELDS);
        if (fields == null || whitelist == null) return;

        ArrayNode kept = M.createArrayNode();
        for (JsonNode f : fields) {
            if (whitelist.contains(f.path(NAME).asText())) {
                kept.add(f);
            }
        }
        record.set(FIELDS, kept);
    }

    static String fullName(ObjectNode rec) {
        String name = rec.path(NAME).asText();
        String ns = rec.path(NAMESPACE).asText("");
        if (name.contains(".")) return name;
        return ns.isEmpty() ? name : ns + "." + name;
    }

    /* ============================================================
       PASS 3: sanitize dangling references
       ============================================================ */
    static void sanitizeDanglingReferences(JsonNode root) {
        // Build set of all record names defined in this JSON
        Set<String> defined = new HashSet<>();
        collectDefinedNames(root, defined);

        // Walk again and drop or replace bad refs
        removeUndefinedRefs(root, defined);
    }

    static void collectDefinedNames(JsonNode node, Set<String> out) {
        if (node == null) return;
        if (node.isObject()) {
            ObjectNode o = (ObjectNode) node;
            if ("record".equals(o.path(TYPE).asText()) && o.has(NAME)) {
                out.add(fullName(o));
            }
            o.fields().forEachRemaining(e -> collectDefinedNames(e.getValue(), out));
        } else if (node.isArray()) {
            for (JsonNode n : node) collectDefinedNames(n, out);
        }
    }

    /**
     * For any field whose "type" is a named record NOT in "defined", we drop that field
     * (or we could replace it with "string" if you prefer).
     */
    static void removeUndefinedRefs(JsonNode node, Set<String> defined) {
        if (node == null) return;

        if (node.isObject()) {
            ObjectNode o = (ObjectNode) node;

            if (o.has(FIELDS)) {
                ArrayNode fields = (ArrayNode) o.get(FIELDS);
                ArrayNode kept = M.createArrayNode();
                for (JsonNode f : fields) {
                    ObjectNode field = (ObjectNode) f;
                    if (fieldTypeIsUndefined(field.get(TYPE), defined)) {
                        // drop field entirely
                        continue;
                    }
                    // also purge undefined names inside unions, etc.
                    fixTypeNode(field.get(TYPE), defined);
                    kept.add(field);
                }
                o.set(FIELDS, kept);
            }

            // recurse
            o.fields().forEachRemaining(e -> removeUndefinedRefs(e.getValue(), defined));

        } else if (node.isArray()) {
            ArrayNode arr = (ArrayNode) node;
            for (int i = 0; i < arr.size(); i++) {
                JsonNode n = arr.get(i);
                removeUndefinedRefs(n, defined);
            }
        }
    }

    /**
     * True if the given "type" node references a named record we don't define.
     */
    static boolean fieldTypeIsUndefined(JsonNode typeNode, Set<String> defined) {
        if (typeNode == null) return false;

        if (typeNode.isTextual()) {
            String t = typeNode.asText();
            return isNamed(t) && !defined.contains(t);
        } else if (typeNode.isObject()) {
            // could be "record", "array", etc. If it's record, it IS defined inline → safe
            if ("array".equals(typeNode.path(TYPE).asText())) {
                return fieldTypeIsUndefined(typeNode.get("items"), defined);
            }
            return false;
        } else if (typeNode.isArray()) {
            // union: if *all* non-null branches are undefined OR at least one? We'll remove undefined branches separately.
            for (JsonNode n : typeNode) {
                if (fieldTypeIsUndefined(n, defined)) return true;
            }
        }
        return false;
    }

    /**
     * Purge undefined refs inside complex type nodes (unions/arrays)
     */
    static void fixTypeNode(JsonNode typeNode, Set<String> defined) {
        if (typeNode == null) return;

        if (typeNode.isArray()) {
            ArrayNode arr = (ArrayNode) typeNode;
            ArrayNode cleaned = M.createArrayNode();
            for (JsonNode n : arr) {
                if (n.isTextual()) {
                    if (isNamed(n.asText()) && !defined.contains(n.asText())) {
                        // skip this branch
                        continue;
                    }
                } else if (n.isObject()) {
                    if ("array".equals(n.path(TYPE).asText())) {
                        // check items
                        JsonNode items = n.get("items");
                        if (items != null && items.isTextual() && isNamed(items.asText()) && !defined.contains(items.asText())) {
                            // drop this entire union member
                            continue;
                        }
                    }
                }
                cleaned.add(n);
            }
            // If we removed all branches but null → you can decide to leave "null" or drop field. We'll leave as-is.
            arr.removeAll();
            arr.addAll(cleaned);
        } else if (typeNode.isObject() && "array".equals(typeNode.path(TYPE).asText())) {
            // recurse items
            fixTypeNode(typeNode.get("items"), defined);
        }
    }

    static boolean isNamed(String t) {
        // crude check: treat anything with '.' as named (FQN) and anything capitalized as named
        return t.contains(".") || Character.isUpperCase(t.charAt(0));
    }

    /* ============================================================
       Whitelist loader (optional)
       ============================================================ */
    static Map<String, Set<String>> loadWhitelists(Path dir) throws IOException {
        Map<String, Set<String>> map = new HashMap<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.describe.json")) {
            for (Path p : ds) {
                String fn = p.getFileName().toString(); // Account.describe.json
                int idx = fn.indexOf('.');
                if (idx <= 0) continue;
                String sObj = fn.substring(0, idx);
                JsonNode root = M.readTree(Files.readString(p));
                JsonNode fields = root.path("fields"); // MissingNode, never null, when absent
                if (!fields.isArray()) continue;
                Set<String> names = new HashSet<>();
                for (JsonNode f : fields) {
                    String n = f.path("name").asText(null);
                    if (n != null) names.add(n);
                }
                map.put(sObj, names);
            }
        }
        return map;
    }

    static void rewriteLocalDateFields(ArrayNode fields, Set<String> localDateFieldNames) {
        for (JsonNode f : fields) {
            ObjectNode field = (ObjectNode) f;
            String fieldName = field.path(NAME).asText();

            if (!localDateFieldNames.contains(fieldName)) continue;

            JsonNode typeNode = field.get(TYPE);

            if (typeNode == null) continue;

            // Case 1: direct array → {"type":"array","items":"int"}
            // Replace with {"type":"int","logicalType":"date"}
            if (typeNode.isObject() && "array".equals(typeNode.path(TYPE).asText())) {
                field.set(TYPE, buildDateType());
            }

            // Case 2: union → ["null", {"type":"array","items":"int"}]
            // Replace with ["null", {"type":"int","logicalType":"date"}]
            else if (typeNode.isArray()) {
                ArrayNode union = (ArrayNode) typeNode;
                for (int i = 0; i < union.size(); i++) {
                    JsonNode member = union.get(i);
                    if (member.isObject() && "array".equals(member.path(TYPE).asText())) {
                        union.set(i, buildDateType());
                    }
                }
            }
        }
    }

    static ObjectNode buildDateType() {
        ObjectNode dateType = M.createObjectNode();
        dateType.put(TYPE, "int");
        dateType.put(LOGICALTYPE, "date");
        return dateType;
    }

    private GenerateAvroSchema() {
    }
}
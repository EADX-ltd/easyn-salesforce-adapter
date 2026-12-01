package com.eadx;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Copies the DTOs that camel-salesforce-maven-plugin generated from a live org into the committed snapshot
 * ({@code src/snapshot/java}), which builds without Salesforce credentials use instead. The org's instance host in
 * the describe URLs is replaced by {@value #NEUTRAL_HOST}, so the snapshot does not name the org it came from.
 *
 * <p>Arguments: the generated sources directory, the snapshot directory. Java files in the snapshot that were not
 * generated again (an SObject removed from {@code salesforce.objects}) are deleted.
 */
public final class UpdateDtoSnapshot {

    static final String NEUTRAL_HOST = "https://example.my.salesforce.com";
    private static final Pattern INSTANCE_HOST = Pattern.compile("https://[A-Za-z0-9.-]+\\.salesforce\\.com");

    private UpdateDtoSnapshot() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: UpdateDtoSnapshot <generated sources dir> <snapshot dir>");
        }
        update(Path.of(args[0]), Path.of(args[1]));
    }

    static void update(Path generated, Path snapshot) throws IOException {
        if (!Files.isDirectory(generated)) {
            throw new IllegalArgumentException("No generated DTOs in " + generated);
        }
        deleteJavaFiles(snapshot);
        for (Path source : javaFiles(generated)) {
            Path target = snapshot.resolve(generated.relativize(source).toString());
            Files.createDirectories(target.getParent());
            Files.writeString(target, neutralize(Files.readString(source, StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        }
    }

    static String neutralize(String source) {
        return INSTANCE_HOST.matcher(source).replaceAll(NEUTRAL_HOST);
    }

    private static void deleteJavaFiles(Path dir) throws IOException {
        if (Files.isDirectory(dir)) {
            for (Path file : javaFiles(dir)) {
                Files.delete(file);
            }
        }
    }

    private static List<Path> javaFiles(Path dir) throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(f -> f.toString().endsWith(".java")).sorted().toList();
        }
    }
}

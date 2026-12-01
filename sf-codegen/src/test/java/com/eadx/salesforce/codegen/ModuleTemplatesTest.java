package com.eadx.salesforce.codegen;

import com.eadx.salesforce.codegen.GenerateSObjectRoutes.DataModel;
import com.eadx.salesforce.codegen.GenerateSObjectRoutes.DataModelDto;
import com.eadx.salesforce.codegen.GenerateSObjectRoutes.Scope;
import com.eadx.salesforce.codegen.GenerateSObjectRoutes.Target;
import com.eadx.salesforce.codegen.GenerateSObjectRoutes.TemplateSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Checks the real templates of every module in this repo that generates code (every {@code src/main/codegen}
 * directory): each renders with the real SObject list and writes what its manifest says. The repo root is found
 * relative to this module's directory (Maven's {@code basedir}).
 */
class ModuleTemplatesTest {

    @TempDir
    Path javaOut;
    @TempDir
    Path otherOut;

    static List<Path> templateDirs() throws IOException {
        Path repoRoot = Path.of(System.getProperty("basedir", ".")).toAbsolutePath().normalize().getParent();
        Path codegen = Path.of("src", "main", "codegen");
        try (Stream<Path> dirs = Files.find(repoRoot, 5, (path, attrs) -> attrs.isDirectory()
                && path.endsWith(codegen)
                && !repoRoot.relativize(path).toString().contains("target"))) {
            return dirs.sorted().toList();
        }
    }

    @Test
    void theModulesThatGenerateCodeAreFound() throws IOException {
        assertThat(templateDirs())
                .extracting(dir -> dir.getParent().getParent().getParent().getFileName().toString())
                .contains("sf-adapter", "sf-kafka");
    }

    @ParameterizedTest
    @MethodSource("templateDirs")
    void moduleTemplatesRenderForEverySObject(Path dir) throws Exception {
        DataModelDto models = GenerateSObjectRoutes.models();

        GenerateSObjectRoutes.generate(dir, javaOut, otherOut, models);

        for (TemplateSpec spec : GenerateSObjectRoutes.readManifest(dir).values()) {
            Path root = spec.target() == Target.JAVA ? javaOut : otherOut;
            List<String> paths = spec.scope() == Scope.AGGREGATE ? List.of(spec.path())
                    : models.getDataModels().stream().map(DataModel::getObjectName)
                            .map(name -> spec.path().replace("{Obj}", name)).toList();
            paths.forEach(path -> assertThat(root.resolve(path)).isNotEmptyFile());
        }
    }

    @ParameterizedTest
    @MethodSource("templateDirs")
    void everyJavaTemplateWritesBelowTheGeneratedPackage(Path dir) throws IOException {
        GenerateSObjectRoutes.readManifest(dir).values().stream()
                .filter(spec -> spec.target() == Target.JAVA)
                .forEach(spec -> assertThat(spec.path()).startsWith("com/eadx/salesforce/").endsWith(".java"));
    }
}

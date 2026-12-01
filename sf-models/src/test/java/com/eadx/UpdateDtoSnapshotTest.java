package com.eadx;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** {@link UpdateDtoSnapshot}: refreshes the committed DTO snapshot from freshly generated DTOs. */
class UpdateDtoSnapshotTest {

    private static final String PACKAGE = "org/apache/camel/salesforce/dto/";

    @TempDir
    Path generated;

    @TempDir
    Path snapshot;

    @Test
    void copiesTheDtosAndReplacesTheInstanceHost() throws Exception {
        write(generated, PACKAGE + "Account.java",
                "url(\"https://acme-dev-ed.develop.my.salesforce.com/{ID}/e\"); login(\"https://login.salesforce.com\");");

        UpdateDtoSnapshot.main(new String[]{generated.toString(), snapshot.toString()});

        assertThat(Files.readString(snapshot.resolve(PACKAGE + "Account.java"))).isEqualTo(
                "url(\"https://example.my.salesforce.com/{ID}/e\"); login(\"https://example.my.salesforce.com\");");
    }

    @Test
    void deletesSnapshotDtosThatWereNotGeneratedAgainButKeepsOtherFiles() throws Exception {
        write(generated, PACKAGE + "Account.java", "class Account {}");
        write(snapshot, PACKAGE + "Removed.java", "class Removed {}");
        write(snapshot, "README.md", "kept");

        UpdateDtoSnapshot.update(generated, snapshot);

        assertThat(snapshot.resolve(PACKAGE + "Removed.java")).doesNotExist();
        assertThat(snapshot.resolve(PACKAGE + "Account.java")).hasContent("class Account {}");
        assertThat(snapshot.resolve("README.md")).hasContent("kept");
    }

    @Test
    void createsAMissingSnapshotDirectory() throws Exception {
        write(generated, PACKAGE + "Event.java", "class Event {}");
        Path missing = snapshot.resolve("new");

        UpdateDtoSnapshot.update(generated, missing);

        assertThat(missing.resolve(PACKAGE + "Event.java")).hasContent("class Event {}");
    }

    @Test
    void rejectsAMissingGeneratedDirectory() {
        Path missing = generated.resolve("missing");

        assertThatThrownBy(() -> UpdateDtoSnapshot.update(missing, snapshot))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No generated DTOs in " + missing);
    }

    @Test
    void rejectsWrongArguments() {
        assertThatThrownBy(() -> UpdateDtoSnapshot.main(new String[]{"only-one"}))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("Usage:");
    }

    private static void write(Path root, String relative, String content) throws Exception {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}

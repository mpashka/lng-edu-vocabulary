package org.mpashka.vocabulary.importer.dump;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DumpDirectoryTest {

    /** sha256 строки «abc» — пример из FIPS 180-2. */
    private static final String SHA256_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    @TempDir
    Path directory;

    @Test
    void latestVersionIsTheHighestUncompressedFullDump() throws IOException {
        DumpDirectory dumps = new DumpDirectory(directory);
        Files.writeString(dumps.fullFile(2), "");
        Files.writeString(dumps.fullFile(10), "");
        Files.writeString(directory.resolve("dict-0011.sqlite.part"), "");
        Files.writeString(directory.resolve("dict-0012.sqlite.gz"), "");

        assertThat(dumps.findLatestVersion()).hasValue(10);
    }

    @Test
    void emptyDirectoryHasNoVersion() throws IOException {
        assertThat(new DumpDirectory(directory).findLatestVersion()).isEmpty();
    }

    @Test
    void compressKeepsContent() throws IOException {
        DumpDirectory dumps = new DumpDirectory(directory);
        Files.writeString(dumps.fullFile(1), "словарь");

        Path compressed = dumps.compress(dumps.fullFile(1));

        assertThat(compressed.getFileName()).hasToString("dict-0001.sqlite.gz");
        try (InputStream in = new GZIPInputStream(Files.newInputStream(compressed))) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("словарь");
        }
    }

    @Test
    void manifestDescribesLatestFullDumpAndPatchesUpToIt() throws IOException {
        Files.writeString(directory.resolve("dict-0003.sqlite.gz"), "abc");
        Files.writeString(directory.resolve("dict-0003.sqlite"), "несжатая не раздаётся");
        Files.writeString(directory.resolve("patch-0001-0002.sqlite.gz"), "ab");
        Files.writeString(directory.resolve("patch-0002-0003.sqlite.gz"), "abc");

        String manifest = new DumpDirectory(directory).computeManifest();

        assertThat(manifest).isEqualTo("""
                {
                  "schemaVersion": 1,
                  "full": {"version": 3, "file": "dict-0003.sqlite.gz", "size": 3, "sha256": "%1$s"},
                  "patches": [
                    {"from": 1, "to": 2, "file": "patch-0001-0002.sqlite.gz", "size": 2, "sha256": "%2$s"},
                    {"from": 2, "to": 3, "file": "patch-0002-0003.sqlite.gz", "size": 3, "sha256": "%1$s"}
                  ]
                }
                """.formatted(SHA256_ABC,
                "fb8e20fc2e4c3f248c60c39bd652f3c1347298bb977b8b4d5903b85055620603"));
    }

    @Test
    void manifestWithoutPatchesHasEmptyList() throws IOException {
        Files.writeString(directory.resolve("dict-0001.sqlite.gz"), "abc");

        assertThat(new DumpDirectory(directory).computeManifest()).contains("\"patches\": []");
    }

    @Test
    void manifestWithoutFullDumpNamesTheFix() {
        assertThatThrownBy(() -> new DumpDirectory(directory).computeManifest())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(":importer:dumpSqlite");
    }

    @Test
    void removesOnlyOlderFullDumps() throws IOException {
        DumpDirectory dumps = new DumpDirectory(directory);
        for (String name : new String[]{"dict-0001.sqlite", "dict-0001.sqlite.gz", "dict-0002.sqlite",
                "dict-0002.sqlite.gz", "patch-0001-0002.sqlite.gz"}) {
            Files.writeString(directory.resolve(name), "");
        }

        dumps.removeFullDumpsBefore(2);

        try (var files = Files.list(directory)) {
            assertThat(files.map(file -> file.getFileName().toString()))
                    .containsExactlyInAnyOrder("dict-0002.sqlite", "dict-0002.sqlite.gz",
                            "patch-0001-0002.sqlite.gz");
        }
    }
}

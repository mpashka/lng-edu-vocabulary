package org.mpashka.vocabulary.importer.dump;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

/**
 * Каталог выгрузок: несжатые полные выгрузки — для расчёта следующей разницы, сжатые
 * файлы и {@code manifest.json} — для раздачи телефонам.
 */
final class DumpDirectory {

    static final String MANIFEST = "manifest.json";
    private static final String COMPRESSED = ".gz";

    private static final Pattern FULL = Pattern.compile("dict-(\\d+)\\.sqlite");
    private static final Pattern PATCH = Pattern.compile("patch-(\\d+)-(\\d+)\\.sqlite");

    private record PublishedFile(int fromVersion, int toVersion, Path file) {
    }

    private final Path directory;

    DumpDirectory(Path directory) {
        this.directory = directory;
    }

    Path fullFile(int version) {
        return directory.resolve("dict-%04d.sqlite".formatted(version));
    }

    Path patchFile(int fromVersion, int toVersion) {
        return directory.resolve("patch-%04d-%04d.sqlite".formatted(fromVersion, toVersion));
    }

    /** Номер последней несжатой полной выгрузки; пусто — выгрузок ещё не было. */
    OptionalInt findLatestVersion() throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> FULL.matcher(file.getFileName().toString()))
                    .filter(Matcher::matches)
                    .mapToInt(matcher -> Integer.parseInt(matcher.group(1)))
                    .max();
        }
    }

    /** Сжимает файл для раздачи; несжатый остаётся на месте. */
    Path compress(Path file) throws IOException {
        Path compressed = compressedOf(file);
        Path partial = compressed.resolveSibling(compressed.getFileName() + ".part");
        try (InputStream in = Files.newInputStream(file);
             OutputStream out = new GZIPOutputStream(Files.newOutputStream(partial)) {
                 {
                     def.setLevel(Deflater.BEST_COMPRESSION);
                 }
             }) {
            in.transferTo(out);
        }
        Files.move(partial, compressed, StandardCopyOption.ATOMIC_MOVE);
        return compressed;
    }

    static Path compressedOf(Path file) {
        return file.resolveSibling(file.getFileName() + COMPRESSED);
    }

    /** Полные выгрузки старше {@code version} не нужны ни телефону, ни расчёту разницы. */
    void removeFullDumpsBefore(int version) throws IOException {
        for (PublishedFile full : list(FULL, false)) {
            if (full.toVersion() < version) {
                Files.deleteIfExists(full.file());
                Files.deleteIfExists(compressedOf(full.file()));
            }
        }
    }

    void writeManifest() throws IOException {
        Path partial = directory.resolve(MANIFEST + ".part");
        Files.writeString(partial, computeManifest());
        Files.move(partial, directory.resolve(MANIFEST), StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * Описание выгрузок строится обходом сжатых файлов каталога, а не ведётся отдельно:
     * рассинхронизироваться ему не с чем.
     */
    String computeManifest() throws IOException {
        PublishedFile full = list(FULL, true).stream()
                .max(Comparator.comparingInt(PublishedFile::toVersion))
                .orElseThrow(() -> new IllegalStateException("В " + directory
                        + " нет ни одной сжатой полной выгрузки — сначала :importer:dumpSqlite"));
        List<String> patches = new ArrayList<>();
        for (PublishedFile patch : list(PATCH, true)) {
            if (patch.toVersion() <= full.toVersion()) {
                patches.add("    {\"from\": %d, \"to\": %d, %s}".formatted(
                        patch.fromVersion(), patch.toVersion(), describe(patch.file())));
            }
        }
        return """
                {
                  "schemaVersion": %d,
                  "full": {"version": %d, %s},
                  "patches": [%s]
                }
                """.formatted(DictionaryDump.SCHEMA_VERSION, full.toVersion(), describe(full.file()),
                patches.isEmpty() ? "" : "\n" + String.join(",\n", patches) + "\n  ");
    }

    private String describe(Path file) throws IOException {
        return "\"file\": \"%s\", \"size\": %d, \"sha256\": \"%s\"".formatted(
                file.getFileName(), Files.size(file), sha256(file));
    }

    /** Файлы по образцу имени, отсортированные по версиям. */
    private List<PublishedFile> list(Pattern pattern, boolean compressed) throws IOException {
        String suffix = compressed ? COMPRESSED : "";
        try (Stream<Path> files = Files.list(directory)) {
            return files.map(file -> toPublishedFile(pattern, suffix, file))
                    .flatMap(Optional::stream)
                    .sorted(Comparator.comparingInt(PublishedFile::fromVersion)
                            .thenComparingInt(PublishedFile::toVersion))
                    .toList();
        }
    }

    private static Optional<PublishedFile> toPublishedFile(Pattern pattern, String suffix, Path file) {
        String name = file.getFileName().toString();
        if (!name.endsWith(suffix)) {
            return Optional.empty();
        }
        Matcher matcher = pattern.matcher(name.substring(0, name.length() - suffix.length()));
        if (!matcher.matches()) {
            return Optional.empty();
        }
        // У полной выгрузки одна версия, у разницы — две: «от» и «к».
        int first = Integer.parseInt(matcher.group(1));
        int last = Integer.parseInt(matcher.group(matcher.groupCount()));
        return Optional.of(new PublishedFile(first, last, file));
    }

    private static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("В JDK нет SHA-256", e);
        }
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}

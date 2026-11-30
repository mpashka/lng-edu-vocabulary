package org.mpashka.vocabulary.importer.dump;

import org.mpashka.vocabulary.importer.TargetDatabase;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Собирает следующую версию выгрузки, разницу с прошлой и описание выгрузок.
 *
 * <p>Аргументы: каталог выгрузок (по умолчанию {@code .data/android-dump}), строка
 * подключения к Postgres (по умолчанию из {@code secrets.properties}).
 */
public final class BuildDump {

    private static final String DEFAULT_DIRECTORY = ".data/android-dump";

    private BuildDump() {
    }

    public static void main(String[] args) throws SQLException, IOException {
        Path directory = Path.of(args.length > 0 ? args[0] : DEFAULT_DIRECTORY).toAbsolutePath();
        String pgUrl = args.length > 1 ? args[1] : null;
        Files.createDirectories(directory);
        DumpDirectory dumps = new DumpDirectory(directory);

        OptionalInt previous = dumps.findLatestVersion();
        int version = previous.orElse(0) + 1;
        Path full = dumps.fullFile(version);
        Map<String, Integer> rows;
        try (Connection postgres = TargetDatabase.connect(pgUrl)) {
            rows = DumpBuilder.build(postgres, full, version);
        }
        System.out.printf("Выгрузка %d: %s, %s, строк %s%n", version, full.getFileName(),
                megabytes(full), rows);

        Path fullCompressed = dumps.compress(full);
        System.out.printf("Сжатая: %s, %s%n", fullCompressed.getFileName(), megabytes(fullCompressed));
        if (previous.isPresent() && !publishPatch(dumps, previous.getAsInt(), version, fullCompressed)) {
            Files.delete(full);
            Files.delete(fullCompressed);
            System.out.printf("С версии %d словарь не менялся — новая версия не выпускается%n",
                    previous.getAsInt());
            return;
        }
        dumps.removeFullDumpsBefore(version);
        dumps.writeManifest();
        System.out.printf("Описание выгрузок: %s%n", directory.resolve(DumpDirectory.MANIFEST));
    }

    /** @return false — разницы нет, версия {@code version} совпадает с {@code base} */
    private static boolean publishPatch(DumpDirectory dumps, int base, int version, Path fullCompressed)
            throws SQLException, IOException {
        Path baseFile = dumps.fullFile(base);
        String baseSchema = DictionaryDump.readMeta(baseFile).get(DictionaryDump.META_SCHEMA_VERSION);
        if (!String.valueOf(DictionaryDump.SCHEMA_VERSION).equals(baseSchema)) {
            System.out.printf("Схема сменилась (%s → %d): разница с версией %d не считается, "
                    + "телефоны скачают выгрузку целиком%n", baseSchema, DictionaryDump.SCHEMA_VERSION, base);
            return true;
        }
        Path patch = dumps.patchFile(base, version);
        DumpPatch.Summary summary = DumpPatch.create(baseFile, dumps.fullFile(version), patch);
        if (summary.isEmpty()) {
            Files.delete(patch);
            return false;
        }
        Path patchCompressed = dumps.compress(patch);
        Files.delete(patch);
        System.out.printf("Разница %d → %d: %s, %s; строк изменено %d, удалено %d%n", base, version,
                patchCompressed.getFileName(), megabytes(patchCompressed),
                summary.changedRows(), summary.deletedRows());
        // Разница опирается на id из Postgres; повторный :importer:migrate перенумерует всё,
        // и такую разницу дешевле заменить полной выгрузкой.
        if (Files.size(patchCompressed) * 2 > Files.size(fullCompressed)) {
            Files.delete(patchCompressed);
            System.out.printf("Разница больше половины полной выгрузки — не публикуется, телефоны "
                    + "скачают выгрузку целиком. Если это не ожидалось — не перенумерованы ли id "
                    + "повторным :importer:migrate?%n");
        }
        return true;
    }

    private static String megabytes(Path file) throws IOException {
        return "%.1f МБ".formatted(Files.size(file) / 1024.0 / 1024.0);
    }
}

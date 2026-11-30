package org.mpashka.vocabulary.importer.dump;

/**
 * Решения о выпуске версии выгрузки: годится ли прошлая версия основанием для разницы и стоит ли
 * разницу публиковать.
 *
 * <p>Вынесено из {@link BuildDump}, потому что там эти решения проверяются только прогоном на
 * живом Postgres, а ошибка в них видна лишь на телефоне.
 *
 * @tag:dump
 */
final class DumpRelease {

    private DumpRelease() {
    }

    /**
     * @param baseSchemaVersion {@code schema_version} из {@code meta} прошлой выгрузки,
     *                          {@code null} — выгрузка без {@code meta}
     */
    static boolean isBaseSchemaCurrent(String baseSchemaVersion) {
        return String.valueOf(DictionaryDump.SCHEMA_VERSION).equals(baseSchemaVersion);
    }

    /**
     * Разница опирается на {@code id} из Postgres; повторный {@code :importer:migrate}
     * перенумерует всё, и такую разницу дешевле заменить полной выгрузкой.
     *
     * @param patchSize размер сжатой разницы, байты
     * @param fullSize  размер сжатой полной выгрузки, байты
     */
    static boolean isPatchWorthPublishing(long patchSize, long fullSize) {
        return patchSize * 2 <= fullSize;
    }
}

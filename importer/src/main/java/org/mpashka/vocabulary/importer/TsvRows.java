package org.mpashka.vocabulary.importer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Строки выверенного файла в git: столбцы через табуляцию, {@code #} — комментарий. Такие
 * файлы правит человек или агент, поэтому битая строка останавливает прогон с указанием файла,
 * номера строки и того, что именно не так.
 */
// @tag:hjp @tag:lesson-findings
final class TsvRows {

    private TsvRows() {
    }

    static List<Row> read(String name, Reader source, int columns) throws IOException {
        List<Row> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(source)) {
            String line;
            int number = 0;
            while ((line = reader.readLine()) != null) {
                number++;
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                String[] values = line.split("\t", -1);
                if (values.length < columns) {
                    throw new IllegalStateException("%s, строка %d: столбцов через табуляцию %d, нужно %d — %s"
                            .formatted(name, number, values.length, columns, line));
                }
                rows.add(new Row(name, number, values));
            }
        }
        return rows;
    }

    /** Файл из ресурсов importer: {@code /hjp-accents.tsv}. */
    static List<Row> resource(String name, int columns) throws IOException {
        InputStream stream = Objects.requireNonNull(TsvRows.class.getResourceAsStream(name), name);
        return read(name, new InputStreamReader(stream, StandardCharsets.UTF_8), columns);
    }

    /** Столбцы нумеруются с единицы — как их видит человек в файле. */
    record Row(String file, int number, String[] values) {

        String required(int column, String meaning) {
            return optional(column).orElseThrow(() -> new IllegalStateException(
                    "%s, строка %d: столбец %d пуст, а это %s".formatted(file, number, column, meaning)));
        }

        Optional<String> optional(int column) {
            if (column > values.length) {
                return Optional.empty();
            }
            String value = values[column - 1].trim();
            return value.isEmpty() ? Optional.empty() : Optional.of(value);
        }

        Optional<Integer> optionalNumber(int column, String meaning) {
            return optional(column).map(value -> {
                try {
                    return Integer.valueOf(value);
                } catch (NumberFormatException e) {
                    throw new IllegalStateException("%s, строка %d: %s «%s» — не число"
                            .formatted(file, number, meaning, value), e);
                }
            });
        }

        String oneOf(int column, String meaning, Set<String> allowed) {
            String value = required(column, meaning);
            if (!allowed.contains(value)) {
                throw new IllegalStateException("%s, строка %d: %s «%s» не из списка %s"
                        .formatted(file, number, meaning, value, allowed.stream().sorted().toList()));
            }
            return value;
        }
    }
}

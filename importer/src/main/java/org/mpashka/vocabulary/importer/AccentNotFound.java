package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.importer.HeadwordForms.Headword;
import org.mpashka.vocabulary.importer.HeadwordForms.HeadwordForm;
import org.mpashka.vocabulary.importer.TsvRows.Row;

import java.io.IOException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Отмечает заглавным формам «ударение искали и не нашли» ({@code word_form.accent_searched_at}) по
 * выверенному списку {@code accent-not-found.tsv}: отметка ставится только словам, которые
 * действительно искали, и датой поиска, а не датой пересборки базы.
 *
 * <p>Запуск последним из шагов ударения: форма, получившая ударение, отметки не получает.
 */
// @tag:accent
public final class AccentNotFound {

    private static final String LIST = "/accent-not-found.tsv";

    private AccentNotFound() {
    }

    public static void main(String[] args) throws IOException, SQLException {
        List<Entry> entries = readList();
        Map<String, List<String>> outcomes = new TreeMap<>();
        try (Connection pg = TargetDatabase.connect(null)) {
            pg.setAutoCommit(false);
            try (Statement st = pg.createStatement()) {
                st.executeUpdate("update word_form set accent_searched_at = null where accent_searched_at is not null");
            }
            try (HeadwordForms headwordForms = new HeadwordForms(pg);
                 PreparedStatement mark = pg.prepareStatement(
                         "update word_form set accent_searched_at = ? where id = ?")) {
                for (Entry entry : entries) {
                    List<HeadwordForm> forms = headwordForms.find(entry.headword());
                    String outcome = forms.isEmpty() ? "слова нет в базе"
                            : forms.size() > 1 ? "несколько слов с этими буквами — укажи номер омонима"
                            : forms.getFirst().accentSource() != null ? "ударение уже есть — убери строку из списка"
                            : mark(mark, forms.getFirst(), entry.searchedOn());
                    outcomes.computeIfAbsent(outcome, o -> new ArrayList<>()).add(entry.headword().name());
                }
            }
            pg.commit();
        }
        outcomes.forEach((outcome, words) ->
                System.out.printf("%-50s %3d  %s%n", outcome, words.size(), String.join(", ", words)));
    }

    private static String mark(PreparedStatement mark, HeadwordForm form, LocalDate searchedOn) throws SQLException {
        mark.setDate(1, Date.valueOf(searchedOn));
        mark.setLong(2, form.id());
        mark.executeUpdate();
        return "отмечено: искали, не нашли";
    }

    private static List<Entry> readList() throws IOException {
        List<Entry> entries = new ArrayList<>();
        for (Row row : TsvRows.resource(LIST, 4)) {
            String date = row.required(3, "дата поиска ГГГГ-ММ-ДД");
            try {
                entries.add(new Entry(Headword.of(row, 1, 2), LocalDate.parse(date)));
            } catch (DateTimeParseException e) {
                throw new IllegalStateException("%s, строка %d: дата поиска «%s» — не ГГГГ-ММ-ДД"
                        .formatted(row.file(), row.number(), date), e);
            }
            row.required(4, "какие источники проверены");
        }
        return entries;
    }

    private record Entry(Headword headword, LocalDate searchedOn) {
    }
}

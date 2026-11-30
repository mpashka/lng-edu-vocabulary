package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.Serbian;
import org.mpashka.vocabulary.importer.HeadwordForms.Headword;
import org.mpashka.vocabulary.importer.HeadwordForms.HeadwordForm;
import org.mpashka.vocabulary.importer.TsvRows.Row;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Записывает заглавным формам без ударения ударение из Hrvatski jezični portal — по выверенному
 * списку {@code hjp-accents.tsv}: статью HJP выбирает человек или агент по толкованию, код только
 * кладёт её знаки на наши буквы. Наше ударение не затирается: несогласие уходит в
 * {@code discrepancy}.
 *
 * <p>Запуск после викисловаря: {@code ./gradlew :importer:wiktionaryAccents :importer:hjpAccents}.
 * Повторный запуск сначала снимает записанное прошлым.
 */
// @tag:hjp @tag:accent
public final class HjpAccents {

    private static final String LIST = "/hjp-accents.tsv";

    private HjpAccents() {
    }

    public static void main(String[] args) throws IOException, SQLException {
        List<Entry> entries = readList();
        Map<String, List<String>> outcomes = new TreeMap<>();
        try (Connection pg = TargetDatabase.connect(null)) {
            pg.setAutoCommit(false);
            removePrevious(pg);
            try (HeadwordForms headwordForms = new HeadwordForms(pg);
                 PreparedStatement update = pg.prepareStatement(
                         "update word_form set form = ?, accent_source = 'HJP', accent_url = ? where id = ?");
                 PreparedStatement discrepancy = pg.prepareStatement("""
                         insert into discrepancy (word_id, field, current_value, proposed_value,
                             current_source, proposed_source, proposed_url)
                         values (?, 'accent.nom.sg', ?, ?, cast(? as data_source), 'HJP', ?)""")) {
                for (Entry entry : entries) {
                    List<HeadwordForm> forms = headwordForms.find(entry.headword());
                    String outcome = forms.isEmpty() ? "слова нет в базе"
                            : forms.size() > 1 ? "несколько слов с этими буквами — укажи номер омонима"
                            : apply(entry, forms.getFirst(), update, discrepancy);
                    outcomes.computeIfAbsent(outcome, o -> new ArrayList<>()).add(entry.headword().name());
                }
            }
            pg.commit();
        }
        outcomes.forEach((outcome, words) ->
                System.out.printf("%-50s %3d  %s%n", outcome, words.size(), String.join(", ", words)));
    }

    private static String apply(Entry entry, HeadwordForm form, PreparedStatement update,
                                PreparedStatement discrepancy) throws SQLException {
        Optional<String> accented = Serbian.withLatinAccents(form.formPlain(), entry.accented());
        if (accented.isEmpty()) {
            return "буквы HJP не совпали с нашими";
        }
        if (form.accentSource() == null) {
            update.setString(1, accented.get());
            update.setString(2, entry.url());
            update.setLong(3, form.id());
            update.executeUpdate();
            return "записано";
        }
        if (WiktionaryMatch.sameTone(form.form(), accented.get())) {
            return "совпало с нашим ударением";
        }
        discrepancy.setLong(1, form.wordId());
        discrepancy.setString(2, form.form());
        discrepancy.setString(3, accented.get());
        discrepancy.setString(4, form.accentSource());
        discrepancy.setString(5, entry.url());
        discrepancy.executeUpdate();
        return "расхождение — в discrepancy";
    }

    private static void removePrevious(Connection pg) throws SQLException {
        try (Statement st = pg.createStatement()) {
            st.executeUpdate("""
                    update word_form f
                       set form = (select headword from word w where w.id = f.word_id),
                           accent_source = null,
                           accent_url = null
                     where accent_source = 'HJP'""");
            st.executeUpdate("delete from discrepancy where proposed_source = 'HJP' and not resolved");
        }
    }

    private static List<Entry> readList() throws IOException {
        List<Entry> entries = new ArrayList<>();
        for (Row row : TsvRows.resource(LIST, 4)) {
            entries.add(new Entry(Headword.of(row, 1, 2),
                    row.required(3, "заглавное HJP со знаками ударения"),
                    row.required(4, "ссылка на статью HJP")));
        }
        return entries;
    }

    private record Entry(Headword headword, String accented, String url) {
    }
}

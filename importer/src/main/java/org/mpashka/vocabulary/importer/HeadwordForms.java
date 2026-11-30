package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.importer.TsvRows.Row;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Заглавная форма ({@code nom.sg}) слова, названного в выверенном списке буквами и номером
 * омонима. Безударные слова не находятся: ударения у них нет по природе, искать его не нужно.
 */
// @tag:accent
final class HeadwordForms implements AutoCloseable {

    private final PreparedStatement select;

    HeadwordForms(Connection pg) throws SQLException {
        select = pg.prepareStatement("""
                select f.id, f.word_id, f.form, f.form_plain, f.accent_source
                  from word_form f join word w on w.id = f.word_id
                 where w.headword_plain = ? and f.grammar = 'nom.sg'
                   and w.unstressed_source is null
                   and (cast(? as integer) is null or w.homonym_index = ?)""");
    }

    List<HeadwordForm> find(Headword headword) throws SQLException {
        Integer homonym = headword.homonym().orElse(null);
        select.setString(1, headword.plain());
        select.setObject(2, homonym, Types.INTEGER);
        select.setObject(3, homonym, Types.INTEGER);
        List<HeadwordForm> forms = new ArrayList<>();
        try (ResultSet rs = select.executeQuery()) {
            while (rs.next()) {
                forms.add(new HeadwordForm(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                        rs.getString(5)));
            }
        }
        return forms;
    }

    @Override
    public void close() throws SQLException {
        select.close();
    }

    /**
     * @param plain   {@code word.headword_plain} — кириллица без ударения
     * @param homonym {@code word.homonym_index}; пусто — слово с этими буквами в базе одно
     */
    record Headword(String plain, Optional<Integer> homonym) {

        static Headword of(Row row, int plainColumn, int homonymColumn) {
            return new Headword(row.required(plainColumn, "наше заглавное кириллицей без ударения"),
                    row.optionalNumber(homonymColumn, "номер омонима"));
        }

        String name() {
            return homonym.map(number -> plain + " " + number).orElse(plain);
        }
    }

    record HeadwordForm(long id, long wordId, String form, String formPlain, String accentSource) {
    }
}

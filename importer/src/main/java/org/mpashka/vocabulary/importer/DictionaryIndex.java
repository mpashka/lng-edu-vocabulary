// @tag:text-coverage @tag:word-forms
package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.Serbian;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/**
 * Указатель написаний, по которому слово считается известным словарю: заглавные слова
 * и все словоформы, каждое — кириллицей и латиницей.
 *
 * <p>Латиница добавляется переводом из кириллицы, потому что в базе латиницей записаны
 * только заглавные слова ({@code grammar = 'nom.sg.lat'}), а тексты человека почти все
 * латиницей. Это тот же набор написаний, который сверяет условие {@code FORM_MATCHES}
 * в поиске {@code PostgresDictionary.search}, то есть измеряется указатель, которым
 * пользуются.
 */
final class DictionaryIndex {

    private final Set<String> spellings;
    private final String[] sorted;

    private DictionaryIndex(Set<String> spellings) {
        this.spellings = spellings;
        this.sorted = spellings.toArray(String[]::new);
        Arrays.sort(sorted);
    }

    static DictionaryIndex from(Connection connection) throws SQLException {
        Set<String> spellings = new HashSet<>(800_000);
        try (Statement statement = connection.createStatement()) {
            addColumn(statement, "select headword_plain from word", spellings);
            addColumn(statement, "select distinct form_plain from word_form", spellings);
        }
        return new DictionaryIndex(spellings);
    }

    static DictionaryIndex of(Collection<String> cyrillicSpellings) {
        Set<String> spellings = new HashSet<>();
        cyrillicSpellings.forEach(spelling -> addBothScripts(spelling, spellings));
        return new DictionaryIndex(spellings);
    }

    int size() {
        return spellings.size();
    }

    boolean contains(String spelling) {
        return spellings.contains(spelling);
    }

    /**
     * Длина наибольшего общего начала слова с каким-нибудь известным написанием.
     * По ней видно, знает ли словарь основу слова, которого сам не знает.
     */
    int commonPrefixLength(String spelling) {
        int found = Arrays.binarySearch(sorted, spelling);
        if (found >= 0) {
            return spelling.length();
        }
        int insertion = -(found + 1);
        return Math.max(commonPrefixLength(spelling, insertion - 1),
                commonPrefixLength(spelling, insertion));
    }

    private int commonPrefixLength(String spelling, int position) {
        if (position < 0 || position >= sorted.length) {
            return 0;
        }
        String neighbour = sorted[position];
        int limit = Math.min(spelling.length(), neighbour.length());
        int common = 0;
        while (common < limit && spelling.charAt(common) == neighbour.charAt(common)) {
            common++;
        }
        return common;
    }

    private static void addColumn(Statement statement, String sql, Set<String> spellings)
            throws SQLException {
        try (var rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                addBothScripts(rows.getString(1), spellings);
            }
        }
    }

    private static void addBothScripts(String spelling, Set<String> spellings) {
        if (spelling == null || spelling.isBlank()) {
            return;
        }
        String plain = Serbian.stripCombiningAccents(spelling).toLowerCase();
        spellings.add(plain);
        spellings.add(Serbian.toLatin(plain));
    }
}

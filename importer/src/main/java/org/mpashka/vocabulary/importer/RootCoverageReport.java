package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.Serbian;
import org.mpashka.vocabulary.core.WiktionaryEntry;
import org.mpashka.vocabulary.core.WiktionaryParser;
import org.mpashka.vocabulary.importer.WiktionaryMatch.Identity;
import org.mpashka.vocabulary.importer.WiktionaryMatch.OurWord;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Покрытие слов базы связью с другими языками, ничего не меняя: что лежит в
 * {@code word_root} по видам и источникам, сколько мог бы дать викисловарь и сколько из
 * этого выдерживает сверку заглавного ударения, у скольких слов связи нет и почему — это
 * остаток, куда может идти модель.
 *
 * <p>Запуск: {@code ./gradlew :importer:runRootCoverage}. Нужны выписка
 * ({@link WiktionaryExtract}) и перенесённая база; числа прогона —
 * docs/implementation/word-roots-sources.md, «Отчёт о покрытии».
 */
// @tag:word-roots @tag:wiktionary
public final class RootCoverageReport {

    private RootCoverageReport() {
    }

    public static void main(String[] args) throws IOException, XMLStreamException, SQLException {
        Map<String, List<WiktionaryEntry>> articles = WiktionaryMatch.readExtract();
        List<OurWord> words;
        Set<Long> linked;
        try (Connection pg = TargetDatabase.connect(null)) {
            pg.setReadOnly(true);
            words = WiktionaryMatch.readOurWords(pg);
            linked = linkedWords(pg);
            printStored(pg, words.size(), linked.size());
            printNonObviousRussian(pg);
        }
        printWiktionaryCeiling(words, articles, linked);
    }

    private static Set<Long> linkedWords(Connection pg) throws SQLException {
        Set<Long> linked = new HashSet<>();
        try (Statement st = pg.createStatement();
             ResultSet rs = st.executeQuery("select distinct word_id from word_root")) {
            while (rs.next()) {
                linked.add(rs.getLong(1));
            }
        }
        return linked;
    }

    private static void printStored(Connection pg, int wordCount, int linkedCount) throws SQLException {
        System.out.printf("Слов базы: %,d, со связью: %,d (%.1f %%)%n%n", wordCount, linkedCount,
                percent(linkedCount, wordCount));
        System.out.printf("%-22s %-18s %9s %9s%n", "вид связи", "источник", "слов", "строк");
        try (Statement st = pg.createStatement();
             ResultSet rs = st.executeQuery("""
                     select kind, source, count(distinct word_id), count(*)
                       from word_root
                      group by kind, source
                      order by count(distinct word_id) desc""")) {
            while (rs.next()) {
                System.out.printf("%-22s %-18s %,9d %,9d%n", rs.getString(1), rs.getString(2), rs.getInt(3),
                        rs.getInt(4));
            }
        }
    }

    /** Совпадение — без знаков ударения и регистра: {@code вода́} и {@code вода} — одно написание. */
    private static void printNonObviousRussian(Connection pg) throws SQLException {
        int words = 0;
        int nonObvious = 0;
        try (Statement st = pg.createStatement();
             ResultSet rs = st.executeQuery("""
                     select w.headword_plain, array_agg(r.value)
                       from word_root r join word w on w.id = r.word_id
                      where r.kind = 'RUSSIAN'
                      group by w.id, w.headword_plain""")) {
            while (rs.next()) {
                String serbian = normalized(rs.getString(1));
                String[] russian = (String[]) rs.getArray(2).getArray();
                words++;
                boolean sameLetters = false;
                for (String value : russian) {
                    sameLetters |= normalized(value).equals(serbian);
                }
                nonObvious += sameLetters ? 0 : 1;
            }
        }
        System.out.printf("%nРусское слово по буквам не совпадает с сербским: %,d слов из %,d (%.1f %%)%n",
                nonObvious, words, percent(nonObvious, words));
    }

    /** Шаги сопоставления — те же, что у записи {@link WiktionaryRoots}, иначе потолок мерил бы не то. */
    private static void printWiktionaryCeiling(List<OurWord> words, Map<String, List<WiktionaryEntry>> articles,
                                               Set<Long> linked) {
        Map<String, int[]> steps = new LinkedHashMap<>();
        for (OurWord word : words) {
            boolean stored = linked.contains(word.id());
            Optional<WiktionaryEntry> article = WiktionaryMatch.matching(word, articles);
            if (article.isEmpty()) {
                count(steps, "статьи той же части речи нет", stored);
                continue;
            }
            List<WiktionaryEntry.Etymon> etymons = article.get().etymons();
            if (etymons.isEmpty()) {
                count(steps, "статья есть, межъязыковой связи нет", stored);
                continue;
            }
            Identity identity = WiktionaryMatch.identity(word, article.get());
            String kind = etymons.stream().anyMatch(e -> !e.relation().equals(WiktionaryParser.COGNATE))
                    ? "источник" : "только родственное слово";
            count(steps, "связь есть (" + kind + "), " + identity.title, stored);
        }
        System.out.printf("%nВикисловарь по словам базы%n%-66s %9s %9s%n", "шаг", "слов", "в базе");
        int[] total = new int[2];
        steps.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(step -> {
                    System.out.printf("%-66s %,9d %,9d%n", step.getKey(), step.getValue()[0], step.getValue()[1]);
                    total[0] += step.getValue()[0];
                    total[1] += step.getValue()[1];
                });
        System.out.printf("%-66s %,9d %,9d%n", "всего", total[0], total[1]);
        System.out.printf("%nБез связи: %,d слов — остаток для модели и прочих источников%n", total[0] - total[1]);
    }

    private static void count(Map<String, int[]> steps, String step, boolean stored) {
        int[] counts = steps.computeIfAbsent(step, s -> new int[2]);
        counts[0]++;
        counts[1] += stored ? 1 : 0;
    }

    private static String normalized(String word) {
        return Serbian.stripCombiningAccents(word).toLowerCase();
    }

    private static double percent(int part, int whole) {
        return whole == 0 ? 0 : 100.0 * part / whole;
    }
}

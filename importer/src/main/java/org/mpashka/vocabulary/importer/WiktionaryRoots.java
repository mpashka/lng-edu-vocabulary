package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.RootKind;
import org.mpashka.vocabulary.core.Serbian;
import org.mpashka.vocabulary.core.WiktionaryDescendant;
import org.mpashka.vocabulary.core.WiktionaryEntry;
import org.mpashka.vocabulary.core.WiktionaryParser;
import org.mpashka.vocabulary.importer.WiktionaryMatch.OurWord;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Записывает в {@code word_root} связь «сербское слово → праславянский корень → русское
 * слово»: корень берётся из сербохорватской статьи викисловаря, а русский потомок — со
 * страницы этого корня ({@code Reconstruction:Proto-Slavic/voda}), которая перечисляет
 * потомков по языкам. Где страница корня русского слова не дала, оно берётся из самой статьи —
 * родственное слово {@code {{cog|ru|…}}}. Числа и оговорки — docs/implementation/word-roots-sources.md.
 *
 * <p>Запуск после переноса: {@code ./gradlew :importer:migrate :importer:wiktionaryRoots};
 * выписки готовит {@code :importer:wiktionaryExtract}. Повторный прогон ничего не плодит и
 * чужих записей не трогает: обновляется только своя же запись с той же ссылкой.
 */
// @tag:wiktionary @tag:word-roots
public final class WiktionaryRoots {

    private static final String ROOT_LANGUAGE = "sla-pro";
    private static final String RUSSIAN = "ru";
    private static final String OLD_EAST_SLAVIC = "orv";
    private static final String SERBO_CROATIAN = "sh";
    private static final String COGNATE_NOTE = "Родственное слово, названное в статье викисловаря";

    private WiktionaryRoots() {
    }

    public static void main(String[] args) throws IOException, XMLStreamException, SQLException {
        Reconstructions reconstructions = Reconstructions.read();
        Map<String, List<WiktionaryEntry>> articles = WiktionaryMatch.readExtract();
        Report report = new Report();
        try (Connection pg = TargetDatabase.connect(null)) {
            pg.setAutoCommit(false);
            try (Writers w = new Writers(pg)) {
                for (OurWord word : WiktionaryMatch.readOurWords(pg)) {
                    apply(word, articles, reconstructions, w, report);
                }
            }
            pg.commit();
        }
        report.print();
    }

    private static void apply(OurWord word, Map<String, List<WiktionaryEntry>> articles,
                              Reconstructions reconstructions, Writers w, Report report) throws SQLException {
        Optional<WiktionaryEntry> entry = WiktionaryMatch.matching(word, articles);
        if (entry.isEmpty()) {
            report.add("статьи викисловаря нет");
            return;
        }
        if (WiktionaryMatch.identity(word, entry.get()) == WiktionaryMatch.Identity.HEADWORD_DIFFERS) {
            report.add("заглавное ударение разошлось — слово другое");
            return;
        }
        Optional<WiktionaryEntry.Etymon> etymon = entry.get().etymons().stream()
                .filter(e -> e.language().equals(ROOT_LANGUAGE) && !e.relation().equals(WiktionaryParser.COGNATE))
                .findFirst();
        boolean russianFromRoot = false;
        if (etymon.isEmpty()) {
            report.add("праславянского корня в статье нет");
        } else {
            russianFromRoot = applyRoot(word, entry.get(), etymon.get(), reconstructions, w, report);
        }
        if (!russianFromRoot) {
            applyCognates(word, entry.get(), w, report);
        }
    }

    /** Корень и русские потомки с его страницы; {@code true} — страница русское слово назвала. */
    private static boolean applyRoot(OurWord word, WiktionaryEntry entry, WiktionaryEntry.Etymon etymon,
                                     Reconstructions reconstructions, Writers w, Report report) throws SQLException {
        String root = withoutModifiers(etymon.term());
        report.add(w.setRoot(word.id(), RootKind.PROTO_SLAVIC, root, relation(etymon.relation()),
                WiktionaryMatch.url(entry))
                ? "корень записан" : "корень уже есть с другой ссылкой — не тронут");
        Optional<Reconstructions.Page> page = reconstructions.page(root);
        if (page.isEmpty()) {
            report.add("страницы корня в викисловаре нет");
            return false;
        }
        List<WiktionaryDescendant> russian = reconstructions.russian(page.get());
        if (russian.isEmpty()) {
            report.add("страница корня русского потомка не называет");
            return false;
        }
        boolean ourWordListed = page.get().lists(SERBO_CROATIAN, word.title());
        for (WiktionaryDescendant descendant : russian) {
            report.add(w.setRoot(word.id(), RootKind.RUSSIAN, plain(descendant.term()),
                    note(page.get().root(), descendant, ourWordListed), page.get().url())
                    ? ourWordListed ? "русское слово записано"
                    : "русское слово записано, нашего слова страница корня не называет"
                    : "русское слово уже есть с другой ссылкой — не тронуто");
        }
        return true;
    }

    /**
     * Русское родственное слово прямо из статьи — {@code {{cog|ru|бодня}}}: им добирается
     * русская сторона там, где страница корня её не дала или корня в статье нет.
     */
    private static void applyCognates(OurWord word, WiktionaryEntry entry, Writers w, Report report)
            throws SQLException {
        List<String> cognates = entry.etymons().stream()
                .filter(e -> e.relation().equals(WiktionaryParser.COGNATE) && e.language().equals(RUSSIAN))
                .map(e -> plain(e.term()))
                .distinct()
                .toList();
        for (String cognate : cognates) {
            report.add(w.setRoot(word.id(), RootKind.RUSSIAN, cognate, COGNATE_NOTE, WiktionaryMatch.url(entry))
                    ? "русское родственное слово из статьи записано"
                    : "русское родственное слово уже есть с другой ссылкой — не тронуто");
        }
    }

    private static String note(String root, WiktionaryDescendant descendant, boolean ourWordListed) {
        StringBuilder note = new StringBuilder("Потомок праславянского ").append(root);
        descendant.qualifier().ifPresent(pometa -> note.append("; помета викисловаря: ").append(pometa));
        if (!ourWordListed) {
            note.append("; страница корня сербское слово среди потомков не называет");
        }
        return note.toString();
    }

    private static String relation(String relation) {
        return switch (relation) {
            case "inh" -> "унаследовано";
            case "der" -> "произведено";
            case "bor" -> "заимствовано";
            default -> null;
        };
    }

    /** Пометы разметки прямо в слове: {@code *bolě̀ti<id:pain>}. */
    private static String withoutModifiers(String term) {
        return term.replaceAll("<[^<>]*>", "").strip();
    }

    /** Слово без знаков ударения: по ним ищется страница корня, в них же слово и пишется. */
    private static String plain(String term) {
        return Serbian.stripCombiningAccents(withoutModifiers(term));
    }

    /**
     * Страницы праславянских корней из выписки {@code sla-pages.xml.gz} и древнерусские
     * статьи: часть корней называет русского потомка только через древнерусское слово
     * ({@code {{desctree|orv|вода}}}), и его страница лежит в той же выписке.
     */
    private static final class Reconstructions {

        private static final Path EXTRACT = Path.of(".data/wiktionary/sla-pages.xml.gz");
        private static final String TITLE_PREFIX = "Reconstruction:Proto-Slavic/";
        private static final String RECONSTRUCTIONS_NAMESPACE = "118";

        private final Map<String, Page> byRoot = new HashMap<>();
        private final Map<String, List<WiktionaryDescendant>> byOldEastSlavic = new HashMap<>();

        static Reconstructions read() throws IOException, XMLStreamException {
            Reconstructions reconstructions = new Reconstructions();
            WiktionaryPages.forEachPage(EXTRACT, page -> {
                List<WiktionaryDescendant> descendants = WiktionaryParser.descendants(page.text());
                if (page.namespace().equals(RECONSTRUCTIONS_NAMESPACE)) {
                    String lemma = page.title().substring(TITLE_PREFIX.length());
                    reconstructions.byRoot.put(plain(lemma), new Page(lemma, descendants));
                } else {
                    reconstructions.byOldEastSlavic.put(plain(page.title()), descendants);
                }
            });
            return reconstructions;
        }

        /** Страница корня: по {@code *voda} из статьи — страница {@code Proto-Slavic/voda}. */
        Optional<Page> page(String root) {
            return Optional.ofNullable(byRoot.get(plain(root.replace("*", ""))));
        }

        /**
         * Русские потомки корня. Прямой {@code {{desc|ru|вода́}}} стоит не на всякой странице —
         * тогда русское слово берётся с древнерусской страницы, на которую корень ссылается.
         */
        List<WiktionaryDescendant> russian(Page page) {
            List<WiktionaryDescendant> direct = page.inLanguage(RUSSIAN);
            if (!direct.isEmpty()) {
                return direct;
            }
            return page.inLanguage(OLD_EAST_SLAVIC).stream()
                    .flatMap(orv -> byOldEastSlavic.getOrDefault(plain(orv.term()), List.<WiktionaryDescendant>of())
                            .stream())
                    .filter(d -> d.language().equals(RUSSIAN))
                    .distinct()
                    .toList();
        }

        /** Один праславянский корень: его потомки по языкам. */
        private record Page(String lemma, List<WiktionaryDescendant> descendants) {

            String root() {
                return "*" + lemma;
            }

            String url() {
                return "https://en.wiktionary.org/wiki/" + TITLE_PREFIX
                        + URLEncoder.encode(lemma.replace(' ', '_'), StandardCharsets.UTF_8);
            }

            List<WiktionaryDescendant> inLanguage(String language) {
                return descendants.stream().filter(d -> d.language().equals(language)).distinct().toList();
            }

            /** Называет ли страница корня само наше слово среди потомков этого языка. */
            boolean lists(String language, String word) {
                return inLanguage(language).stream()
                        .anyMatch(d -> Serbian.toLatin(plain(d.term())).equalsIgnoreCase(word));
            }
        }
    }

    private static final class Report {

        private final Map<String, Integer> byOutcome = new TreeMap<>();

        void add(String outcome) {
            byOutcome.merge(outcome, 1, Integer::sum);
        }

        void print() {
            byOutcome.forEach((outcome, count) -> System.out.printf("  %-56s %,7d%n", outcome, count));
        }
    }

    private static final class Writers implements AutoCloseable {

        private final PreparedStatement root;

        Writers(Connection pg) throws SQLException {
            root = pg.prepareStatement("""
                    insert into word_root (word_id, kind, value, note, source, source_url)
                    values (?, cast(? as root_kind), ?, ?, 'WIKTIONARY', ?)
                    on conflict (word_id, kind, value)
                        do update set note = excluded.note
                        where word_root.source_url = excluded.source_url""");
        }

        /** Чужая запись не трогается: своя узнаётся по той же ссылке — как у находок уроков. */
        boolean setRoot(long wordId, RootKind kind, String value, String note, String url) throws SQLException {
            root.setLong(1, wordId);
            root.setString(2, kind.name());
            root.setString(3, value);
            root.setString(4, note);
            root.setString(5, url);
            return root.executeUpdate() > 0;
        }

        @Override
        public void close() throws SQLException {
            root.close();
        }
    }
}

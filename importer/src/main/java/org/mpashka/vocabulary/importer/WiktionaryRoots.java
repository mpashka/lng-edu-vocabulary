package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.RootKind;
import org.mpashka.vocabulary.core.Serbian;
import org.mpashka.vocabulary.core.SourceLanguage;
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
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Записывает в {@code word_root} связь сербского слова с другими языками: предков и
 * источники заимствования из сербохорватской статьи викисловаря, русского потомка — со
 * страницы праславянского корня ({@code Reconstruction:Proto-Slavic/voda}), которая
 * перечисляет потомков по языкам, и родственные слова, названные самой статьёй. Числа и
 * оговорки — docs/implementation/word-roots-sources.md.
 *
 * <p>Запуск после переноса: {@code ./gradlew :importer:migrate :importer:wiktionaryRoots};
 * выписки готовит {@code :importer:wiktionaryExtract}. Шаг повторяем: сначала снимает
 * записанное прошлым прогоном, потом пишет заново. Записи HJP и исходной базы остаются, а
 * связи уроков с тем же источником и связи русского викисловаря возвращают
 * {@code :importer:lessonFindings} и {@code :importer:ruWiktionaryRoots} — Gradle зовёт их тем
 * же запуском ({@code finalizedBy}).
 */
// @tag:wiktionary @tag:word-roots
public final class WiktionaryRoots {

    private static final String ROOT_LANGUAGE = "sla-pro";
    private static final String RUSSIAN = "ru";
    private static final String OLD_EAST_SLAVIC = "orv";
    private static final String SERBO_CROATIAN = "sh";

    private WiktionaryRoots() {
    }

    public static void main(String[] args) throws IOException, XMLStreamException, SQLException {
        Reconstructions reconstructions = Reconstructions.read();
        Map<String, List<WiktionaryEntry>> articles = WiktionaryMatch.readExtract();
        Report report = new Report();
        try (Connection pg = TargetDatabase.connect(null)) {
            pg.setAutoCommit(false);
            report.add("снято строк прошлого прогона", removePrevious(pg));
            try (Writers w = new Writers(pg)) {
                for (OurWord word : WiktionaryMatch.readOurWords(pg)) {
                    apply(word, articles, reconstructions, w, report);
                }
            }
            pg.commit();
        }
        report.print();
    }

    /**
     * Снимаются и строки русского викисловаря: они узнают повтор по этим, и оставленная строка
     * с тем же значением не дала бы записать англоязычную. Их пишет заново тот же запуск Gradle.
     */
    private static int removePrevious(Connection pg) throws SQLException {
        try (Statement st = pg.createStatement()) {
            return st.executeUpdate("delete from word_root where source in ('WIKTIONARY', 'RU_WIKTIONARY')");
        }
    }

    private static void apply(OurWord word, Map<String, List<WiktionaryEntry>> articles,
                              Reconstructions reconstructions, Writers w, Report report) throws SQLException {
        Optional<WiktionaryEntry> matching = WiktionaryMatch.matching(word, articles);
        if (matching.isEmpty()) {
            report.add("статьи викисловаря нет");
            return;
        }
        WiktionaryEntry article = matching.get();
        if (WiktionaryMatch.identity(word, article) == WiktionaryMatch.Identity.HEADWORD_DIFFERS) {
            report.add("заглавное ударение разошлось — слово другое");
            return;
        }
        List<WiktionaryEntry.Etymon> ancestors = article.etymons().stream()
                .filter(etymon -> !etymon.relation().equals(WiktionaryParser.COGNATE))
                .toList();
        applyAncestors(word, article, ancestors, w, report);
        applyCognates(word, article, applyRootPage(word, ancestors, reconstructions, w, report), w, report);
    }

    /**
     * Предки и источники заимствования, как их называет статья. Звенья цепочки
     * ({@code сат}: османско-турецкий, персидский, арабский) пишутся все: какое из них прямой
     * источник, разметка не говорит, а порядок называет пояснение.
     */
    private static void applyAncestors(OurWord word, WiktionaryEntry article,
                                       List<WiktionaryEntry.Etymon> ancestors, Writers w, Report report)
            throws SQLException {
        if (ancestors.isEmpty()) {
            report.add("межъязыковой связи в статье нет");
            return;
        }
        String chain = ancestors.size() > 1
                ? ancestors.stream().map(etymon -> language(etymon).name()).collect(Collectors.joining(" → "))
                : "";
        for (WiktionaryEntry.Etymon etymon : ancestors) {
            SourceLanguage language = language(etymon);
            report.add(w.setRoot(word.id(), language.kind(), readable(etymon), note(etymon, chain),
                    WiktionaryMatch.url(article))
                    ? "связь записана: " + language.kind()
                    : "связь уже есть с другой ссылкой — не тронута");
        }
    }

    /** Русские потомки со страницы праславянского корня; {@code true} — русское слово записано. */
    private static boolean applyRootPage(OurWord word, List<WiktionaryEntry.Etymon> ancestors,
                                         Reconstructions reconstructions, Writers w, Report report)
            throws SQLException {
        Optional<WiktionaryEntry.Etymon> protoSlavic = ancestors.stream()
                .filter(etymon -> etymon.language().equals(ROOT_LANGUAGE))
                .findFirst();
        if (protoSlavic.isEmpty()) {
            report.add("праславянского корня в статье нет");
            return false;
        }
        Optional<Reconstructions.Page> page = reconstructions.page(withoutModifiers(protoSlavic.get().term()));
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
     * Родственное слово, названное самой статьёй ({@code {{cog|ru|бодня}}}). Русским оно
     * пишется только там, где страница корня русского слова не дала: иначе та же связь
     * приедет дважды с разных страниц.
     */
    private static void applyCognates(OurWord word, WiktionaryEntry article, boolean russianFromRootPage,
                                      Writers w, Report report) throws SQLException {
        for (WiktionaryEntry.Etymon cognate : article.etymons()) {
            if (!cognate.relation().equals(WiktionaryParser.COGNATE)) {
                continue;
            }
            SourceLanguage language = language(cognate);
            if (russianFromRootPage && language.kind() == RootKind.RUSSIAN) {
                report.add("русское родственное слово не нужно — его дала страница корня");
                continue;
            }
            report.add(w.setRoot(word.id(), language.kind(), readable(cognate), note(cognate, ""),
                    WiktionaryMatch.url(article))
                    ? "родственное слово записано: " + language.kind()
                    : "родственное слово уже есть с другой ссылкой — не тронуто");
        }
    }

    private static SourceLanguage language(WiktionaryEntry.Etymon etymon) {
        return SourceLanguage.of(etymon.language());
    }

    /** Читаемая запись: у арабописьменных языков слово стоит в {@code tr=}, а не в самом шаблоне. */
    private static String readable(WiktionaryEntry.Etymon etymon) {
        return etymon.transliteration()
                .map(transliteration -> transliteration.split(",")[0].strip())
                .orElseGet(() -> withoutModifiers(etymon.term()));
    }

    private static String note(WiktionaryEntry.Etymon etymon, String chain) {
        StringBuilder note = new StringBuilder(language(etymon).name())
                .append(", ").append(relation(etymon.relation()));
        if (!chain.isEmpty()) {
            note.append("; цепочка: ").append(chain);
        }
        etymon.transliteration()
                .ifPresent(ignored -> note.append("; в исходном письме ").append(withoutModifiers(etymon.term())));
        return note.toString();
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
            case "cal" -> "калька";
            case WiktionaryParser.COGNATE -> "родственное слово";
            default -> throw new IllegalStateException("неизвестный вид связи викисловаря: " + relation);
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
            add(outcome, 1);
        }

        void add(String outcome, int count) {
            byOutcome.merge(outcome, count, Integer::sum);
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

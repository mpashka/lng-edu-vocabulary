package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.RootKind;
import org.mpashka.vocabulary.core.RuWiktionaryParser;
import org.mpashka.vocabulary.core.RuWiktionaryParser.Etymology;
import org.mpashka.vocabulary.core.RuWiktionaryParser.Reference;
import org.mpashka.vocabulary.core.Serbian;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Записывает в {@code word_root} связь из русского викисловаря: сербская статья ссылается на
 * этимологию русского слова ({@code {{этимология:бить|sr}}}), и словарь берёт само русское
 * слово и праформы из шаблона. Источник — {@code RU_WIKTIONARY}. Числа и оговорки —
 * docs/implementation/word-roots-sources.md, «Русская сторона».
 *
 * <p>Запуск после {@code :importer:wiktionaryRoots}: {@code ./gradlew :importer:ruWiktionaryRoots};
 * выписку готовит {@code :importer:ruWiktionaryExtract}. Шаг повторяем — сначала снимает свои
 * строки прошлого прогона. Связь, уже записанную другим источником, не повторяет: чужие строки
 * читаются, чтобы {@code *biti} не встал второй раз рядом с {@code *bìti} англоязычного викисловаря.
 */
// @tag:wiktionary @tag:word-roots
public final class RuWiktionaryRoots {

    static final Path EXTRACT = Path.of(".data/wiktionary/ru-sr-pages.xml.gz");

    private RuWiktionaryRoots() {
    }

    public static void main(String[] args) throws IOException, XMLStreamException, SQLException {
        Extract extract = Extract.read();
        Report report = new Report();
        try (Connection pg = TargetDatabase.connect(null)) {
            pg.setAutoCommit(false);
            report.add("снято строк прошлого прогона", removePrevious(pg));
            Map<Long, List<Root>> existing = readRoots(pg);
            try (PreparedStatement insert = pg.prepareStatement("""
                    insert into word_root (word_id, kind, value, note, source, source_url)
                    values (?, cast(? as root_kind), ?, ?, 'RU_WIKTIONARY', ?)""")) {
                for (Word word : readWords(pg)) {
                    List<Root> roots = existing.getOrDefault(word.id(), List.of());
                    int written = apply(word, roots, extract, insert, report);
                    if (written > 0 && roots.isEmpty()) {
                        report.add("слово впервые получило связь");
                    }
                }
            }
            pg.commit();
        }
        report.print();
    }

    private record Word(long id, String plain) {
    }

    private record Root(RootKind kind, String value) {

        boolean sameAs(Root other) {
            return kind == other.kind && value != null && other.value != null
                    && Serbian.stripCombiningAccents(value).equalsIgnoreCase(Serbian.stripCombiningAccents(other.value));
        }
    }

    private static int removePrevious(Connection pg) throws SQLException {
        try (Statement st = pg.createStatement()) {
            return st.executeUpdate("delete from word_root where source = 'RU_WIKTIONARY'");
        }
    }

    private static List<Word> readWords(Connection pg) throws SQLException {
        List<Word> words = new ArrayList<>();
        try (Statement st = pg.createStatement();
             ResultSet rs = st.executeQuery("select id, headword_plain from word order by id")) {
            while (rs.next()) {
                words.add(new Word(rs.getLong(1), rs.getString(2)));
            }
        }
        return words;
    }

    private static Map<Long, List<Root>> readRoots(Connection pg) throws SQLException {
        Map<Long, List<Root>> roots = new HashMap<>();
        try (Statement st = pg.createStatement();
             ResultSet rs = st.executeQuery("select word_id, kind, value from word_root")) {
            while (rs.next()) {
                roots.computeIfAbsent(rs.getLong(1), id -> new ArrayList<>())
                        .add(new Root(RootKind.valueOf(rs.getString(2)), rs.getString(3)));
            }
        }
        return roots;
    }

    /**
     * Статья ищется по кириллице и по латинице: сербский раздел стоит на кириллической
     * странице, хорватский и боснийский — на латинской. Число записанных строк.
     */
    private static int apply(Word word, List<Root> existing, Extract extract, PreparedStatement insert,
                             Report report) throws SQLException {
        List<Article> found = new ArrayList<>();
        for (String title : List.of(word.plain(), Serbian.toLatin(word.plain()))) {
            Optional.ofNullable(extract.articles.get(title)).ifPresent(found::add);
        }
        List<Article> referring = found.stream().filter(article -> !article.references().isEmpty()).toList();
        if (referring.isEmpty()) {
            report.add(found.isEmpty() ? "статьи в русском викисловаре нет" : "ссылки на этимологию в статье нет");
            return 0;
        }
        if (referring.stream().flatMap(article -> article.references().stream())
                .map(Reference::template).distinct().count() > 1) {
            report.add("несколько шаблонов этимологии — к какому значению какой, не разобрать");
            return 0;
        }
        Article article = referring.getFirst();
        Reference reference = article.references().getFirst();
        String url = article.url();
        List<Root> roots = new ArrayList<>();
        reference.russianWord().ifPresentOrElse(
                russian -> roots.add(new Root(RootKind.RUSSIAN, russian)),
                () -> report.add("имя шаблона не русское слово — русская связь не пишется"));
        Optional<String> templateText = Optional.ofNullable(extract.templates.get(reference.template()));
        if (templateText.isEmpty()) {
            report.add("шаблона этимологии в выгрузке нет");
        }
        Etymology etymology = templateText.map(RuWiktionaryParser::etymology)
                .orElse(new Etymology(Optional.empty(), Optional.empty()));
        etymology.protoSlavic().ifPresent(form -> roots.add(new Root(RootKind.PROTO_SLAVIC, form)));
        etymology.protoIndoEuropean().ifPresent(form -> roots.add(new Root(RootKind.PROTO_INDO_EUROPEAN, form)));

        int written = 0;
        for (Root root : roots) {
            if (existing.stream().anyMatch(root::sameAs)) {
                report.add("уже записано другим источником: " + root.kind());
                continue;
            }
            insert.setLong(1, word.id());
            insert.setString(2, root.kind().name());
            insert.setString(3, root.value());
            insert.setString(4, note(root.kind(), reference.template()));
            insert.setString(5, url);
            insert.executeUpdate();
            report.add("записано: " + root.kind());
            written++;
        }
        return written;
    }

    private static String note(RootKind kind, String template) {
        return kind == RootKind.RUSSIAN
                ? "Русский викисловарь возводит сербское слово к русскому"
                : "Русский викисловарь, этимология русского «" + template + "»";
    }

    private record Article(String title, List<Reference> references) {

        String url() {
            return "https://ru.wiktionary.org/wiki/" + URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8);
        }
    }

    /** Статьи выписки по заголовку и тексты шаблонов этимологии по имени. */
    private static final class Extract {

        private final Map<String, Article> articles = new HashMap<>();
        private final Map<String, String> templates = new HashMap<>();

        static Extract read() throws IOException, XMLStreamException {
            Extract extract = new Extract();
            WiktionaryPages.forEachPage(EXTRACT, page -> {
                if (page.title().startsWith(RuWiktionaryParser.TEMPLATE_PREFIX)) {
                    extract.templates.put(page.title().substring(RuWiktionaryParser.TEMPLATE_PREFIX.length()),
                            page.text());
                } else if (page.namespace().equals(WiktionaryPages.ARTICLES)) {
                    extract.articles.put(page.title(),
                            new Article(page.title(), RuWiktionaryParser.references(page.text())));
                }
            });
            return extract;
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
            byOutcome.forEach((outcome, count) -> System.out.printf("  %-70s %,7d%n", outcome, count));
        }
    }
}

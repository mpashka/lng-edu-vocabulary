package org.mpashka.vocabulary.importer;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Выписывает из полной выгрузки викисловаря нужные словарю разделы страниц в маленькие файлы
 * того же формата. Полная выгрузка распаковывается минуты, выписка — секунды, а разбирать её
 * приходится много раз. За один проход пишутся две выписки:
 * <ul>
 *   <li>{@code sh-pages.xml.gz} — сербохорватские разделы статей;</li>
 *   <li>{@code sla-pages.xml.gz} — праславянские реконструкции
 *       ({@code Reconstruction:Proto-Slavic/*}, пространство имён 118) и древнерусские разделы
 *       статей: реконструкция называет русского потомка через {@code {{desctree|orv|…}}}, и
 *       русское слово стоит уже на древнерусской странице.</li>
 * </ul>
 *
 * <p>Запуск: {@code ./gradlew :importer:wiktionaryExtract}; аргументы — путь к выгрузке, к
 * сербохорватской выписке и к праславянской, по умолчанию последняя
 * {@code .data/wiktionary/enwiktionary-*.xml.bz2}, {@code .data/wiktionary/sh-pages.xml.gz} и
 * {@code .data/wiktionary/sla-pages.xml.gz}.
 */
// @tag:wiktionary @tag:word-roots
public final class WiktionaryExtract {

    private static final String RECONSTRUCTIONS = "118";
    private static final String PROTO_SLAVIC_PREFIX = "Reconstruction:Proto-Slavic/";

    private WiktionaryExtract() {
    }

    public static void main(String[] args) throws IOException, XMLStreamException {
        Path dump = args.length > 0 ? Path.of(args[0]) : WiktionaryPages.latestDump("enwiktionary");
        Path serboCroatianPath = Path.of(args.length > 1 ? args[1] : ".data/wiktionary/sh-pages.xml.gz");
        Path protoSlavicPath = Path.of(args.length > 2 ? args[2] : ".data/wiktionary/sla-pages.xml.gz");
        System.out.printf("Выгрузка: %s%nВыписки:  %s, %s%n", dump, serboCroatianPath, protoSlavicPath);

        long[] pages = {0};
        try (ExtractFile serboCroatian = new ExtractFile(serboCroatianPath, dump);
             ExtractFile protoSlavic = new ExtractFile(protoSlavicPath, dump)) {
            Section serboCroatianArticle = new Section("Serbo-Croatian");
            Section oldEastSlavicArticle = new Section("Old East Slavic");
            Section protoSlavicReconstruction = new Section("Proto-Slavic");
            WiktionaryPages.forEachPage(dump, page -> {
                if (++pages[0] % 1_000_000 == 0) {
                    System.out.printf("  просмотрено %,d страниц%n", pages[0]);
                }
                if (page.namespace().equals(WiktionaryPages.ARTICLES)) {
                    serboCroatianArticle.writeTo(serboCroatian, page);
                    oldEastSlavicArticle.writeTo(protoSlavic, page);
                } else if (page.namespace().equals(RECONSTRUCTIONS) && page.title().startsWith(PROTO_SLAVIC_PREFIX)) {
                    protoSlavicReconstruction.writeTo(protoSlavic, page);
                }
            });
            System.out.printf("Страниц: %,d; сербохорватских разделов: %,d; праславянских реконструкций "
                            + "и древнерусских разделов: %,d%n",
                    pages[0], serboCroatian.written(), protoSlavic.written());
        }
    }

    /** Раздел страницы второго уровня ({@code ==Язык==}) — до следующего такого же. */
    private record Section(Pattern pattern) {
        Section(String language) {
            this(Pattern.compile("^==" + Pattern.quote(language) + "==\\s*$.*?(?=^==[^=]|\\z)",
                    Pattern.MULTILINE | Pattern.DOTALL));
        }

        /** Пишет раздел страницы, если он на ней есть. */
        void writeTo(ExtractFile extract, WiktionaryPages.Page page) throws XMLStreamException {
            Matcher matcher = pattern.matcher(page.text());
            if (matcher.find()) {
                extract.write(page, matcher.group());
            }
        }
    }
}

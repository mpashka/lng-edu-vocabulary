package org.mpashka.vocabulary.importer;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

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
        Path dump = args.length > 0 ? Path.of(args[0]) : latestDump();
        Path serboCroatianPath = Path.of(args.length > 1 ? args[1] : ".data/wiktionary/sh-pages.xml.gz");
        Path protoSlavicPath = Path.of(args.length > 2 ? args[2] : ".data/wiktionary/sla-pages.xml.gz");
        System.out.printf("Выгрузка: %s%nВыписки:  %s, %s%n", dump, serboCroatianPath, protoSlavicPath);

        long[] pages = {0};
        try (Extract serboCroatian = new Extract(serboCroatianPath, dump);
             Extract protoSlavic = new Extract(protoSlavicPath, dump)) {
            Section serboCroatianArticle = new Section("Serbo-Croatian");
            Section oldEastSlavicArticle = new Section("Old East Slavic");
            Section protoSlavicReconstruction = new Section("Proto-Slavic");
            WiktionaryPages.forEachPage(dump, page -> {
                if (++pages[0] % 1_000_000 == 0) {
                    System.out.printf("  просмотрено %,d страниц%n", pages[0]);
                }
                if (page.namespace().equals(WiktionaryPages.ARTICLES)) {
                    serboCroatian.writeSection(page, serboCroatianArticle);
                    protoSlavic.writeSection(page, oldEastSlavicArticle);
                } else if (page.namespace().equals(RECONSTRUCTIONS) && page.title().startsWith(PROTO_SLAVIC_PREFIX)) {
                    protoSlavic.writeSection(page, protoSlavicReconstruction);
                }
            });
            System.out.printf("Страниц: %,d; сербохорватских разделов: %,d; праславянских реконструкций "
                            + "и древнерусских разделов: %,d%n",
                    pages[0], serboCroatian.written, protoSlavic.written);
        }
    }

    /** Раздел страницы второго уровня ({@code ==Язык==}) — до следующего такого же. */
    private record Section(Pattern pattern) {
        Section(String language) {
            this(Pattern.compile("^==" + Pattern.quote(language) + "==\\s*$.*?(?=^==[^=]|\\z)",
                    Pattern.MULTILINE | Pattern.DOTALL));
        }
    }

    /** Файл выписки: {@code <pages>} из {@code <page>} с {@code <title>}, {@code <ns>} и {@code <text>}. */
    private static final class Extract implements AutoCloseable {
        private final OutputStream out;
        private final XMLStreamWriter xml;
        private long written;

        Extract(Path path, Path dump) throws IOException, XMLStreamException {
            out = new GZIPOutputStream(Files.newOutputStream(path), 1 << 16);
            xml = XMLOutputFactory.newFactory().createXMLStreamWriter(out, "UTF-8");
            xml.writeStartDocument("UTF-8", "1.0");
            xml.writeStartElement("pages");
            xml.writeAttribute("source", dump.getFileName().toString());
        }

        /** Пишет раздел страницы, если он на ней есть. */
        void writeSection(WiktionaryPages.Page page, Section section) throws XMLStreamException {
            Matcher matcher = section.pattern().matcher(page.text());
            if (!matcher.find()) {
                return;
            }
            xml.writeStartElement("page");
            writeElement("title", page.title());
            writeElement("ns", page.namespace());
            writeElement("text", matcher.group());
            xml.writeEndElement();
            written++;
        }

        private void writeElement(String name, String value) throws XMLStreamException {
            xml.writeStartElement(name);
            xml.writeCharacters(value);
            xml.writeEndElement();
        }

        @Override
        public void close() throws IOException, XMLStreamException {
            xml.writeEndElement();
            xml.writeEndDocument();
            xml.close();
            out.close();
        }
    }

    private static Path latestDump() throws IOException {
        try (var files = Files.list(Path.of(".data/wiktionary"))) {
            return files.filter(p -> p.getFileName().toString().matches("enwiktionary-\\d+-pages-articles\\.xml\\.bz2"))
                    .sorted()
                    .reduce((first, second) -> second)
                    .orElseThrow(() -> new IllegalStateException(
                            "В .data/wiktionary нет выгрузки enwiktionary-<дата>-pages-articles.xml.bz2 — "
                                    + "откуда её взять, docs/implementation/wiktionary.md"));
        }
    }
}

package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.RuWiktionaryParser;

import javax.xml.stream.XMLStreamException;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Выписывает из полной выгрузки русского викисловаря южнославянские разделы статей и все
 * шаблоны {@code Шаблон:этимология:*} — то, что читает {@link RuWiktionaryRoots}.
 *
 * <p>Запуск: {@code ./gradlew :importer:ruWiktionaryExtract}; аргументы — путь к выгрузке и к
 * выписке, по умолчанию последняя {@code .data/wiktionary/ruwiktionary-*.xml.bz2} и
 * {@code .data/wiktionary/ru-sr-pages.xml.gz}.
 */
// @tag:wiktionary @tag:word-roots
public final class RuWiktionaryExtract {

    private static final String TEMPLATES = "10";

    private RuWiktionaryExtract() {
    }

    public static void main(String[] args) throws IOException, XMLStreamException {
        Path dump = args.length > 0 ? Path.of(args[0]) : WiktionaryPages.latestDump("ruwiktionary");
        Path extractPath = Path.of(args.length > 1 ? args[1] : RuWiktionaryRoots.EXTRACT.toString());
        System.out.printf("Выгрузка: %s%nВыписка:  %s%n", dump, extractPath);

        long[] articles = {0};
        long[] templates = {0};
        try (ExtractFile extract = new ExtractFile(extractPath, dump)) {
            WiktionaryPages.forEachPage(dump, page -> {
                if (page.namespace().equals(WiktionaryPages.ARTICLES)) {
                    String sections = RuWiktionaryParser.southSlavicSections(page.text());
                    if (!sections.isEmpty()) {
                        extract.write(page, sections);
                        articles[0]++;
                    }
                } else if (page.namespace().equals(TEMPLATES)
                        && page.title().startsWith(RuWiktionaryParser.TEMPLATE_PREFIX)) {
                    extract.write(page, page.text());
                    templates[0]++;
                }
            });
        }
        System.out.printf("Статей с южнославянским разделом: %,d; шаблонов этимологии: %,d%n",
                articles[0], templates[0]);
    }
}

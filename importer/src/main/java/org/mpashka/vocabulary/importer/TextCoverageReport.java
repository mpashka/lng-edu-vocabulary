// @tag:text-coverage
package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.importer.WordCounter.WordUse;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Отчёт о покрытии живого сербского текста словарём (этап 17 плана, задача lev-66).
 *
 * <p>Главное число — доля <b>вхождений</b>, которые словарь нашёл: одно ненайденное
 * частое слово хуже сотни редких. Рядом — доля разных написаний и разбор ненайденного
 * по причинам: лечение у них разное, и отчёт должен говорить, какое именно.
 *
 * <p>Тексты готовит {@code scripts/extract-texts.py}; ненайденное выписывается в
 * {@code unknown-words.tsv} рядом с каталогом текстов — им питаются задачи пополнения,
 * и по нему же следующий прогон сравнивается с прошлым.
 *
 * <p>Запуск: {@code ./gradlew :importer:runTextCoverage}
 */
public final class TextCoverageReport {

    private static final String DEFAULT_TEXTS = ".data/text-coverage/texts";
    private static final String UNKNOWN_FILE = "unknown-words.tsv";
    private static final String DIALECT_PAIRS = "/ekavica-ijekavica.tsv";

    /** Начало короче этого ничего не говорит об основе: совпадений хватает случайных. */
    private static final int MIN_STEM = 5;

    /** Сербское окончание длиннее трёх букв — уже не окончание, а другое слово. */
    private static final int MAX_ENDING = 3;

    private static final int SAMPLE_SIZE = 10;
    private static final int TOP_SIZE = 25;

    /**
     * Причина, по которой словарь не нашёл слово. Разделены те случаи, у которых разное
     * лечение: имя собственное в словарь не нужно, отсутствующей форме нужно правило,
     * отсутствующему слову — источник.
     *
     * <p>Иекавского написания среди причин нет: отличить его в тексте от обычного слова
     * можно только догадкой ({@code njega} с виду иекавское, а это {@code њега}).
     * Вместо догадки указатель проверяется на выверенных парах —
     * {@code ekavica-ijekavica.tsv}.
     */
    private enum Reason {
        PROPER_NAME("имя собственное"),
        ELISION("разговорное усечение"),
        HYPHEN("составное через дефис"),
        MISSING_FORM("основа есть, формы нет"),
        SHORT("коротко, основу не проверяем"),
        UNRECOGNIZED("основа не опознана");

        private final String title;

        Reason(String title) {
            this.title = title;
        }
    }

    private record SourceStat(String name, int occurrences, int spellings,
                              int foundOccurrences, int foundSpellings) {
    }

    private record Unknown(String spelling, int occurrences, Reason reason) {
    }

    public static void main(String[] args) throws SQLException {
        Path texts = Path.of(args.length > 0 ? args[0] : DEFAULT_TEXTS);
        if (!Files.isDirectory(texts)) {
            throw new IllegalStateException("Нет каталога с текстами " + texts.toAbsolutePath()
                    + ". Подготовьте их: python3 scripts/extract-texts.py "
                    + "(docs/testing/text-coverage.md).");
        }
        DictionaryIndex index;
        try (var connection = TargetDatabase.connect(null)) {
            index = DictionaryIndex.from(connection);
        }

        WordCounter all = new WordCounter();
        List<SourceStat> sources = new ArrayList<>();
        for (Path file : files(texts)) {
            WordCounter counter = new WordCounter();
            counter.add(read(file));
            sources.add(statOf(name(file), counter, index));
            all.addAll(counter);
        }

        List<Unknown> unknown = unknown(all, index);
        print(index, all, sources, unknown);
        printDialectPairs(index);
        Path report = texts.resolveSibling(UNKNOWN_FILE);
        compareWithPrevious(report, unknown);
        write(report, unknown);
        System.out.printf("%nНенайденное выписано в %s%n", report.toAbsolutePath());
    }

    private static List<Unknown> unknown(WordCounter all, DictionaryIndex index) {
        List<Unknown> unknown = new ArrayList<>();
        all.uses().forEach((spelling, use) -> {
            if (!index.contains(spelling)) {
                unknown.add(new Unknown(spelling, use.occurrences(), reasonOf(spelling, use, index)));
            }
        });
        unknown.sort(Comparator.comparingInt(Unknown::occurrences).reversed()
                .thenComparing(Unknown::spelling));
        return unknown;
    }

    private static Reason reasonOf(String spelling, WordUse use, DictionaryIndex index) {
        if (use.looksProperName()) {
            return Reason.PROPER_NAME;
        }
        if (spelling.indexOf('’') >= 0 || spelling.indexOf('\'') >= 0
                || spelling.indexOf('′') >= 0) {
            return Reason.ELISION;
        }
        if (spelling.indexOf('-') >= 0
                && Stream.of(spelling.split("-")).allMatch(index::contains)) {
            return Reason.HYPHEN;
        }
        int stem = index.commonPrefixLength(spelling);
        if (stem >= MIN_STEM && spelling.length() - stem <= MAX_ENDING) {
            return Reason.MISSING_FORM;
        }
        if (spelling.length() < MIN_STEM) {
            return Reason.SHORT;
        }
        return Reason.UNRECOGNIZED;
    }

    private static SourceStat statOf(String name, WordCounter counter, DictionaryIndex index) {
        int foundOccurrences = 0;
        int foundSpellings = 0;
        for (var use : counter.uses().entrySet()) {
            if (index.contains(use.getKey())) {
                foundOccurrences += use.getValue().occurrences();
                foundSpellings++;
            }
        }
        return new SourceStat(name, counter.occurrences(), counter.uses().size(),
                foundOccurrences, foundSpellings);
    }

    private static void print(DictionaryIndex index, WordCounter all,
                              List<SourceStat> sources, List<Unknown> unknown) {
        int foundOccurrences = sources.stream().mapToInt(SourceStat::foundOccurrences).sum();
        int spellings = all.uses().size();
        int foundSpellings = spellings - unknown.size();

        System.out.println("=== Покрытие живого текста словарём ===");
        System.out.printf("Источников: %d, слов: %d, разных написаний: %d%n",
                sources.size(), all.occurrences(), spellings);
        System.out.printf("В указателе написаний (с латиницей): %d%n%n", index.size());

        System.out.printf("  %-30s %8s %8s %9s %9s%n",
                "источник", "слов", "разных", "найдено", "разных");
        for (SourceStat source : sources) {
            System.out.printf("  %-30s %8d %8d %8.1f%% %8.1f%%%n",
                    source.name(), source.occurrences(), source.spellings(),
                    percent(source.foundOccurrences(), source.occurrences()),
                    percent(source.foundSpellings(), source.spellings()));
        }

        System.out.println("\n--- Итог ---");
        System.out.printf("  найдено вхождений:        %7d из %7d  (%.1f%%)%n",
                foundOccurrences, all.occurrences(),
                percent(foundOccurrences, all.occurrences()));
        System.out.printf("  найдено разных написаний: %7d из %7d  (%.1f%%)%n",
                foundSpellings, spellings, percent(foundSpellings, spellings));

        System.out.println("\n--- Ненайденное по причинам ---");
        Map<Reason, int[]> byReason = new EnumMap<>(Reason.class);
        unknown.forEach(word -> {
            int[] counters = byReason.computeIfAbsent(word.reason(), key -> new int[2]);
            counters[0]++;
            counters[1] += word.occurrences();
        });
        System.out.printf("  %-26s %8s %10s %9s%n",
                "причина", "разных", "вхождений", "от всех слов");
        byReason.forEach((reason, counters) -> System.out.printf("  %-26s %8d %10d %8.2f%%%n",
                reason.title, counters[0], counters[1],
                percent(counters[1], all.occurrences())));

        System.out.printf("%n--- Самые частые ненайденные (до %d) ---%n", TOP_SIZE);
        unknown.stream().limit(TOP_SIZE).forEach(word -> System.out.printf(
                "  %-22s %5d  %s%n", word.spelling(), word.occurrences(), word.reason().title));

        System.out.printf("%n--- Примеры по причинам (до %d на причину) ---%n", SAMPLE_SIZE);
        for (Reason reason : Reason.values()) {
            List<String> samples = unknown.stream()
                    .filter(word -> word.reason() == reason)
                    .limit(SAMPLE_SIZE)
                    .map(word -> word.spelling() + " (" + word.occurrences() + ")")
                    .toList();
            if (!samples.isEmpty()) {
                System.out.printf("  %-26s %s%n", reason.title, String.join(", ", samples));
            }
        }
    }

    /**
     * Экавица и иекавица на выверенных парах: нужен ответ, знает ли указатель оба
     * написания одного слова. По тексту это не измерить — иекавское написание в нём
     * неотличимо от обычного слова.
     */
    private static void printDialectPairs(DictionaryIndex index) {
        System.out.println("\n--- Экавица и иекавица (выверенные пары) ---");
        int pairs = 0;
        int ekavianFound = 0;
        int ijekavianFound = 0;
        List<String> found = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String line : resourceLines(DIALECT_PAIRS)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.split("\t");
            pairs++;
            if (index.contains(fields[0])) {
                ekavianFound++;
            }
            if (index.contains(fields[1])) {
                ijekavianFound++;
                found.add(fields[1]);
            } else {
                missing.add(fields[1]);
            }
        }
        System.out.printf("  пар: %d; экавское написание найдено у %d, иекавское у %d%n",
                pairs, ekavianFound, ijekavianFound);
        if (!found.isEmpty()) {
            System.out.printf("  иекавское нашлось: %s%n", String.join(", ", found));
        }
        if (!missing.isEmpty()) {
            System.out.printf("  иекавского нет: %s%n",
                    String.join(", ", missing.subList(0, Math.min(SAMPLE_SIZE, missing.size()))));
        }
    }

    /**
     * Сравнение с прошлым прогоном: без него «стало лучше» остаётся мнением. Прошлого
     * файла нет — сравнивать не с чем, и об этом говорится прямо.
     */
    private static void compareWithPrevious(Path report, List<Unknown> unknown) {
        System.out.println("\n--- Против прошлого прогона ---");
        if (!Files.exists(report)) {
            System.out.printf("  %s не найден — это первый прогон%n", report);
            return;
        }
        Set<String> previous = new HashSet<>();
        for (String line : lines(report)) {
            if (!line.startsWith("#")) {
                previous.add(line.split("\t")[0]);
            }
        }
        Set<String> current = new HashSet<>();
        unknown.forEach(word -> current.add(word.spelling()));
        long appeared = current.stream().filter(word -> !previous.contains(word)).count();
        long gone = previous.stream().filter(word -> !current.contains(word)).count();
        System.out.printf("  было %d, стало %d: появилось %d, ушло %d%n",
                previous.size(), current.size(), appeared, gone);
    }

    private static void write(Path report, List<Unknown> unknown) {
        List<String> lines = new ArrayList<>();
        lines.add("# Ненайденные словарём слова живого текста: :importer:runTextCoverage");
        lines.add("# написание\tвхождений\tпричина");
        unknown.forEach(word -> lines.add("%s\t%d\t%s"
                .formatted(word.spelling(), word.occurrences(), word.reason().title)));
        try {
            Files.createDirectories(report.getParent());
            Files.write(report, lines);
        } catch (IOException e) {
            throw new UncheckedIOException("Не пишется " + report.toAbsolutePath(), e);
        }
    }

    private static List<Path> files(Path texts) {
        try (var found = Files.list(texts)) {
            return found.filter(file -> file.getFileName().toString().endsWith(".txt"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается каталог " + texts.toAbsolutePath(), e);
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается " + file.toAbsolutePath(), e);
        }
    }

    private static List<String> resourceLines(String name) {
        try (var stream = Objects.requireNonNull(
                TextCoverageReport.class.getResourceAsStream(name), name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается ресурс " + name, e);
        }
    }

    private static List<String> lines(Path file) {
        try {
            return Files.readAllLines(file);
        } catch (IOException e) {
            throw new UncheckedIOException("Не читается " + file.toAbsolutePath(), e);
        }
    }

    private static String name(Path file) {
        String fileName = file.getFileName().toString();
        return fileName.substring(0, fileName.length() - ".txt".length());
    }

    private static double percent(int part, int whole) {
        return whole == 0 ? 0 : 100.0 * part / whole;
    }

    private TextCoverageReport() {
    }
}

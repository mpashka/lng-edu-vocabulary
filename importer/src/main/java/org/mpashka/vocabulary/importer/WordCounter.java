// @tag:text-coverage
package org.mpashka.vocabulary.importer;

import org.mpashka.vocabulary.core.Serbian;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Разбор текста на слова со счётом употреблений.
 *
 * <p>Написание приводится к тому же виду, в котором лежит указатель поиска: нижний
 * регистр без знаков ударения. Вместе со счётчиком запоминается, в каком виде слово
 * встречалось, — по этому отличается имя собственное от обычного слова.
 */
final class WordCounter {

    private static final Pattern WORD = Pattern.compile("\\p{L}+(?:[-’'′]\\p{L}+)*");

    /**
     * Знаки, после которых заглавная буква ничего не значит: начало предложения,
     * открывающая кавычка, реплика с тире. Перевод строки — тоже начало: в песне и
     * в стихах каждая строка начинается с заглавной.
     */
    private static final String SENTENCE_BOUNDARY = ".!?…:;«»\"'“„‚‘—–-()[]*";

    private final Map<String, WordUse> uses = new LinkedHashMap<>();
    private int occurrences;

    void add(String text) {
        String plain = Serbian.stripCombiningAccents(text);
        Matcher matcher = WORD.matcher(plain);
        while (matcher.find()) {
            String word = matcher.group();
            boolean capitalized = Character.isUpperCase(word.charAt(0));
            boolean sentenceStart = isSentenceStart(plain, matcher.start());
            uses.computeIfAbsent(word.toLowerCase(), key -> new WordUse())
                    .count(capitalized && !sentenceStart, !capitalized);
            occurrences++;
        }
    }

    void addAll(WordCounter other) {
        other.uses.forEach((word, use) -> uses.computeIfAbsent(word, key -> new WordUse())
                .addAll(use));
        occurrences += other.occurrences;
    }

    /** Написание → как оно употреблялось; порядок — первой встречи в тексте. */
    Map<String, WordUse> uses() {
        return uses;
    }

    int occurrences() {
        return occurrences;
    }

    private static boolean isSentenceStart(String text, int start) {
        for (int i = start - 1; i >= 0; i--) {
            char ch = text.charAt(i);
            if (ch == '\n') {
                return true;
            }
            if (!Character.isWhitespace(ch)) {
                return SENTENCE_BOUNDARY.indexOf(ch) >= 0;
            }
        }
        return true;
    }

    /** Сколько раз написание встретилось и в каком виде. */
    static final class WordUse {

        private int occurrences;
        private boolean capitalizedInside;
        private boolean lowercase;

        private void count(boolean capitalizedInside, boolean lowercase) {
            occurrences++;
            this.capitalizedInside |= capitalizedInside;
            this.lowercase |= lowercase;
        }

        private void addAll(WordUse other) {
            occurrences += other.occurrences;
            capitalizedInside |= other.capitalizedInside;
            lowercase |= other.lowercase;
        }

        int occurrences() {
            return occurrences;
        }

        /**
         * Похоже на имя собственное: встречалось с заглавной буквы внутри предложения
         * и ни разу со строчной.
         */
        boolean looksProperName() {
            return capitalizedInside && !lowercase;
        }
    }
}

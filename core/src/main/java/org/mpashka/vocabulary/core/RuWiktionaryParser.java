package org.mpashka.vocabulary.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Разбор русского викисловаря: ссылка южнославянской статьи на шаблон этимологии и сам шаблон.
 * Разметка у него своя, не как у англоязычного ({@link WiktionaryParser}): раздел языка —
 * {@code = {{-sr-}} =}, этимология — ссылка {@code {{этимология:бить|sr}}} на отдельную
 * страницу {@code Шаблон:этимология:бить}, где стоят праславянская и праиндоевропейская формы.
 * Имя шаблона — русское слово, к которому статья возводит сербское. Устройство и числа —
 * docs/implementation/word-roots-sources.md, «Русская сторона».
 */
// @tag:wiktionary @tag:word-roots
public final class RuWiktionaryParser {

    /** Префикс заголовка страницы шаблона этимологии. */
    public static final String TEMPLATE_PREFIX = "Шаблон:этимология:";

    /** Языки южнославянских разделов, которые читаются: у словаря одна лексика на всех. */
    private static final Pattern SECTION = Pattern.compile(
            "^=\\s*\\{\\{-(sr|hr|bs|sh|cnr)-}}\\s*=\\s*$(.*?)(?=^=[^=]|\\z)", Pattern.MULTILINE | Pattern.DOTALL);
    /** Пустая заготовка формы создания статьи — {@code {{этимология:|}}} — не ссылка. */
    private static final Pattern REFERENCE = Pattern.compile("\\{\\{этимология:([^|{}]+)");
    /** Омоним шаблона: {@code лук-2}. */
    private static final Pattern HOMONYM_SUFFIX = Pattern.compile("-\\d+$");
    private static final Pattern CYRILLIC_WORD = Pattern.compile("[\\p{IsCyrillic}\\p{M}]+");
    /** Цель ссылки без якоря: {@code [[*jьgra#Праславянский|…]]} — {@code *jьgra}. */
    private static final Pattern LINK = Pattern.compile("\\[\\[([^\\[\\]|#]*)(?:#[^\\[\\]|]*)?(?:\\|[^\\[\\]]*)?]]");
    private static final Pattern LATIN_LETTER = Pattern.compile("\\p{IsLatin}");
    /**
     * Праформы пишут латиницей, но набирают часто в русской раскладке: {@code *роltьnо}.
     * Двойник меняется на латинскую букву того же начертания; {@code ъ} и {@code ь} —
     * законные буквы праславянской записи и остаются.
     */
    private static final Map<Character, Character> LATIN_LOOKALIKES = Map.of(
            'а', 'a', 'е', 'e', 'о', 'o', 'р', 'p', 'с', 'c', 'х', 'x', 'у', 'y', 'і', 'i', 'к', 'k');
    /** Что отделяет первую форму от остального: {@code *wodor ([[*wedor]], …)}, {@code *a/*b}. */
    private static final Pattern FORM_END = Pattern.compile("[\\s,;/]");

    /** Раздел статьи и шаблон этимологии, на который он ссылается. */
    public record Reference(String sectionLanguage, String template) {

        /**
         * Русское слово — имя шаблона без номера омонима. Пусто, если имя не русское слово:
         * латинская праформа ({@code auferre}) или разбивка на морфемы ({@code орган-изм}).
         */
        public Optional<String> russianWord() {
            String word = HOMONYM_SUFFIX.matcher(template).replaceFirst("");
            return CYRILLIC_WORD.matcher(word).matches() ? Optional.of(word) : Optional.empty();
        }
    }

    /** Праформы из шаблона этимологии; со звёздочкой, как у англоязычного викисловаря. */
    public record Etymology(Optional<String> protoSlavic, Optional<String> protoIndoEuropean) {
    }

    private RuWiktionaryParser() {
    }

    /** Южнославянские разделы статьи, подряд; пустая строка — их нет. */
    public static String southSlavicSections(String text) {
        StringBuilder sections = new StringBuilder();
        // Matcher.results() на Android появился только в API 34, а словарь живёт с API 26.
        Matcher section = SECTION.matcher(text);
        while (section.find()) {
            sections.append(section.group());
        }
        return sections.toString();
    }

    /** Ссылки на шаблоны этимологии из южнославянских разделов статьи, по порядку и без повторов. */
    public static List<Reference> references(String text) {
        List<Reference> references = new ArrayList<>();
        Matcher section = SECTION.matcher(text);
        while (section.find()) {
            Matcher reference = REFERENCE.matcher(section.group(2));
            while (reference.find()) {
                Reference found = new Reference(section.group(1), reference.group(1).strip());
                if (!found.template().isEmpty() && !references.contains(found)) {
                    references.add(found);
                }
            }
        }
        return references;
    }

    /** Праформы шаблона: первые формы в {@code {{праслав|…}}} и {@code {{праиндоевр|…}}}. */
    public static Etymology etymology(String templateText) {
        return new Etymology(firstForm(templateText, "праслав"), firstForm(templateText, "праиндоевр"));
    }

    /**
     * Первая форма первого вхождения шаблона-пометы. Параметры с именем ({@code no=1})
     * пропускаются, второй позиционный — перевод ({@code *gʷei(w)o-|жить}) — не читается.
     */
    private static Optional<String> firstForm(String text, String template) {
        int start = text.indexOf("{{" + template + "|");
        if (start < 0) {
            return Optional.empty();
        }
        for (String parameter : positionalParameters(text, start + template.length() + 3)) {
            String form = linkTargets(parameter).strip();
            if (form.isEmpty()) {
                return Optional.empty();
            }
            Matcher end = FORM_END.matcher(form);
            String first = end.find() ? form.substring(0, end.start()) : form;
            if (!LATIN_LETTER.matcher(first).find()) {
                return Optional.empty();
            }
            return Optional.of((first.startsWith("*") ? "" : "*") + latinLookalikes(first));
        }
        return Optional.empty();
    }

    /**
     * Ссылки заменены целью: {@code [[*jьgra#Праславянский|игра]]} — {@code *jьgra}.
     * Matcher.replaceAll с функцией на Android появился только в API 34, а словарь живёт с
     * API 26; StringBuffer — потому что appendReplacement в StringBuilder тоже из API 34.
     */
    private static String linkTargets(String parameter) {
        Matcher link = LINK.matcher(parameter);
        StringBuffer targets = new StringBuffer();
        while (link.find()) {
            link.appendReplacement(targets, Matcher.quoteReplacement(link.group(1)));
        }
        link.appendTail(targets);
        return targets.toString();
    }

    private static String latinLookalikes(String form) {
        StringBuilder latin = new StringBuilder(form.length());
        form.chars().forEach(ch -> latin.append(LATIN_LOOKALIKES.getOrDefault((char) ch, (char) ch)));
        return latin.toString();
    }

    /** Параметры шаблона от {@code from} до закрывающих скобок; вложенные шаблоны и ссылки целы. */
    private static List<String> positionalParameters(String text, int from) {
        List<String> parameters = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        for (int i = from; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (depth == 0 && text.startsWith("}}", i)) {
                break;
            }
            if (text.startsWith("{{", i) || text.startsWith("[[", i)) {
                depth++;
                current.append(text, i, i + 2);
                i++;
            } else if (depth > 0 && (text.startsWith("}}", i) || text.startsWith("]]", i))) {
                depth--;
                current.append(text, i, i + 2);
                i++;
            } else if (depth == 0 && ch == '|') {
                parameters.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }
        parameters.add(current.toString());
        return parameters.stream().filter(p -> !p.matches("^\\s*[\\p{L}\\d]+\\s*=.*")).toList();
    }
}

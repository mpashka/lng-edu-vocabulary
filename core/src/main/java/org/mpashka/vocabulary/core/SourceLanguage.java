package org.mpashka.vocabulary.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Язык-источник связи: код викисловаря, русское название для пояснения и вид связи схемы.
 * Названы языки, которые викисловарь нашим словам действительно называет — замер в
 * docs/implementation/word-roots-sources.md, «Язык-источник».
 */
// @tag:word-roots
public record SourceLanguage(String code, String name, RootKind kind) {

    private static final Map<String, SourceLanguage> BY_CODE = new LinkedHashMap<>();

    static {
        add(RootKind.PROTO_SLAVIC, "sla-pro", "праславянский");
        add(RootKind.PROTO_INDO_EUROPEAN, "ine-pro", "праиндоевропейский");
        add(RootKind.PROTO_BALTO_SLAVIC, "ine-bsl-pro", "прабалтославянский");

        add(RootKind.RUSSIAN, "ru", "русский");
        add(RootKind.OLD_CHURCH_SLAVONIC, "cu", "старославянский");
        add(RootKind.SERBIAN, "sh", "сербохорватский");
        add(RootKind.SERBIAN, "ckm", "чакавский");
        add(RootKind.SLAVIC, "orv", "древнерусский");
        add(RootKind.SLAVIC, "uk", "украинский");
        add(RootKind.SLAVIC, "be", "белорусский");
        add(RootKind.SLAVIC, "cs", "чешский");
        add(RootKind.SLAVIC, "zlw-ocs", "древнечешский");
        add(RootKind.SLAVIC, "sk", "словацкий");
        add(RootKind.SLAVIC, "pl", "польский");
        add(RootKind.SLAVIC, "sl", "словенский");
        add(RootKind.SLAVIC, "bg", "болгарский");
        add(RootKind.SLAVIC, "mk", "македонский");
        add(RootKind.SLAVIC, "hsb", "верхнелужицкий");
        add(RootKind.SLAVIC, "dsb", "нижнелужицкий");
        add(RootKind.SLAVIC, "rsk", "паннонско-русинский");

        add(RootKind.GERMAN, "de", "немецкий");
        add(RootKind.GERMAN, "de-AT", "австрийский немецкий");
        add(RootKind.GERMAN, "gmh", "средневерхненемецкий");
        add(RootKind.GERMAN, "goh", "древневерхненемецкий");
        add(RootKind.GERMAN, "gem-pro", "прагерманский");
        add(RootKind.GERMAN, "gmw-pro", "празападногерманский");
        add(RootKind.GERMAN, "bar", "баварский");

        add(RootKind.TURKISH, "ota", "османско-турецкий");
        add(RootKind.TURKISH, "tr", "турецкий");
        add(RootKind.TURKISH, "trk", "тюркские");
        add(RootKind.TURKISH, "trk-pro", "пратюркский");

        add(RootKind.LATIN, "la", "латинский");
        add(RootKind.LATIN, "la-med", "средневековый латинский");
        add(RootKind.LATIN, "la-new", "новолатинский");
        add(RootKind.LATIN, "la-lat", "поздний латинский");
        add(RootKind.LATIN, "la-vul", "вульгарный латинский");

        add(RootKind.GREEK, "grc", "древнегреческий");
        add(RootKind.GREEK, "gkm", "средневековый греческий");
        add(RootKind.GREEK, "el", "новогреческий");

        add(RootKind.ROMANCE, "fr", "французский");
        add(RootKind.ROMANCE, "fro", "старофранцузский");
        add(RootKind.ROMANCE, "it", "итальянский");
        add(RootKind.ROMANCE, "vec", "венецианский");
        add(RootKind.ROMANCE, "dlm", "далматинский");
        add(RootKind.ROMANCE, "es", "испанский");
        add(RootKind.ROMANCE, "pt", "португальский");
        add(RootKind.ROMANCE, "ro", "румынский");
        add(RootKind.ROMANCE, "rup", "арумынский");

        add(RootKind.ENGLISH, "en", "английский");
        add(RootKind.ENGLISH, "ang", "древнеанглийский");

        add(RootKind.ARABIC, "ar", "арабский");
        add(RootKind.PERSIAN, "fa", "персидский");
        add(RootKind.PERSIAN, "fa-cls", "классический персидский");
        add(RootKind.PERSIAN, "pal", "среднеперсидский");
        add(RootKind.HUNGARIAN, "hu", "венгерский");

        add(RootKind.OTHER, "sq", "албанский");
        add(RootKind.OTHER, "lt", "литовский");
        add(RootKind.OTHER, "sa", "санскрит");
        add(RootKind.OTHER, "he", "иврит");
        add(RootKind.OTHER, "hbo", "библейский иврит");
        add(RootKind.OTHER, "nl", "нидерландский");
        add(RootKind.OTHER, "got", "готский");
        add(RootKind.OTHER, "sga", "древнеирландский");
        add(RootKind.OTHER, "ja", "японский");
        add(RootKind.OTHER, "non", "древнескандинавский");
        add(RootKind.OTHER, "da", "датский");
        add(RootKind.OTHER, "lv", "латышский");
        add(RootKind.OTHER, "prg", "прусский");
        add(RootKind.OTHER, "cel-pro", "пракельтский");
        add(RootKind.OTHER, "sqj-pro", "праалбанский");
        add(RootKind.OTHER, "hy", "армянский");
        add(RootKind.OTHER, "os", "осетинский");
        add(RootKind.OTHER, "ae", "авестийский");
        add(RootKind.OTHER, "ur", "урду");
        add(RootKind.OTHER, "hi", "хинди");
        add(RootKind.OTHER, "ms", "малайский");
        add(RootKind.OTHER, "akk", "аккадский");
        add(RootKind.OTHER, "egy", "египетский");
    }

    private static void add(RootKind kind, String code, String name) {
        BY_CODE.put(code, new SourceLanguage(code, name, kind));
    }

    /** Язык по коду викисловаря; код незнаком — вид {@link RootKind#OTHER}, названием сам код. */
    public static SourceLanguage of(String code) {
        return BY_CODE.getOrDefault(code, new SourceLanguage(code, "язык викисловаря " + code, RootKind.OTHER));
    }
}

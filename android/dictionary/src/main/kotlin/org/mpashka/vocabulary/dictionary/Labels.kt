package org.mpashka.vocabulary.dictionary

import org.mpashka.vocabulary.core.Form

/**
 * Вид подписи падежей и прочих помет — настройка «Названия падежей». Одна на весь показ: список
 * найденного и карточка не могут подписать один и тот же падеж по-разному.
 *
 * @tag:android @tag:word-forms
 */
enum class FormLabels(val title: String) {
    BOTH("по-сербски и по-русски"),
    RUSSIAN("по-русски"),
    SERBIAN("по-сербски"),
    CODE("грамматические коды"),
    ;

    companion object {
        val DEFAULT = BOTH

        /** Сохранённый выбор; чужое или испорченное значение равно ненастроенному. */
        fun of(name: String?): FormLabels = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Приписка у ударения формы: [name] рядом с формой, [url] — статья источника, если она есть. */
data class AccentNote(val name: String, val url: String?, val hint: String)

private val PART_OF_SPEECH = mapOf(
    "NOUN" to "существительное",
    "VERB" to "глагол",
    "ADJECTIVE" to "прилагательное",
    "ADVERB" to "наречие",
    "PRONOUN" to "местоимение",
    "NUMERAL" to "числительное",
    "INTERJECTION" to "междометие",
    "CONJUNCTION" to "союз",
    "PREPOSITION" to "предлог",
    "PARTICLE" to "частица",
)

/**
 * Состояния статьи, которые несут сведения. `IMPORTED` в перечне нет вовсе: его носят 46 864
 * статьи из 47 019, и пометка, стоящая всегда, приучает не смотреть в то место, где однажды
 * появится важная.
 */
private val NOTABLE_STATUS = mapOf(
    "NO_TRANSLATION" to "нет перевода",
    "AWAITING_REVIEW" to "ждёт проверки",
    "COMPLETE" to "полностью обработано",
)

private val CASE_RUSSIAN = mapOf(
    "nom" to "именительный", "gen" to "родительный", "dat" to "дательный", "acc" to "винительный",
    "voc" to "звательный", "ins" to "творительный", "loc" to "местный",
)

private val CASE_SERBIAN = mapOf(
    "nom" to "Nominativ", "gen" to "Genitiv", "dat" to "Dativ", "acc" to "Akuzativ",
    "voc" to "Vokativ", "ins" to "Instrumental", "loc" to "Lokativ",
)

private val NUMBER_RUSSIAN = mapOf("sg" to "единственное число", "pl" to "множественное число")
private val NUMBER_SHORT = mapOf("sg" to "ед. ч.", "pl" to "мн. ч.")
private val NUMBER_SERBIAN = mapOf("sg" to "jednine", "pl" to "množine")

/** Пометы, которые падежом не описываются: по-русски и по-сербски. */
private val WHOLE = mapOf(
    "praes.1sg" to ("настоящее время, 1-е лицо единственного числа" to "Prezent"),
    "inf" to ("инфинитив" to "Infinitiv"),
    "adj" to ("форма прилагательного" to "Pridev"),
    "nom.sg.вариант" to ("вариант ударения заглавного слова" to "Nominativ jednine"),
)

private val ROOT_KIND = mapOf(
    "RUSSIAN" to "Русский корень",
    "SERBIAN" to "Сербский корень",
    "PROTO_SLAVIC" to "Праславянский корень",
    "PROTO_INDO_EUROPEAN" to "Праиндоевропейский корень",
    "PROTO_BALTO_SLAVIC" to "Прабалтославянский корень",
    "OLD_CHURCH_SLAVONIC" to "Старославянский",
    "SLAVIC" to "Другой славянский",
    "LATIN" to "Латинский",
    "GREEK" to "Греческий",
    "ROMANCE" to "Романские",
    "GERMAN" to "Немецкий",
    "ENGLISH" to "Английский",
    "TURKISH" to "Турецкий",
    "ARABIC" to "Арабский",
    "PERSIAN" to "Персидский",
    "HUNGARIAN" to "Венгерский",
    "OTHER" to "Другой родственный корень",
)

private val LINKED_ACCENT_SOURCE = mapOf(
    "WIKTIONARY" to ("викисловарь" to "Ударение взято из викисловаря (CC BY-SA) — открыть статью"),
    "HJP" to ("HJP" to "Ударение взято из Hrvatski jezični portal — хорватская норма," +
        " у сербской возможны расхождения. Открыть статью"),
)

private const val RULES_ACCENT = "RULES"

private const val RULES_ACCENT_HINT =
    "В словаре ударение этой формы не напечатано: поставлен тон основы. Сверка с викисловарём — 98,6 %"

/** Часть речи по-русски; пусто, когда код неизвестен или его нет. */
fun partOfSpeechName(code: String?): String = PART_OF_SPEECH[code] ?: ""

/** Состояние статьи, когда оно несёт сведения; на норме словаря — `null`. */
fun statusNote(status: String?): String? = NOTABLE_STATUS[status]

/** Незакрытый языковой пробел статьи — с причиной; у проверенной статьи `null`. */
fun reviewWarning(card: WordCard): String? = if (!card.needsLanguageReview) {
    null
} else {
    "В этой статье осталось незакрытое: ${card.reviewReason ?: "сказано только, что проверка не закончена"}." +
        " Показанное берите с оговоркой — пробел закрывается внешним источником."
}

/** Помета по-русски: `gen.sg` → «родительный падеж, единственное число». */
fun formName(grammar: String?): String = WHOLE[grammar]?.first ?: caseName(grammar) { case, number ->
    val numberName = NUMBER_RUSSIAN[number]
    "${CASE_RUSSIAN[case]} падеж${if (numberName == null) "" else ", $numberName"}"
}

/** Помета по-русски коротко: `gen.sg` → «родительный, ед. ч.» — для подписей и таблиц. */
fun formNameShort(grammar: String?): String = WHOLE[grammar]?.first ?: caseName(grammar) { case, number ->
    val numberName = NUMBER_SHORT[number]
    "${CASE_RUSSIAN[case]}${if (numberName == null) "" else ", $numberName"}"
}

/** Помета по-сербски: `gen.sg` → «Genitiv jednine». Так подписаны формы в учебниках. */
fun formNameSerbian(grammar: String?): String = WHOLE[grammar]?.second ?: caseName(grammar) { case, number ->
    val numberName = NUMBER_SERBIAN[number]
    "${CASE_SERBIAN[case]}${if (numberName == null) "" else " $numberName"}"
}

/** Подпись формы в выбранном виде — один владелец всех подписей падежей. */
fun formLabel(grammar: String?, labels: FormLabels): String = when {
    grammar.isNullOrEmpty() -> "форма"
    labels == FormLabels.CODE -> grammar
    labels == FormLabels.RUSSIAN -> formNameShort(grammar)
    labels == FormLabels.SERBIAN -> formNameSerbian(grammar)
    else -> {
        val serbian = formNameSerbian(grammar)
        val russian = formNameShort(grammar)
        if (serbian == russian) serbian else "$serbian · $russian"
    }
}

/**
 * Чем объясняется попадание слова в список найденного. Падеж здесь всегда по-русски: строка нужна
 * тому, кто падежей ещё не знает, и выбор подписи в карточке её не отменяет.
 */
fun foundByForm(form: Form): String {
    val name = formName(form.grammar())
    return if (name.isEmpty()) "нашлось по форме ${form.value()}" else "нашлось по форме ${form.value()} — $name"
}

/** Вид корня по-русски; неизвестный код показывается как есть. */
fun rootName(kind: String): String = ROOT_KIND[kind] ?: kind

/**
 * Откуда ударение формы, если не из словаря: напечатанное в словаре не помечено ничем, как и
 * состояние статьи на норме. Источник со статьёй — ссылкой: это условие лицензии викисловаря
 * (CC BY-SA) и HJP.
 */
fun accentNote(form: WordForm): AccentNote? {
    val linked = LINKED_ACCENT_SOURCE[form.accentSource]
    return when {
        linked != null && form.accentUrl != null -> AccentNote(linked.first, form.accentUrl, linked.second)
        form.accentSource == RULES_ACCENT -> AccentNote("предположительно", null, RULES_ACCENT_HINT)
        else -> null
    }
}

/** Падежная помета вида `gen.sg`; у чужой пометы названия нет — показывается её код. */
private fun caseName(grammar: String?, name: (case: String, number: String?) -> String): String {
    if (grammar.isNullOrEmpty()) {
        return ""
    }
    val parts = grammar.split('.')
    return if (CASE_RUSSIAN.containsKey(parts[0])) name(parts[0], parts.getOrNull(1)) else grammar
}

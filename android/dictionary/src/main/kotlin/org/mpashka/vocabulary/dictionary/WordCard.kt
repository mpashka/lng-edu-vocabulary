package org.mpashka.vocabulary.dictionary

import org.mpashka.vocabulary.core.Form

/**
 * Найденное слово в списке поиска — как `PostgresDictionary.FoundWord` сайта.
 *
 * @param matchedForm форма, по которой слово нашлось; `null`, когда совпало само заглавное
 *                    слово или перевод
 * @tag:android
 */
data class FoundWord(
    val id: Long,
    val headword: String,
    val headwordPlain: String,
    val headwordLatin: String,
    val partOfSpeech: String,
    val status: String,
    val translations: List<String>,
    val matchedForm: Form?,
)

/**
 * Карточка слова — как `PostgresDictionary.WordCard` сайта.
 *
 * @tag:android
 */
data class WordCard(
    val id: Long,
    val name: String,
    val headword: String,
    val headwordLatin: String,
    val grammar: List<String>,
    val partOfSpeech: String,
    val senses: List<Sense>,
    val idioms: List<Example>,
    val forms: List<WordForm>,
    val roots: List<Root>,
    val status: String,
    val needsLanguageReview: Boolean,
    val reviewReason: String?,
    val homonymIndex: Int,
)

data class Sense(val number: Int?, val translations: List<String>, val examples: List<Example>)

data class Example(val serbian: String, val russian: String)

/**
 * @param rule ключ правила, породившего форму; `null` — форма не от правила
 * @param ruleType тип склонения, по которому получена форма
 * @param accentSource откуда ударение; `null` — ударения нет
 * @param accentUrl статья-источник ударения — условие лицензии викисловаря и HJP
 */
data class WordForm(
    val form: String,
    val grammar: String?,
    val source: String,
    val rule: String?,
    val ruleType: String?,
    val accentSource: String?,
    val accentUrl: String?,
)

data class Root(val kind: String, val value: String, val note: String?)

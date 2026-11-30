package org.mpashka.vocabulary.dictionary

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.SQLiteStatement
import org.mpashka.vocabulary.core.Form
import org.mpashka.vocabulary.core.Gender
import org.mpashka.vocabulary.core.NounDeclension
import org.mpashka.vocabulary.core.Serbian
import java.util.Locale

/**
 * База занята обновлением: оно перезаписывает её большими кусками и на это время не пускает
 * читателя. Словарь целый — поиск пройдёт, когда обновление закончится.
 */
class DictionaryBusyException(cause: Throwable) : IllegalStateException(
    "Словарь обновляется — поиск вернётся, когда обновление закончится", cause)

/**
 * Поиск и карточка слова по базе на телефоне — те же правила, что у `PostgresDictionary`
 * сайта в режиме по умолчанию (`alphabet=current`, `forms=true`), но по материализованным
 * колонкам выгрузки и указателям [DictionaryIndexes].
 *
 * Соединение не потокобезопасно: вызывающий обращается к словарю из одного потока.
 *
 * @tag:android @tag:word-forms
 */
class OfflineDictionary(private val connection: SQLiteConnection) {

    /**
     * Ищет по началу заглавного слова (кириллица и латиница), по началу любой словоформы и —
     * для запроса кириллицей — по подстроке русского перевода.
     *
     * Первыми идут слова, чьё заглавное слово начинается с запроса, — и для латиницы тоже.
     * Сайт поднимает только кириллицу: его `headword_latin` хранит ударение, и `voda` не
     * совпадает с `vòda`, — здесь сравнение идёт по `headword_latin_plain` без ударений.
     */
    fun search(query: String, limit: Int): List<FoundWord> = reading {
        val prefix = toPlain(query.trim())
        if (prefix.isEmpty()) {
            return@reading emptyList()
        }
        val cyrillic = prefix.codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.CYRILLIC }
        // Начало строки ищется диапазоном, а не like: like в SQLite без учёта регистра
        // только для ASCII и указателем пользуется лишь при особых настройках.
        val russian = if (cyrillic) {
            """
            union select s.word_id from translation_fts f
                join translation t on t.id = f.rowid
                join sense s on s.id = t.sense_id
            where f.text_plain like ?3
            """
        } else {
            ""
        }
        val found = connection.query("""
            select w.id, w.headword, w.headword_plain, w.headword_latin, w.part_of_speech, w.status
            from word w
            where w.id in (
                select id from word where headword_plain >= ?1 and headword_plain < ?2
                union select id from word where headword_latin_plain >= ?1 and headword_latin_plain < ?2
                union select word_id from word_form where form_plain >= ?1 and form_plain < ?2
                union select word_id from word_form where form_latin_plain >= ?1 and form_latin_plain < ?2
                $russian)
            order by case when w.headword_plain >= ?1 and w.headword_plain < ?2
                            or w.headword_latin_plain >= ?1 and w.headword_latin_plain < ?2 then 0 else 1 end,
                length(w.headword_plain), w.headword_plain
            limit ?4
            """, prefix, prefixUpperBound(prefix), "%$prefix%", limit) { row ->
            FoundWord(row.getLong(0), row.getText(1), row.getText(2), row.getText(3), row.getText(4),
                row.getText(5), emptyList(), null)
        }
        found.map { word ->
            word.copy(translations = firstTranslations(word.id), matchedForm = matchedForm(word, prefix))
        }
    }

    /** Слово и его омонимы — самостоятельные слова того же написания; пусто, если слова нет. */
    fun lookupById(id: Long): List<WordCard> = reading {
        val word = connection.query("$WORD_COLUMNS where id = ?", id, row = this::wordRow).firstOrNull()
            ?: return@reading emptyList()
        connection.query("$WORD_COLUMNS where headword_plain = ? order by homonym_index",
            word.headwordPlain, row = this::wordRow).map(this::card)
    }

    /**
     * Пока обновление держит базу, SQLite отказывает читателю кодом `SQLITE_BUSY`. Это не
     * поломка словаря, и падать от неё нельзя — отказ называется своим именем.
     */
    private inline fun <T> reading(body: () -> T): T = try {
        body()
    } catch (e: SQLiteException) {
        throw if (e.isBusy()) DictionaryBusyException(e) else e
    }

    /**
     * Форма, по которой слово нашлось, — только если само заглавное слово запросу не
     * отвечает: иначе объяснять нечего.
     */
    private fun matchedForm(word: FoundWord, prefix: String): Form? {
        if (toPlain(word.headwordPlain).startsWith(prefix) || toPlain(word.headwordLatin).startsWith(prefix)) {
            return null
        }
        return connection.query("""
            select grammar, coalesce(form, form_plain) from word_form
            where word_id = ?1
              and (form_plain >= ?2 and form_plain < ?3 or form_latin_plain >= ?2 and form_latin_plain < ?3)
            order by length(form_plain), grammar
            limit 1
            """, word.id, prefix, prefixUpperBound(prefix)) { Form(it.getTextOrNull(0), it.getText(1)) }
            .firstOrNull()
    }

    private fun firstTranslations(wordId: Long): List<String> = connection.query("""
        select t.text from translation t join sense s on s.id = t.sense_id
        where s.word_id = ? order by s.ordinal, t.ordinal limit $SEARCH_TRANSLATIONS
        """, wordId) { it.getText(0) }

    private fun card(word: WordRow): WordCard {
        val translations = translationsBySense(word.id)
        val examples = examplesBySense(word.id)
        val senses = connection.query("select id, number from sense where word_id = ? order by ordinal", word.id) {
            val senseId = it.getLong(0)
            Sense(it.getIntOrNull(1), translations[senseId].orEmpty(), examples[senseId].orEmpty())
        }
        val grammar = when (word.gender) {
            "MASCULINE" -> listOf("м")
            "FEMININE" -> listOf("ж")
            "NEUTER" -> listOf("с")
            else -> emptyList()
        }
        return WordCard(word.id, word.headwordPlain, word.headword, word.headwordLatin, grammar,
            word.partOfSpeech, senses, idioms(word.id), forms(word), roots(word.id), word.status,
            word.needsLanguageReview, word.reviewReason, word.homonymIndex)
    }

    private fun translationsBySense(wordId: Long): Map<Long, List<String>> = connection.query("""
        select s.id, t.text from translation t join sense s on s.id = t.sense_id
        where s.word_id = ? order by s.ordinal, t.ordinal
        """, wordId) { it.getLong(0) to it.getText(1) }
        .groupBy({ it.first }, { it.second })

    private fun examplesBySense(wordId: Long): Map<Long, List<Example>> = connection.query("""
        select sense_id, serbian, russian from example
        where word_id = ? and not is_idiom and sense_id is not null order by ordinal
        """, wordId) { it.getLong(0) to Example(it.getText(1), it.getText(2)) }
        .groupBy({ it.first }, { it.second })

    private fun idioms(wordId: Long): List<Example> = connection.query("""
        select serbian, russian from example where word_id = ? and is_idiom order by ordinal
        """, wordId) { Example(it.getText(0), it.getText(1)) }

    /** Формы из базы, дополненные правильной парадигмой существительного, как на сайте. */
    private fun forms(word: WordRow): List<WordForm> {
        val gender = word.gender?.let(Gender::valueOf).takeIf { word.partOfSpeech == "NOUN" }
        val ruleType = gender?.let { NounDeclension.typeOf(word.headword, it).name }
        val stored = connection.query("""
            select coalesce(form, form_plain), grammar, source, accent_source, accent_url from word_form
            where word_id = ? order by grammar, is_preferred desc, form_plain
            """, word.id) {
            val byRule = it.getText(2) == "RULES" && word.partOfSpeech == "NOUN"
            WordForm(it.getText(0), it.getTextOrNull(1), it.getText(2),
                if (byRule) NOUN_DECLENSION_RULE else null, if (byRule) ruleType else null,
                it.getTextOrNull(3), it.getTextOrNull(4))
        }
        if (gender == null) {
            return stored
        }
        val known = stored.mapTo(HashSet()) { it.grammar to Serbian.stripCombiningAccents(it.form) }
        val generated = NounDeclension.regularParadigm(word.headword, gender)
            .filter { known.add(it.grammar() to it.value()) }
            .map { WordForm(it.value(), it.grammar(), "RULES", NOUN_DECLENSION_RULE, ruleType, null, null) }
        return stored + generated
    }

    private fun roots(wordId: Long): List<Root> = connection.query(
        "select kind, value, note from word_root where word_id = ? order by kind, value", wordId,
    ) { Root(it.getText(0), it.getText(1), it.getTextOrNull(2)) }

    private class WordRow(
        val id: Long,
        val headword: String,
        val headwordPlain: String,
        val headwordLatin: String,
        val partOfSpeech: String,
        val gender: String?,
        val status: String,
        val needsLanguageReview: Boolean,
        val reviewReason: String?,
        val homonymIndex: Int,
    )

    private fun wordRow(row: SQLiteStatement) = WordRow(row.getLong(0), row.getText(1), row.getText(2),
        row.getText(3), row.getText(4), row.getTextOrNull(5), row.getText(6), row.getLong(7) != 0L,
        row.getTextOrNull(8), row.getLong(9).toInt())

    private companion object {
        const val SQLITE_BUSY = 5
        const val SEARCH_TRANSLATIONS = 6
        const val NOUN_DECLENSION_RULE = "noun-declension"
        const val WORD_COLUMNS = """
            select id, headword, headword_plain, headword_latin, part_of_speech, gender, status,
                   needs_language_review, review_reason, homonym_index
            from word
            """

        fun toPlain(text: String): String = Serbian.stripCombiningAccents(text).lowercase(Locale.ROOT)

        /** androidx.sqlite не отдаёт код ошибки полем — только в тексте: «Error code: 5, message: …». */
        fun SQLiteException.isBusy(): Boolean =
            message?.substringAfter("Error code: ", "")?.takeWhile(Char::isDigit)?.toIntOrNull() == SQLITE_BUSY

        /** Наименьшая строка больше всех строк, начинающихся с [prefix]. */
        fun prefixUpperBound(prefix: String): String {
            val last = prefix.codePointBefore(prefix.length)
            return prefix.substring(0, prefix.length - Character.charCount(last)) + String(Character.toChars(last + 1))
        }
    }
}

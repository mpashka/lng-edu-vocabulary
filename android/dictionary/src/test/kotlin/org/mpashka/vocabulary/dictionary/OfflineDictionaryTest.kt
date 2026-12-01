package org.mpashka.vocabulary.dictionary

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mpashka.vocabulary.core.Form
import kotlin.test.assertEquals

class OfflineDictionaryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun <T> withDictionary(body: (OfflineDictionary) -> T): T {
        val file = TestDumps.installed(folder.root.toPath().resolve("dictionary.sqlite"), 1, TestDumps.VERSION_1)
        return TestDumps.read(file) { body(OfflineDictionary(it)) }
    }

    @Test
    fun cyrillicHeadwordComesBeforeWordFoundByForm() = withDictionary { dictionary ->
        val found = dictionary.search("вода", 10)

        assertEquals(listOf("вода", "вод"), found.map { it.headwordPlain })
        assertEquals(null, found[0].matchedForm)
        assertEquals(Form("gen.sg", "вода"), found[1].matchedForm)
    }

    @Test
    fun latinQueryFindsByHeadwordWithoutAccents() = withDictionary { dictionary ->
        assertEquals(listOf("вода", "вод"), dictionary.search("Voda", 10).map { it.headwordPlain })
    }

    @Test
    fun wordFormFindsItsWord() = withDictionary { dictionary ->
        val found = dictionary.search("воде", 10)

        assertEquals(listOf("вода"), found.map { it.headwordPlain })
        assertEquals(Form("gen.sg", "во̀де"), found.single().matchedForm)
    }

    @Test
    fun russianTranslationIsMatchedAsSubstring() = withDictionary { dictionary ->
        val found = dictionary.search("лищ", 10)

        assertEquals(listOf("кућа"), found.map { it.headwordPlain })
        // Нашлось по переводу — объяснять в списке нечего, указателя формы нет.
        assertEquals(null, found.single().matchedForm)
    }

    @Test
    fun latinQueryDoesNotSearchTranslations() = withDictionary { dictionary ->
        assertEquals(emptyList(), dictionary.search("dom", 10))
    }

    @Test
    fun searchShowsTranslations() = withDictionary { dictionary ->
        assertEquals(listOf("дом", "жили́ще"), dictionary.search("кућа", 10).single().translations)
    }

    @Test
    fun cardHoldsSensesExamplesAndDeclension() = withDictionary { dictionary ->
        val card = dictionary.lookupById(1).single()

        assertEquals("во̀да", card.headword)
        assertEquals(listOf("ж"), card.grammar)
        assertEquals(listOf(Sense(null, listOf("вода́"), listOf(Example("пити воду", "пить воду")))), card.senses)
        assertEquals(listOf("во̀де"), card.forms.filter { it.grammar == "gen.sg" }.map { it.form })
        assertEquals(WordForm("води", "dat.sg", "RULES", "noun-declension", "FEMININE_A", null, null),
            card.forms.single { it.grammar == "dat.sg" })
    }

    @Test
    fun unknownIdGivesNoCard() = withDictionary { dictionary ->
        assertEquals(emptyList(), dictionary.lookupById(999))
    }
}

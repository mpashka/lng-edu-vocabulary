package org.mpashka.vocabulary.dictionary

import org.junit.Test
import org.mpashka.vocabulary.core.Form
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Образцы взяты из `frontend/src/labels.js` и правил `docs/specification/ui.md`: подписи на
 * телефоне и на сайте обязаны совпадать.
 */
class LabelsTest {

    @Test
    fun caseLabelFollowsTheSetting() {
        assertEquals("Dativ množine · дательный, мн. ч.", formLabel("dat.pl", FormLabels.BOTH))
        assertEquals("дательный, мн. ч.", formLabel("dat.pl", FormLabels.RUSSIAN))
        assertEquals("Dativ množine", formLabel("dat.pl", FormLabels.SERBIAN))
        assertEquals("dat.pl", formLabel("dat.pl", FormLabels.CODE))
    }

    @Test
    fun caseNameIsRussianWhereverTheCaseIsNamed() {
        assertEquals("родительный падеж, единственное число", formName("gen.sg"))
        assertEquals("местный падеж, множественное число", formName("loc.pl"))
        assertEquals("именительный", formNameShort("nom"))
    }

    @Test
    fun markWithoutCaseHasItsOwnName() {
        assertEquals("инфинитив", formName("inf"))
        assertEquals("Infinitiv · инфинитив", formLabel("inf", FormLabels.BOTH))
        assertEquals("настоящее время, 1-е лицо единственного числа", formName("praes.1sg"))
        assertEquals("Nominativ jednine", formNameSerbian("nom.sg.вариант"))
    }

    @Test
    fun unknownMarkIsShownAsItsCode() {
        assertEquals("abl.sg", formName("abl.sg"))
        assertEquals("abl.sg", formLabel("abl.sg", FormLabels.BOTH))
        assertEquals("форма", formLabel(null, FormLabels.BOTH))
        assertEquals("", formName(null))
    }

    @Test
    fun listSaysByWhichFormAndCaseTheWordWasFound() {
        assertEquals("нашлось по форме во́дама — дательный падеж, множественное число",
            foundByForm(Form("dat.pl", "во́дама")))
    }

    @Test
    fun formWithoutMarkIsStillNamedInTheList() {
        assertEquals("нашлось по форме водама", foundByForm(Form(null, "водама")))
    }

    @Test
    fun partOfSpeechIsRussianAndUnknownOneIsSilent() {
        assertEquals("существительное", partOfSpeechName("NOUN"))
        assertEquals("междометие", partOfSpeechName("INTERJECTION"))
        assertEquals("", partOfSpeechName("UNKNOWN"))
        assertEquals("", partOfSpeechName(null))
    }

    @Test
    fun statusIsSilentOnTheNormOfTheDictionary() {
        assertNull(statusNote("IMPORTED"))
        assertNull(statusNote(null))
        assertEquals("ждёт проверки", statusNote("AWAITING_REVIEW"))
        assertEquals("нет перевода", statusNote("NO_TRANSLATION"))
    }

    @Test
    fun languageGapIsNamedWithItsReason() {
        assertNull(reviewWarning(card(needsLanguageReview = false, reviewReason = null)))
        val warning = reviewWarning(card(needsLanguageReview = true, reviewReason = "нет ударения"))

        assertEquals("В этой статье осталось незакрытое: нет ударения." +
            " Показанное берите с оговоркой — пробел закрывается внешним источником.", warning)
    }

    @Test
    fun accentFromOutsideTheDictionaryCarriesLinkToItsSource() {
        val note = accentNote(form(accentSource = "WIKTIONARY", accentUrl = "https://ru.wiktionary.org/wiki/вода"))

        assertEquals("викисловарь", note?.name)
        assertEquals("https://ru.wiktionary.org/wiki/вода", note?.url)
        assertEquals("HJP", accentNote(form(accentSource = "HJP", accentUrl = "https://hjp.znanje.hr/x"))?.name)
    }

    @Test
    fun accentPutByRuleIsCalledAGuessAndTheDictionaryOneIsNotMarked() {
        assertEquals("предположительно", accentNote(form(accentSource = "RULES", accentUrl = null))?.name)
        assertNull(accentNote(form(accentSource = "DICTIONARY", accentUrl = null)))
        assertNull(accentNote(form(accentSource = null, accentUrl = null)))
    }

    @Test
    fun sourceWithoutItsArticleIsNotShownAsLink() {
        assertNull(accentNote(form(accentSource = "WIKTIONARY", accentUrl = null)))
    }

    @Test
    fun savedSettingIsKeptAndBrokenValueIsTheDefaultOne() {
        assertEquals(FormLabels.RUSSIAN, FormLabels.of("RUSSIAN"))
        assertEquals(FormLabels.BOTH, FormLabels.of(null))
        assertEquals(FormLabels.BOTH, FormLabels.of("по-русски"))
    }

    @Test
    fun rootKindIsRussianAndUnknownOneIsShownAsItsCode() {
        assertEquals("Праславянский корень", rootName("PROTO_SLAVIC"))
        assertEquals("Русский корень", rootName("RUSSIAN"))
        assertEquals("CELTIC", rootName("CELTIC"))
    }

    private fun card(needsLanguageReview: Boolean, reviewReason: String?) = WordCard(
        1, "вода", "во̀да", "vòda", emptyList(), "NOUN", emptyList(), emptyList(), emptyList(),
        emptyList(), "IMPORTED", needsLanguageReview, reviewReason, 0)

    private fun form(accentSource: String?, accentUrl: String?) =
        WordForm("во̀да", "nom.sg", "DICTIONARY", null, null, accentSource, accentUrl)
}

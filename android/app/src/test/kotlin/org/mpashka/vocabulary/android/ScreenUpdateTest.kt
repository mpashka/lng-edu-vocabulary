package org.mpashka.vocabulary.android

import org.junit.Test
import org.mpashka.vocabulary.dictionary.update.UpdatePlan
import kotlin.test.assertEquals

/** Обязательства из docs/specification/ui.md, «Оболочка телефона». */
class ScreenUpdateTest {
    private val search = Screen.Search("вода", emptyList(), null)
    private val noDictionary = Screen.NoDictionary(8_000_000, null)

    @Test
    fun goodUpdateSaysNothingOnSearch() {
        assertEquals(UpdateState.Idle, search.withUpdate(UpdateState.Done, installed = true).update())
        assertEquals(UpdateState.Idle, search.withUpdate(UpdateState.Idle, installed = true).update())
    }

    @Test
    fun runningUpdateIsSeenOnSearch() {
        val update = UpdateState.Running(1_000, 8_000)

        assertEquals(update, search.withUpdate(update, installed = true).update())
    }

    @Test
    fun refusedUpdateIsSeenOnSearch() {
        val update = UpdateState.Failed("Сайт словаря недоступен")

        assertEquals(update, search.withUpdate(update, installed = true).update())
    }

    @Test
    fun updateDoesNotTouchQueryFoundOrCard() {
        val screen = Screen.Search("вода", emptyList(), emptyList())

        val after = screen.withUpdate(UpdateState.Running(1, 2), installed = true)

        assertEquals(screen.copy(update = UpdateState.Running(1, 2)), after)
    }

    @Test
    fun firstDownloadShowsProgressInsteadOfOffer() {
        assertEquals(Screen.Downloading(1_000, 8_000),
            noDictionary.withUpdate(UpdateState.Running(1_000, 8_000), installed = false))
    }

    @Test
    fun firstDownloadEndsOnSearch() {
        assertEquals(Screen.Search("", emptyList(), null),
            Screen.Downloading(8_000, 8_000).withUpdate(UpdateState.Done, installed = true))
    }

    @Test
    fun endOfUpdateWithoutDictionaryKeepsTheScreen() {
        assertEquals(noDictionary, noDictionary.withUpdate(UpdateState.Done, installed = false))
    }

    @Test
    fun refusedFirstDownloadIsNamedWhereTheOfferWas() {
        assertEquals(Screen.NoDictionary(null, "Сайт словаря недоступен"),
            Screen.Downloading(0, 8_000).withUpdate(UpdateState.Failed("Сайт словаря недоступен"), installed = false))
    }

    @Test
    fun impossibleUpdateKeepsItsScreenWhileTheWorkRetries() {
        val cannot = Screen.CannotDownload(UpdatePlan.AppOutdated(2))

        assertEquals(cannot, cannot.withUpdate(UpdateState.Idle, installed = false))
    }

    private fun Screen.update(): UpdateState = (this as Screen.Search).update
}

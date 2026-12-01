package org.mpashka.vocabulary.android

import org.junit.Test
import org.mpashka.vocabulary.dictionary.update.UpdatePlan
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Обязательства из docs/specification/ui.md, «Оболочка телефона». */
class ScreenUpdateTest {
    private val search = Screen.Search("вода", emptyList(), null)
    private val noDictionary = Screen.NoDictionary(8_000_000, null)
    private val cannotDownload = Screen.CannotDownload(UpdatePlan.AppOutdated(2))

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
    fun refusedSearchIsSeenOnSearch() {
        val update = UpdateState.SearchFailed("Поиск не работает: database disk image is malformed")

        assertEquals(update, search.withUpdate(update, installed = true).update())
    }

    @Test
    fun updateDoesNotTouchQueryFoundOrCard() {
        val screen = Screen.Search("вода", emptyList(), OpenCard(41366, emptyList()))

        val after = screen.withUpdate(UpdateState.Running(1, 2), installed = true)

        assertEquals(screen.copy(update = UpdateState.Running(1, 2)), after)
    }

    @Test
    fun typedQueryAndOpenCardAreRemembered() {
        val screen = Screen.Search("вода", emptyList(), OpenCard(41366, emptyList()))

        assertEquals(SearchMemory("вода", 41366), screen.remember())
        assertEquals(SearchMemory("вода", null), screen.copy(card = null).remember())
    }

    @Test
    fun screenWithoutDictionaryHasNothingToRemember() {
        assertNull(Screen.Loading.remember())
        assertNull(noDictionary.remember())
        assertNull(Screen.Downloading(UpdateState.Queued).remember())
    }

    /** Приложение закрыли и открыли снова: словарь открылся — поиск вернулся с тем же запросом. */
    @Test
    fun dictionaryOpenedAfterRestartReturnsWithWhatWasTyped() {
        val screen = Screen.Loading.withUpdate(UpdateState.Done, installed = true, SearchMemory("вода", 41366))

        assertEquals(Screen.Search("вода", emptyList(), null), screen)
    }

    @Test
    fun firstDownloadShowsProgressInsteadOfOffer() {
        val update = UpdateState.Running(1_000, 8_000)

        assertEquals(Screen.Downloading(update), noDictionary.withUpdate(update, installed = false))
    }

    /** Работа ждёт сети — на экране это очередь, а не «скачиваю 0,0 МБ из 0,0 МБ». */
    @Test
    fun queuedDownloadIsNotCalledProgress() {
        assertEquals(Screen.Downloading(UpdateState.Queued),
            noDictionary.withUpdate(UpdateState.Queued, installed = false))
    }

    @Test
    fun firstDownloadEndsOnSearch() {
        assertEquals(Screen.Search("", emptyList(), null),
            Screen.Downloading(UpdateState.Running(8_000, 8_000)).withUpdate(UpdateState.Done, installed = true))
    }

    @Test
    fun endOfUpdateWithoutDictionaryKeepsTheScreen() {
        assertEquals(noDictionary, noDictionary.withUpdate(UpdateState.Done, installed = false))
    }

    @Test
    fun refusedFirstDownloadIsNamedWhereTheOfferWas() {
        assertEquals(Screen.NoDictionary(null, "Сайт словаря недоступен"),
            Screen.Downloading(UpdateState.Queued).withUpdate(UpdateState.Failed("Сайт словаря недоступен"),
                installed = false))
    }

    /** Причина, по которой скачать нельзя, уже на экране: отказ попытки не гонит экран туда и обратно. */
    @Test
    fun impossibleUpdateKeepsItsScreenOnRefusalAndWhenNothingHappens() {
        assertEquals(cannotDownload, cannotDownload.withUpdate(UpdateState.Idle, installed = false))
        assertEquals(cannotDownload, cannotDownload.withUpdate(UpdateState.Failed("Сайт недоступен"), installed = false))
    }

    @Test
    fun impossibleUpdateGivesWayToDictionaryWhenItArrives() {
        assertEquals(Screen.Search("", emptyList(), null),
            cannotDownload.withUpdate(UpdateState.Done, installed = true))
    }

    @Test
    fun offerIsSizeWhenKnownAndRetryAfterRefusal() {
        assertEquals(DownloadOffer.Download(8_000_000), noDictionary.offer())
        assertEquals(DownloadOffer.WaitingSize, Screen.NoDictionary(null, null).offer())
        assertEquals(DownloadOffer.TryAgain, Screen.NoDictionary(null, "Сайт словаря недоступен").offer())
    }

    private fun Screen.update(): UpdateState = (this as Screen.Search).update
}

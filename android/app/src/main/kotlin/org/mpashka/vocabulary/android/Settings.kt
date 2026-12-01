package org.mpashka.vocabulary.android

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.mpashka.vocabulary.dictionary.FormLabels

/**
 * Настройки показа: учётной записи у словаря нет, поэтому выбор живёт на самом устройстве.
 *
 * @tag:android
 */
class Settings(private val preferences: SharedPreferences) {
    private val labels = MutableStateFlow(FormLabels.of(preferences.getString(FORM_LABELS, null)))

    /** Вид подписи падежей — один на весь показ: и в карточке, и в списке найденного. */
    val formLabels: StateFlow<FormLabels> = labels

    fun chooseFormLabels(choice: FormLabels) {
        labels.value = choice
        preferences.edit().putString(FORM_LABELS, choice.name).apply()
    }

    private companion object {
        const val FORM_LABELS = "formLabels"
    }
}

package org.mpashka.vocabulary.android

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import org.junit.Test

class DictionaryViewModelTest {

    /**
     * Модель создаёт не наш код, а `SavedStateViewModelFactory`, и конструктор он ищет
     * отражением: не найдя `(Application, SavedStateHandle)`, он падает при открытии экрана, а
     * компилятор молчит. Пока проверки на устройстве нет, за этим следит отражение.
     */
    @Test
    fun modelIsBuiltByTheHarnessWithSavedState() {
        DictionaryViewModel::class.java.getConstructor(Application::class.java, SavedStateHandle::class.java)
    }
}

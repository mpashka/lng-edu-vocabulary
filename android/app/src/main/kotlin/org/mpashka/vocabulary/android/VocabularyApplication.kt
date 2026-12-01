package org.mpashka.vocabulary.android

import android.app.Application
import android.content.Context

/** @tag:android */
class VocabularyApplication : Application() {
    val dictionary: DictionaryRepository by lazy { DictionaryRepository(filesDir.toPath().resolve("dictionary")) }
    val settings: Settings by lazy { Settings(getSharedPreferences(SETTINGS, Context.MODE_PRIVATE)) }

    override fun onCreate() {
        super.onCreate()
        DictionaryUpdates.schedulePeriodic(this)
    }

    private companion object {
        const val SETTINGS = "vocabulary"
    }
}

package org.mpashka.vocabulary.android

import android.app.Application

/** @tag:android */
class VocabularyApplication : Application() {
    val dictionary: DictionaryRepository by lazy { DictionaryRepository(filesDir.toPath().resolve("dictionary")) }

    override fun onCreate() {
        super.onCreate()
        DictionaryUpdates.schedulePeriodic(this)
    }
}

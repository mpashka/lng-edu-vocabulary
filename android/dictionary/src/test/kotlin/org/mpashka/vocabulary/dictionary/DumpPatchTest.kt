package org.mpashka.vocabulary.dictionary

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DumpPatchTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun patchAppliedToVersion1GivesSameContentsAsFullVersion2() {
        val dictionary = TestDumps.installed(folder.root.toPath().resolve("dictionary.sqlite"), 1, TestDumps.VERSION_1)
        val patch = TestDumps.patch(folder.root.toPath().resolve("patch.sqlite"), 1, 2, TestDumps.PATCH_1_2)
        val expected = TestDumps.full(folder.root.toPath().resolve("full.sqlite"), 2, TestDumps.VERSION_2)

        TestDumps.read(dictionary) { DumpPatch.apply(it, patch.toString()) }

        assertEquals(TestDumps.contents(expected), TestDumps.contents(dictionary))
    }

    @Test
    fun translationIndexFollowsPatch() {
        val dictionary = TestDumps.installed(folder.root.toPath().resolve("dictionary.sqlite"), 1, TestDumps.VERSION_1)
        val patch = TestDumps.patch(folder.root.toPath().resolve("patch.sqlite"), 1, 2, TestDumps.PATCH_1_2)

        TestDumps.read(dictionary) { DumpPatch.apply(it, patch.toString()) }

        TestDumps.read(dictionary) { connection ->
            val dictionaryOffline = OfflineDictionary(connection)
            assertEquals(listOf("хлеб"), dictionaryOffline.search("хле", 10).map { it.headwordPlain })
            assertEquals(emptyList(), dictionaryOffline.search("жилище", 10))
        }
    }

    @Test
    fun patchForAnotherVersionIsRefusedAndLeavesDictionaryIntact() {
        val dictionary = TestDumps.installed(folder.root.toPath().resolve("dictionary.sqlite"), 1, TestDumps.VERSION_1)
        val patch = TestDumps.patch(folder.root.toPath().resolve("patch.sqlite"), 5, 6, TestDumps.PATCH_1_2)
        val before = TestDumps.contents(dictionary)

        val error = assertFailsWith<DumpPatch.MismatchException> {
            TestDumps.read(dictionary) { DumpPatch.apply(it, patch.toString()) }
        }

        assertEquals("Разница применяется к версии 5, а версия базы 1", error.message)
        assertEquals(before, TestDumps.contents(dictionary))
    }
}

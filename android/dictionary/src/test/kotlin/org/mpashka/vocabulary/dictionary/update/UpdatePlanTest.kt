package org.mpashka.vocabulary.dictionary.update

import org.junit.Test
import kotlin.test.assertEquals

class UpdatePlanTest {
    private val full = FullDump(7, "dict-0007.sqlite.gz", 1000, "f")
    private val patch56 = PatchDump(5, 6, "patch-0005-0006.sqlite.gz", 100, "a")
    private val patch67 = PatchDump(6, 7, "patch-0006-0007.sqlite.gz", 200, "b")

    private fun manifest(vararg patches: PatchDump, schemaVersion: Int = 1, fullSize: Long = 1000) =
        DumpManifest(schemaVersion, full.copy(size = fullSize), patches.toList())

    @Test
    fun noDictionaryDownloadsFull() {
        assertEquals(UpdatePlan.DownloadFull(full), UpdatePlan.of(manifest(patch56, patch67), null))
    }

    @Test
    fun sameVersionIsUpToDate() {
        assertEquals(UpdatePlan.UpToDate, UpdatePlan.of(manifest(), InstalledDictionary(7, 1)))
    }

    @Test
    fun chainSmallerThanFullIsApplied() {
        assertEquals(UpdatePlan.ApplyPatches(listOf(patch56, patch67)),
            UpdatePlan.of(manifest(patch67, patch56), InstalledDictionary(5, 1)))
    }

    @Test
    fun chainLargerThanFullGivesFull() {
        assertEquals(UpdatePlan.DownloadFull(full.copy(size = 250)),
            UpdatePlan.of(manifest(patch56, patch67, fullSize = 250), InstalledDictionary(5, 1)))
    }

    @Test
    fun brokenChainGivesFull() {
        assertEquals(UpdatePlan.DownloadFull(full), UpdatePlan.of(manifest(patch67), InstalledDictionary(5, 1)))
    }

    @Test
    fun cheaperOfTwoChainsIsChosen() {
        val direct = PatchDump(5, 7, "patch-0005-0007.sqlite.gz", 250, "c")

        assertEquals(UpdatePlan.ApplyPatches(listOf(direct)),
            UpdatePlan.of(manifest(patch56, patch67, direct), InstalledDictionary(5, 1)))
    }

    @Test
    fun dictionaryOfOlderSchemaDownloadsFull() {
        assertEquals(UpdatePlan.DownloadFull(full), UpdatePlan.of(manifest(patch67), InstalledDictionary(6, 0)))
    }

    @Test
    fun newerSchemaAsksToUpdateApp() {
        assertEquals(UpdatePlan.AppOutdated(2), UpdatePlan.of(manifest(schemaVersion = 2), InstalledDictionary(6, 1)))
    }

    @Test
    fun olderSchemaOnSiteIsRefusedWithNothingToDownload() {
        val plan = UpdatePlan.of(manifest(schemaVersion = 0), null)

        assertEquals(UpdatePlan.DumpOutdated(0), plan)
        assertEquals(0, plan.downloadSize)
    }

    @Test
    fun olderSchemaOnSiteLeavesInstalledDictionaryAlone() {
        assertEquals(UpdatePlan.DumpOutdated(0), UpdatePlan.of(manifest(schemaVersion = 0), InstalledDictionary(6, 1)))
    }
}

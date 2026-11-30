package org.mpashka.vocabulary.dictionary.update

import org.junit.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class DumpManifestTest {

    /** Пример описания выгрузок из docs/specification/dump.md. */
    private val fromSpecification = """
        {
          "schemaVersion": 1,
          "full": {"version": 7, "file": "dict-0007.sqlite.gz", "size": 8825018, "sha256": "ab"},
          "patches": [
            {"from": 5, "to": 6, "file": "patch-0005-0006.sqlite.gz", "size": 17408, "sha256": "cd"},
            {"from": 6, "to": 7, "file": "patch-0006-0007.sqlite.gz", "size": 2210, "sha256": "ef"}
          ]
        }
        """

    @Test
    fun descriptionOfSpecificationIsParsed() {
        val manifest = DumpManifest.parse(fromSpecification)

        assertEquals(1, manifest.schemaVersion)
        assertEquals(FullDump(7, "dict-0007.sqlite.gz", 8825018, "ab"), manifest.full)
        assertEquals(listOf(5, 6), manifest.patches.map { it.from })
    }

    @Test
    fun captivePortalPageIsRefusedAsUnreachableSite() {
        assertFailsWith<IOException> { DumpManifest.parse("<html><body>Войдите в сеть</body></html>") }
    }

    @Test
    fun descriptionWithoutFullDumpIsRefusedAsUnreachableSite() {
        assertFailsWith<IOException> { DumpManifest.parse("""{"schemaVersion": 1}""") }
    }
}

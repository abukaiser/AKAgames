package com.akagames.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateLogicTest {
    @Test fun comparesVersionsNumerically() {
        assertTrue(UpdateLogic.compareVersions("1.0.10", "1.0.9") > 0)
        assertTrue(UpdateLogic.compareVersions("1.0.2", "1.0.3") < 0)
        assertEquals(0, UpdateLogic.compareVersions("v1.0.3", "1.0.3"))
        assertEquals(0, UpdateLogic.compareVersions("1.0", "1.0.0"))
        assertEquals(0, UpdateLogic.compareVersions("1.0.3-debug", "1.0.3"))
        assertTrue(UpdateLogic.compareVersions("2.0.0", "1.9.9") > 0)
    }

    @Test fun cleansTagsAndSuffixes() {
        assertEquals("1.0.3", UpdateLogic.cleanVersion(" v1.0.3 "))
        assertEquals("1.0.3", UpdateLogic.baseVersion("1.0.3-debug"))
    }

    @Test fun prefersTheSignedApk() {
        val debug = ReleaseAsset("AKAgames-1.0.3-debug.apk", "d", 1)
        val signed = ReleaseAsset("AKAgames-1.0.3.apk", "s", 2)
        val bundle = ReleaseAsset("AKAgames-1.0.3.aab", "b", 3)
        assertEquals(signed, UpdateLogic.pickApk(listOf(bundle, debug, signed)))
        assertEquals(debug, UpdateLogic.pickApk(listOf(bundle, debug)))
        assertNull(UpdateLogic.pickApk(listOf(bundle)))
    }

    @Test fun parsesWhatsNew() {
        val notes = UpdateLogic.parseWhatsNew(
            """
            Intro text is ignored
            - so is a stray item
            ## 1.0.3
            - New menu
            - Updates

            ## v1.0.2
            - Bigger icon
            """.trimIndent(),
        )
        assertEquals(listOf(VersionNotes("1.0.3", listOf("New menu", "Updates")), VersionNotes("1.0.2", listOf("Bigger icon"))), notes)
    }

    @Test fun bundledWhatsNewStartsWithThisVersion() {
        val text = java.io.File("src/main/assets/whats_new.md").readText()
        val first = UpdateLogic.parseWhatsNew(text).first()
        val gradle = java.io.File("build.gradle.kts").readText()
        val versionName = Regex("versionName = \"([^\"]+)\"").find(gradle)!!.groupValues[1]
        assertEquals(versionName, first.version)
        assertTrue(first.items.isNotEmpty())
    }

    @Test fun formatsSizes() {
        assertEquals("1.5 MB", UpdateLogic.formatSize(1_572_864))
        assertEquals("820 KB", UpdateLogic.formatSize(820L * 1024))
        assertEquals("1 KB", UpdateLogic.formatSize(10))
    }
}

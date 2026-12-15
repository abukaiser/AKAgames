package com.akagames.app.update

import org.junit.Assert.assertFalse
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

    @Test fun onlyHttpsGitHubAddressesAreTrusted() {
        assertTrue(UpdateLogic.isTrustedUrl(AppUpdater.LATEST_MANIFEST_URL))
        assertTrue(UpdateLogic.isTrustedUrl(AppUpdater.LATEST_RELEASE_API))
        assertTrue(UpdateLogic.isTrustedUrl("https://github.com/abukaiser/AKAgames-releases/releases/download/v1.1.1/AKAgames-1.1.1.apk"))
        assertTrue(UpdateLogic.isTrustedUrl("https://objects.githubusercontent.com/github-production-release-asset/123?x=1"))
        assertTrue(UpdateLogic.isTrustedUrl("https://GitHub.com:443/x"))
        assertFalse(UpdateLogic.isTrustedUrl("http://github.com/abukaiser/AKAgames-releases/releases"))
        assertFalse(UpdateLogic.isTrustedUrl("https://github.com.evil.example/x.apk"))
        assertFalse(UpdateLogic.isTrustedUrl("https://evil.example/github.com/x.apk"))
        assertFalse(UpdateLogic.isTrustedUrl("https://github.com@evil.example/x.apk"))
        assertFalse(UpdateLogic.isTrustedUrl("https://user@github.com/x.apk"))
        assertFalse(UpdateLogic.isTrustedUrl("https://github.com:8443/x.apk"))
        assertFalse(UpdateLogic.isTrustedUrl("file:///sdcard/x.apk"))
        assertFalse(UpdateLogic.isTrustedUrl("javascript:alert(1)"))
        assertFalse(UpdateLogic.isTrustedUrl(""))
        assertFalse(UpdateLogic.isTrustedUrl("not a url"))
    }

    @Test fun anUpdateSignedBySomeoneElseIsRefused() {
        val mine = setOf("3e228a6d", "old-rotated-key")
        assertFalse(UpdateLogic.signedBySomeoneElse(mine, setOf("3e228a6d")))
        assertFalse(UpdateLogic.signedBySomeoneElse(mine, setOf("old-rotated-key")))
        assertTrue(UpdateLogic.signedBySomeoneElse(mine, setOf("attacker")))
        // Unreadable signatures are left to Android's installer, which enforces the same key itself.
        assertFalse(UpdateLogic.signedBySomeoneElse(mine, emptySet()))
        assertFalse(UpdateLogic.signedBySomeoneElse(emptySet(), setOf("attacker")))
    }

    @Test fun sendTheAppNeedsThePassword() {
        assertTrue(UpdateLogic.isSendAppPassword("5220"))
        assertTrue(UpdateLogic.isSendAppPassword(" 5220 "))
        assertFalse(UpdateLogic.isSendAppPassword(""))
        assertFalse(UpdateLogic.isSendAppPassword("522"))
        assertFalse(UpdateLogic.isSendAppPassword("52200"))
        assertFalse(UpdateLogic.isSendAppPassword("0000"))
    }

    @Test fun sendTheAppMessageCarriesTheLink() {
        val url = "https://github.com/abukaiser/AKAgames-releases/releases/download/v1.2.0/AKAgames-1.2.0.apk"
        val message = UpdateLogic.sendAppMessage(url)
        assertEquals("Android App Installation Link", UpdateLogic.SEND_APP_SUBJECT)
        assertTrue(message.startsWith("Hello,\n\nYou have been invited to install our Android application."))
        assertTrue(message.contains("download the latest available version of our Android application:\n\n$url\n\n"))
        assertTrue(message.contains("After downloading, open the APK file and follow the Android installation instructions."))
        assertTrue(message.endsWith("Thank you."))
    }
}

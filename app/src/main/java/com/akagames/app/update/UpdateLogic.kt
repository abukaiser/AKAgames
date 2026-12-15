package com.akagames.app.update

import java.util.Locale

/** One downloadable file of a release. */
data class ReleaseAsset(val name: String, val url: String, val sizeBytes: Long)

/** What changed in one version (from assets/whats_new.md or a release's latest.json). */
data class VersionNotes(val version: String, val items: List<String>)

/** The newest published release and the APK to install. */
data class ReleaseInfo(
    val version: String,
    val notes: List<String>,
    val apk: ReleaseAsset?,
    val pageUrl: String,
)

/**
 * Rules for "Check for updates", free of Android types so they are unit tested on the JVM.
 * The network, download and installer parts are in [AppUpdater].
 */
object UpdateLogic {

    /** Negative if [a] is older than [b], 0 if equal, positive if newer. "1.0.10" > "1.0.9". */
    fun compareVersions(a: String, b: String): Int {
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** "v1.0.2" -> "1.0.2". */
    fun cleanVersion(tag: String): String = tag.trim().removePrefix("v").removePrefix("V")

    /** "1.0.2-debug" -> "1.0.2". */
    fun baseVersion(versionName: String): String = cleanVersion(versionName).substringBefore('-')

    private fun parts(v: String): List<Int> =
        baseVersion(v).split('.').map { p -> p.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    /**
     * The APK to install: the signed build (AKAgames-1.0.3.apk) in preference to a debug build
     * (AKAgames-1.0.3-debug.apk), which Android would refuse as an update of a signed install.
     */
    fun pickApk(assets: List<ReleaseAsset>): ReleaseAsset? {
        val apks = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        return apks.firstOrNull { !it.name.contains("-debug", ignoreCase = true) } ?: apks.firstOrNull()
    }

    /** Sections of whats_new.md: "## 1.0.3" starts a version, "- text" is one change. */
    fun parseWhatsNew(text: String): List<VersionNotes> {
        val result = mutableListOf<VersionNotes>()
        var version: String? = null
        var items = mutableListOf<String>()
        fun flush() {
            version?.let { result += VersionNotes(it, items.toList()) }
        }
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.startsWith("## ") -> {
                    flush()
                    version = cleanVersion(line.removePrefix("## "))
                    items = mutableListOf()
                }
                line.startsWith("- ") && version != null -> items += line.removePrefix("- ").trim()
            }
        }
        flush()
        return result
    }

    /**
     * Hosts the updater may talk to: GitHub, where the releases are published, and the GitHub
     * download servers its links redirect to. Anything else, or plain http, is refused, so a
     * tampered latest.json can't send the app (or the browser) somewhere else.
     */
    val TRUSTED_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    /** True for an https address on one of [TRUSTED_HOSTS], without a user name or unusual port. */
    fun isTrustedUrl(url: String): Boolean {
        val uri = try { java.net.URI(url) } catch (e: java.net.URISyntaxException) { return false }
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.rawUserInfo == null &&
            (uri.port == -1 || uri.port == 443) &&
            uri.host?.lowercase(Locale.US) in TRUSTED_HOSTS
    }

    /** Downloads larger than this are refused: the app is a few megabytes. */
    const val MAX_APK_BYTES = 100L * 1024 * 1024

    /**
     * True when the downloaded APK is definitely signed by someone else: both sets of certificates
     * (SHA-256 digests, the installed app's including older certificates of a rotated key) could be
     * read and none of the download's is among the app's. If either can't be read on this phone, the
     * decision is left to Android's installer, which always refuses an update signed with another key.
     */
    fun signedBySomeoneElse(installed: Set<String>, downloaded: Set<String>): Boolean =
        installed.isNotEmpty() && downloaded.isNotEmpty() && downloaded.none { it in installed }

    /**
     * Settings > Updates > Send the App asks for this before it shares a download link. It keeps the
     * option from being used by accident; it is not a secret, since it ships inside the app.
     */
    const val SEND_APP_PASSWORD = "5220"

    fun isSendAppPassword(input: String): Boolean = input.trim() == SEND_APP_PASSWORD

    /** Subject of the shared message; e-mail apps use it, chat apps such as WhatsApp ignore it. */
    const val SEND_APP_SUBJECT = "Android App Installation Link"

    /** The shared message, with [apkUrl] (the latest release's APK) as its link. */
    fun sendAppMessage(apkUrl: String): String = """
        Hello,

        You have been invited to install our Android application.

        Please click the link below to download the latest available version of our Android application:

        $apkUrl

        After downloading, open the APK file and follow the Android installation instructions.

        Thank you.
    """.trimIndent()

    /** "1.4 MB" or "820 KB". */
    fun formatSize(bytes: Long): String =
        if (bytes >= 1_048_576) String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        else String.format(Locale.US, "%d KB", (bytes / 1024).coerceAtLeast(1))
}

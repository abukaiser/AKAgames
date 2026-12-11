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

    /** "1.4 MB" or "820 KB". */
    fun formatSize(bytes: Long): String =
        if (bytes >= 1_048_576) String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        else String.format(Locale.US, "%d KB", (bytes / 1024).coerceAtLeast(1))
}

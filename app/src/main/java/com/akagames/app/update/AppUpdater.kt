package com.akagames.app.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.akagames.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-app updates from this project's public GitHub releases, where the release workflow
 * publishes every version with a signed APK and a latest.json description.
 *
 * The app goes online only when the player taps "Check for updates" (there is no automatic check).
 * latest.json is fetched as an ordinary release download, which unlike api.github.com has no
 * 60-requests-per-hour limit; the API is the fallback for releases without it. The APK is saved in
 * the cache and handed to Android's installer, which always asks before updating and accepts only
 * an APK signed with the same key as the installed app.
 *
 * Needs INTERNET and REQUEST_INSTALL_PACKAGES. Remove this feature before a Google Play release:
 * Play updates apps itself and doesn't allow self-updating apps.
 */
class AppUpdater(private val context: Context) {

    private val updatesDir get() = File(context.cacheDir, "updates")
    private val prefs get() = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    /** Finds the latest release: latest.json first, the GitHub API as fallback. */
    suspend fun fetchLatest(): ReleaseInfo = withContext(Dispatchers.IO) {
        try {
            fetchManifest()
        } catch (e: java.net.UnknownHostException) {
            throw e // offline: the API won't answer either
        } catch (e: java.net.ConnectException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            fetchFromApi()
        }
    }

    /** latest.json: {"version": "1.0.3", "notes": ["…"], "assets": [{"name", "size", "url"}], "page": "…"}. */
    private fun fetchManifest(): ReleaseInfo {
        val json = JSONObject(get(LATEST_MANIFEST_URL, accept = "application/json"))
        val notesJson = json.optJSONArray("notes")
        val notes = (0 until (notesJson?.length() ?: 0)).map { notesJson!!.getString(it) }
        val assetsJson = json.getJSONArray("assets")
        val assets = (0 until assetsJson.length()).map { i ->
            val a = assetsJson.getJSONObject(i)
            ReleaseAsset(a.getString("name"), a.getString("url"), a.optLong("size"))
        }
        return ReleaseInfo(
            version = UpdateLogic.cleanVersion(json.getString("version")),
            notes = notes,
            apk = UpdateLogic.pickApk(assets),
            pageUrl = json.optString("page").ifEmpty { RELEASES_URL },
        )
    }

    /** The GitHub API (60 requests per hour per network address): for releases without latest.json. */
    private fun fetchFromApi(): ReleaseInfo {
        val json = JSONObject(get(LATEST_RELEASE_API, accept = "application/vnd.github+json"))
        val assetsJson = json.optJSONArray("assets")
        val assets = (0 until (assetsJson?.length() ?: 0)).map { i ->
            val a = assetsJson!!.getJSONObject(i)
            ReleaseAsset(a.getString("name"), a.getString("browser_download_url"), a.optLong("size"))
        }
        return ReleaseInfo(
            version = UpdateLogic.cleanVersion(json.getString("tag_name")),
            notes = emptyList(),
            apk = UpdateLogic.pickApk(assets),
            pageUrl = json.optString("html_url").ifEmpty { RELEASES_URL },
        )
    }

    private fun get(url: String, accept: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "AKAgames/${BuildConfig.VERSION_NAME}")
        }
        try {
            when (val code = conn.responseCode) {
                HttpURLConnection.HTTP_OK -> Unit
                HttpURLConnection.HTTP_NOT_FOUND -> throw UpdateException(UpdateException.Reason.NOT_FOUND)
                403, 429 -> throw UpdateException(UpdateException.Reason.RATE_LIMITED)
                else -> throw UpdateException(UpdateException.Reason.SERVER, code)
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun isNewer(release: ReleaseInfo): Boolean = UpdateLogic.compareVersions(release.version, BuildConfig.VERSION_NAME) > 0

    /**
     * Downloads the release's APK into the cache, reporting 0..1 to [onProgress]. Cancelling the
     * coroutine stops the download and deletes the partial file. Returns the checked APK.
     */
    suspend fun download(release: ReleaseInfo, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val asset = release.apk ?: throw UpdateException(UpdateException.Reason.NO_APK)
        updatesDir.mkdirs()
        val target = File(updatesDir, "AKAgames-update-${release.version}.apk")
        val partial = File(updatesDir, target.name + ".part")
        partial.delete()
        val conn = (URL(asset.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "AKAgames/${BuildConfig.VERSION_NAME}")
        }
        try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw UpdateException(UpdateException.Reason.SERVER, conn.responseCode)
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: asset.sizeBytes
            var written = 0L
            var lastReported = -1
            conn.inputStream.use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        written += n
                        if (total > 0) {
                            val percent = (written * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress((written.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            if (asset.sizeBytes > 0 && written != asset.sizeBytes) throw UpdateException(UpdateException.Reason.INCOMPLETE)
            // Make sure it really is AKAgames before handing it to the installer.
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageArchiveInfo(partial.path, 0)
                ?: throw UpdateException(UpdateException.Reason.NOT_THIS_APP)
            if (info.packageName != context.packageName) throw UpdateException(UpdateException.Reason.NOT_THIS_APP)
            target.delete()
            if (!partial.renameTo(target)) throw IOException("Could not save the download")
            onProgress(1f)
            target
        } catch (e: Throwable) {
            partial.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    /** False until the player allows AKAgames under Android's "Install unknown apps". */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Opens Android's "Install unknown apps" switch for AKAgames. */
    fun openInstallPermission(): Boolean =
        start(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))

    /** Opens Android's installer for [apk] ("Do you want to update this app?"). */
    fun install(apk: File): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return start(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    /** Opens the releases page in the browser (when a release has no APK). */
    fun openReleasePage(url: String = RELEASES_URL): Boolean = start(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    /**
     * Called once at start. If this version is newer than the one that ran last time, deletes the
     * downloaded update and returns the notes to show ("AKAgames was updated"). Null otherwise,
     * including the first run that records the version.
     */
    fun checkWhetherUpdated(): VersionNotes? {
        val current = BuildConfig.VERSION_NAME
        val last = prefs.getString(KEY_LAST_RUN_VERSION, "").orEmpty()
        if (last == current) return null
        updatesDir.deleteRecursively()
        prefs.edit().putString(KEY_LAST_RUN_VERSION, current).apply()
        if (last.isEmpty() || UpdateLogic.compareVersions(current, last) <= 0) return null
        val base = UpdateLogic.baseVersion(current)
        val items = versionHistory().firstOrNull { it.version == base }?.items.orEmpty()
        return VersionNotes(base, items)
    }

    /** Version history bundled with the app (assets/whats_new.md), newest first. */
    fun versionHistory(): List<VersionNotes> = try {
        UpdateLogic.parseWhatsNew(context.assets.open(WHATS_NEW_ASSET).bufferedReader().use { it.readText() })
    } catch (e: IOException) {
        emptyList()
    }

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    companion object {
        const val GITHUB_REPO = "abukaiser/AKAgames-releases"
        const val RELEASES_URL = "https://github.com/$GITHUB_REPO/releases"
        const val LATEST_MANIFEST_URL = "https://github.com/$GITHUB_REPO/releases/latest/download/latest.json"
        const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        private const val WHATS_NEW_ASSET = "whats_new.md"
        private const val KEY_LAST_RUN_VERSION = "last_run_version"
    }
}

/** A failed check or download; the UI turns [reason] into a message. */
class UpdateException(val reason: Reason, val code: Int = 0) : IOException(reason.name) {
    enum class Reason { NOT_FOUND, RATE_LIMITED, SERVER, NO_APK, INCOMPLETE, NOT_THIS_APP }
}

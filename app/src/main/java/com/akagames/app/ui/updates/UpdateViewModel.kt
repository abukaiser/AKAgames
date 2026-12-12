package com.akagames.app.ui.updates

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.akagames.app.update.AppUpdater
import com.akagames.app.update.ReleaseInfo
import com.akagames.app.update.UpdateException
import com.akagames.app.update.VersionNotes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

/** Where "Check for updates" is. Shown by [UpdateDialog]. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latest: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val fraction: Float) : UpdateState
    /** Downloaded; [needsPermission] while Android's "Install unknown apps" is off for AKAgames. */
    data class ReadyToInstall(val release: ReleaseInfo, val apk: File, val needsPermission: Boolean) : UpdateState
    data class Failed(val message: String, val release: ReleaseInfo? = null) : UpdateState
}

/**
 * Activity-scoped state of the in-app update, so a download keeps running when Settings is
 * closed, and the "AKAgames was updated" notice after an update.
 */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val updater = AppUpdater(application)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state
    private var job: Job? = null

    private val _updatedTo = MutableStateFlow<VersionNotes?>(null)
    /** Set once after the app was updated: the notes to show. */
    val updatedTo: StateFlow<VersionNotes?> = _updatedTo

    init {
        viewModelScope.launch(Dispatchers.IO) { _updatedTo.value = updater.checkWhetherUpdated() }
    }

    fun dismissUpdatedNotice() {
        _updatedTo.value = null
    }

    fun versionHistory(): List<VersionNotes> = updater.versionHistory()

    fun check() {
        // A running download or a finished one waiting for the installer is shown as it is.
        when (_state.value) {
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.ReadyToInstall -> return
            else -> Unit
        }
        job?.cancel()
        _state.value = UpdateState.Checking
        job = viewModelScope.launch {
            _state.value = try {
                val release = updater.fetchLatest()
                if (updater.isNewer(release)) UpdateState.Available(release) else UpdateState.UpToDate(release.version)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(e)
            }
        }
    }

    fun download(release: ReleaseInfo) {
        if (release.apk == null) {
            if (!updater.openReleasePage(release.pageUrl)) toast("No browser found.")
            return
        }
        job?.cancel()
        _state.value = UpdateState.Downloading(release, 0f)
        job = viewModelScope.launch {
            try {
                val apk = updater.download(release) { f -> _state.value = UpdateState.Downloading(release, f) }
                _state.value = UpdateState.ReadyToInstall(release, apk, needsPermission = !updater.canInstall())
                install()
            } catch (e: CancellationException) {
                _state.value = UpdateState.Available(release)
                throw e
            } catch (e: Exception) {
                _state.value = failure(e, release)
            }
        }
    }

    fun cancelDownload() {
        job?.cancel()
    }

    /** Opens Android's installer, or first its "Install unknown apps" switch if that is still off. */
    fun install() {
        val s = _state.value as? UpdateState.ReadyToInstall ?: return
        if (!s.apk.exists()) {
            _state.value = UpdateState.Available(s.release)
            return
        }
        if (!updater.canInstall()) {
            _state.value = s.copy(needsPermission = true)
            updater.openInstallPermission()
            return
        }
        _state.value = s.copy(needsPermission = false)
        if (!updater.install(s.apk)) toast("Android's installer could not be opened.")
    }

    /** Back from Android's settings: notice that installing is now allowed. */
    fun onResume() {
        val s = _state.value as? UpdateState.ReadyToInstall ?: return
        if (s.needsPermission && updater.canInstall()) _state.value = s.copy(needsPermission = false)
    }

    /** Closing the dialog keeps a running download going (its progress shows when reopened). */
    fun dismiss() {
        when (_state.value) {
            is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.ReadyToInstall -> Unit
            else -> _state.value = UpdateState.Idle
        }
    }

    private fun failure(e: Exception, release: ReleaseInfo? = null): UpdateState.Failed = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException ->
            UpdateState.Failed("No internet connection. Connect to Wi-Fi or mobile data and try again.", release)
        is UpdateException -> when (e.reason) {
            UpdateException.Reason.NOT_FOUND -> UpdateState.Failed("No published version was found.", release)
            UpdateException.Reason.RATE_LIMITED -> UpdateState.Failed(
                "GitHub is limiting update checks on this network right now. Try again on another network, or in an hour.", release,
            )
            UpdateException.Reason.SERVER -> UpdateState.Failed("GitHub answered with error ${e.code}. Please try again.", release)
            UpdateException.Reason.NO_APK -> UpdateState.Failed("This version has no download for this phone.", release)
            UpdateException.Reason.INCOMPLETE -> UpdateState.Failed("The download was incomplete. Please try again.", release)
            UpdateException.Reason.NOT_THIS_APP -> UpdateState.Failed("The downloaded file is not AKAgames.", release)
            UpdateException.Reason.WRONG_SIGNATURE -> UpdateState.Failed("The downloaded file isn't signed by AKAgames, so it was not installed.", release)
            UpdateException.Reason.UNTRUSTED -> UpdateState.Failed("The update link doesn't point to the AKAgames releases on GitHub, so it was not used.", release)
        }
        else -> UpdateState.Failed("Something went wrong. Please try again.", release)
    }

    private fun toast(text: String) = Toast.makeText(getApplication(), text, Toast.LENGTH_LONG).show()
}

package com.example.updates

import android.app.Application
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class UpdatePhase { AVAILABLE, DOWNLOADING, VERIFYING, READY }

data class UpdateUiState(
    val release: AppRelease? = null,
    val phase: UpdatePhase = UpdatePhase.AVAILABLE,
    val progress: Int? = null,
    val message: String? = null,
    val promptInstall: Boolean = false,
) {
    val visible get() = release != null
    val busy get() = phase == UpdatePhase.DOWNLOADING || phase == UpdatePhase.VERIFYING
}

class AppUpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val downloads = ApkDownloads(application)
    private val source = GitHubReleaseSource(BuildConfig.PPV_UPDATE_REPOSITORY)
    private val mutableState = MutableStateFlow(UpdateUiState())
    val state = mutableState.asStateFlow()
    private var work: Job? = null
    private var nextCheck = 0L
    private var permissionResult: Boolean? = null

    fun onForeground() {
        if (downloads.consumePermissionWait()) {
            permissionResult = Build.VERSION.SDK_INT < 26 || getApplication<Application>().packageManager.canRequestPackageInstalls()
        }
        if (work?.isActive == true) return
        if (state.value.phase == UpdatePhase.READY) {
            applyPermissionResult()
            return
        }
        work = viewModelScope.launch {
            val saved = downloads.restore()
            if (saved != null && saved.release.versionCode > BuildConfig.VERSION_CODE) {
                monitor(saved)
                return@launch
            }
            if (saved != null) withContext(Dispatchers.IO) { downloads.discard() }
            if (System.currentTimeMillis() < nextCheck) return@launch
            try {
                val release = source.latest(BuildConfig.VERSION_CODE.toLong())
                mutableState.value = UpdateUiState(release)
                nextCheck = System.currentTimeMillis() + 6 * 60 * 60 * 1000L
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Checking is quiet; a network failure must not interrupt browsing or playback.
                Log.w("AppUpdates", "Could not check for an app update", error)
                nextCheck = System.currentTimeMillis() + 60_000L
            }
        }
    }

    fun update() {
        if (work?.isActive == true) return
        val current = state.value
        val release = current.release ?: return
        if (current.phase == UpdatePhase.READY) {
            downloads.requestPrompt(true)
            mutableState.value = current.copy(promptInstall = true, message = null)
            return
        }
        work = viewModelScope.launch {
            mutableState.value = current.copy(phase = UpdatePhase.DOWNLOADING, message = null)
            try {
                val download = withContext(Dispatchers.IO) { downloads.begin(release) }
                monitor(download)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed(release, error)
            }
        }
    }

    private suspend fun monitor(download: UpdateDownload) {
        try {
            mutableState.value = UpdateUiState(download.release, UpdatePhase.DOWNLOADING)
            while (true) {
                when (val status = withContext(Dispatchers.IO) { downloads.status(download) }) {
                    is DownloadStatus.Running -> mutableState.value = state.value.copy(progress = status.progress)
                    DownloadStatus.Complete -> {
                        mutableState.value = state.value.copy(phase = UpdatePhase.VERIFYING)
                        withContext(Dispatchers.IO) { downloads.prepare(download) }
                        mutableState.value = UpdateUiState(download.release, UpdatePhase.READY, promptInstall = downloads.promptRequested())
                        applyPermissionResult()
                        return
                    }
                }
                delay(750)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            withContext(Dispatchers.IO) { downloads.discard() }
            failed(download.release, error)
        }
    }

    private fun failed(release: AppRelease, error: Exception) {
        Log.w("AppUpdates", "App update failed", error)
        mutableState.value = UpdateUiState(release, message = if (error is IllegalStateException) error.message else "The update could not be downloaded. Check your connection and free storage, then retry.")
    }

    private fun applyPermissionResult() {
        val allowed = permissionResult ?: return
        permissionResult = null
        if (allowed) {
            downloads.requestPrompt(true)
            mutableState.value = state.value.copy(promptInstall = true, message = null)
        } else {
            mutableState.value = state.value.copy(promptInstall = false, message = "Allow installs from this app to install the update, then select Install update.")
        }
    }

    fun consumePrompt() {
        downloads.requestPrompt(false)
        mutableState.value = state.value.copy(promptInstall = false)
    }

    fun awaitingPermission() = downloads.awaitPermission(true)

    fun installIntent(): Intent = downloads.installIntent(checkNotNull(downloads.restore()))

    fun installFailed() {
        downloads.awaitPermission(false)
        mutableState.value = state.value.copy(message = "Your TV could not open the app installer. Select Install update to try again.")
    }

    fun dismissMessage() { mutableState.value = state.value.copy(message = null) }
}

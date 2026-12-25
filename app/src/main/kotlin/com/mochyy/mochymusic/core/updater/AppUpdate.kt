package com.mochyy.mochymusic.core.updater

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The one place the update lives: downloading, ready, waiting for the install permission, failed.
 * It has its own scope, so a download keeps going while screens come and go.
 */
object AppUpdate {
    sealed interface Phase {
        data object Idle : Phase
        data class Downloading(val release: GithubRelease, val bytes: Long, val total: Long) : Phase
        data class Ready(val release: GithubRelease, val file: File) : Phase
        data class NeedsPermission(val release: GithubRelease, val file: File) : Phase
        data class Failed(val release: GithubRelease, val reason: String) : Phase
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val state = MutableStateFlow<Phase>(Phase.Idle)
    val phase: StateFlow<Phase> = state.asStateFlow()

    private var job: Job? = null
    private var runId = 0
    private var waitingForPermission = false

    /** Starts the download, a second call while one runs does nothing. */
    @Synchronized
    fun start(context: Context, release: GithubRelease) {
        if (job?.isActive == true) return
        when (val now = state.value) {
            is Phase.Ready, is Phase.NeedsPermission -> if (releaseOf(now)?.version == release.version) return
            else -> Unit
        }
        val app = context.applicationContext
        val previous = job
        val run = ++runId
        state.value = Phase.Downloading(release, 0L, release.apkSizeBytes)
        job = scope.launch {
            // a cancelled download lets go of its partial file before the next one touches it
            previous?.join()
            var lastPublished = 0L
            val result = downloadApk(app, release, onProgress = {}, onBytes = { done, total ->
                // the bar moves at most four times a second
                val now = SystemClock.elapsedRealtime()
                if (now - lastPublished >= 250L || (total > 0 && done >= total)) {
                    lastPublished = now
                    publish(run, Phase.Downloading(release, done, total))
                }
            })
            publish(
                run,
                result.fold(
                    onSuccess = { Phase.Ready(release, it) },
                    onFailure = { Phase.Failed(release, it.message.orEmpty()) },
                ),
            )
        }
    }

    // a download that was cancelled or replaced has nothing left to say
    @Synchronized
    private fun publish(run: Int, phase: Phase) {
        if (run == runId) state.value = phase
    }

    /** Stops the download and goes back to the start. The partial file stays so it can pick up later. */
    @Synchronized
    fun cancel() {
        job?.cancel()
        runId++
        if (state.value is Phase.Downloading) state.value = Phase.Idle
    }

    /** Closes the ready, failed or permission card. An APK already downloaded stays for next time. */
    fun dismiss() {
        when (state.value) {
            is Phase.Ready, is Phase.NeedsPermission, is Phase.Failed -> state.value = Phase.Idle
            else -> Unit
        }
    }

    /** "Not now" on the permission sheet, back to the ready card. */
    fun permissionLater() {
        (state.value as? Phase.NeedsPermission)?.let { state.value = Phase.Ready(it.release, it.file) }
        waitingForPermission = false
    }

    /** When a valid APK of [release] is already downloaded, goes straight to ready. Runs off the main thread. */
    suspend fun restore(context: Context, release: GithubRelease) {
        if (state.value !is Phase.Idle || !isNewerThanInstalled(release.version)) return
        val app = context.applicationContext
        val file = withContext(Dispatchers.IO) {
            if (isDownloaded(app, release)) apkFileFor(app, release) else null
        } ?: return
        if (state.value is Phase.Idle) state.value = Phase.Ready(release, file)
    }

    /** Opens the system installer, or asks for the permission first. */
    fun install(activity: Activity) {
        val (release, file) = when (val now = state.value) {
            is Phase.Ready -> now.release to now.file
            is Phase.NeedsPermission -> now.release to now.file
            else -> return
        }
        val app = activity.applicationContext
        scope.launch {
            val valid = withContext(Dispatchers.IO) { ApkVerifier.verifyUpdateApk(app, file) }
            if (!valid) {
                runCatching { file.delete() }
                state.value = Phase.Failed(release, "verify")
                return@launch
            }
            if (!canInstallPackages(app)) {
                state.value = Phase.NeedsPermission(release, file)
                return@launch
            }
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.FileProvider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main) { runCatching { activity.startActivity(intent) } }
            state.value = Phase.Ready(release, file)
        }
    }

    /** The button on the permission sheet: opens android's page and waits for the person to come back. */
    fun askPermission(context: Context) {
        waitingForPermission = true
        requestInstallPermission(context)
    }

    /** Call on every resume. Back from settings with the permission given, the installer opens by itself, once. */
    fun onResume(activity: Activity) {
        if (!waitingForPermission) return
        waitingForPermission = false
        if (canInstallPackages(activity)) install(activity)
    }

    /** True on mobile data or any metered network. */
    fun isMetered(context: Context): Boolean =
        runCatching { context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(false)

    private fun releaseOf(phase: Phase): GithubRelease? = when (phase) {
        is Phase.Downloading -> phase.release
        is Phase.Ready -> phase.release
        is Phase.NeedsPermission -> phase.release
        is Phase.Failed -> phase.release
        Phase.Idle -> null
    }
}

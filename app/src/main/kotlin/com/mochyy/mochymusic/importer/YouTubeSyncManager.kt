// YouTubeSyncManager.kt

package com.mochyy.mochymusic.importer

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.LastFullSyncKey
import com.mochyy.mochymusic.constants.YtExcludeImportsKey
import com.mochyy.mochymusic.constants.YtPullHistoryKey
import com.mochyy.mochymusic.constants.YtSyncHoldKey
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.extensions.isInternetConnected
import com.mochyy.mochymusic.utils.SyncState
import com.mochyy.mochymusic.utils.SyncUtils
import com.mochyy.mochymusic.utils.dataStore
import com.mochyy.mochymusic.utils.get
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton
import com.mochyy.mochymusic.i18n.appText
import com.mochyy.mochymusic.i18n.appPlural

data class YtSyncState(
    val running: Boolean = false,
    val label: String = "",
    val message: String? = null,
    val canUndo: Boolean = false,
    val pendingCount: Int = 0,
    val lastSyncedAtSec: Long = 0L,
)

/** Manual YouTube Music integration actions; automatic library sync lives in [SyncUtils]. */
@Singleton
class YouTubeSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> Timber.e(e, "YouTube sync task failed") }
    )
    private var job: Job? = null

    private val _state = MutableStateFlow(YtSyncState())
    val state: StateFlow<YtSyncState> = _state.asStateFlow()

    val liveSyncState: StateFlow<SyncState> = syncUtils.syncState

    init {
        refreshMeta()
    }

    fun refreshMeta() {
        scope.launch {
            val lastSynced = runCatching { context.dataStore.get(LastFullSyncKey, 0L) }.getOrDefault(0L)
            _state.value = _state.value.copy(
                canUndo = SyncUndo.canUndo(context),
                pendingCount = syncUtils.pendingOperationsCount(),
                lastSyncedAtSec = lastSynced,
            )
        }
    }

    fun syncNow() = launchTask(appText(R.string.txt_syncing_with_youtube_music)) {
        requireOnlineAndSignedIn()
        context.dataStore.edit { it[YtSyncHoldKey] = false }
        syncUtils.performFullSyncSuspend(manual = true, includeHistory = false)
        if (context.dataStore.get(YtPullHistoryKey, true)) {
            setLabel(appText(R.string.txt_syncing_youtube_listening_history))
            val copied = syncUtils.pullYouTubeHistory(SyncUtils.HISTORY_PAGES_FULL, manual = true)
            if (copied == 0) {
                appText(R.string.txt_synced_your_youtube_music_library)
            } else {
                appPlural(R.plurals.txt_synced_new_plays, copied, copied)
            }
        } else {
            appText(R.string.txt_synced_your_likes_library_and)
        }
    }

    fun pullHistoryNow() = launchTask(appText(R.string.txt_syncing_youtube_listening_history)) {
        requireOnlineAndSignedIn()
        val copied = syncUtils.pullYouTubeHistory(SyncUtils.HISTORY_PAGES_FULL, manual = true)
        if (copied == 0) appText(R.string.txt_your_listening_history_is_already)
        else appPlural(R.plurals.txt_copied_new_plays, copied, copied)
    }

    fun undoLastSync(withYouTube: Boolean) = launchTask(appText(R.string.txt_undoing_the_last_sync)) {
        if (!SyncUndo.canUndo(context)) return@launchTask context.getString(R.string.yt_sync_undo_nothing)
        if (withYouTube) requireOnlineAndSignedIn()
        val failed = SyncUndo.undo(context, database, withYouTube)
        when {
            failed > 0 -> context.resources.getQuantityString(R.plurals.yt_sync_undo_failed, failed, failed)
            withYouTube -> context.getString(R.string.yt_sync_undo_done_both)
            else -> context.getString(R.string.yt_sync_undo_done_phone)
        }
    }

    suspend fun lostLikesCount(): Int = LostLikes.count(context, database)

    fun bringBackLikes() = launchTask(context.getString(R.string.yt_sync_lost_likes_running)) {
        val back = LostLikes.bringBack(context, database)
        if (back == 0) context.getString(R.string.yt_sync_lost_likes_none_body)
        else context.resources.getQuantityString(R.plurals.yt_sync_lost_likes_done, back, back)
    }

    fun uploadLocalPlaylists() = launchTask(appText(R.string.txt_uploading_playlists_to_youtube_music)) {
        requireOnlineAndSignedIn()
        val keepOffYouTube = context.dataStore.get(YtExcludeImportsKey, false)
        val locals = database.playlistsByNameAsc().first().filter {
            it.playlist.browseId == null && it.playlist.isEditable && !it.playlist.isLocal &&
                it.playlist.id != PlaylistEntity.LIKED_PLAYLIST_ID && it.playlist.id != PlaylistEntity.DOWNLOADED_PLAYLIST_ID &&
                !(keepOffYouTube && database.getImportedPlaylist(it.playlist.id)?.source?.let { s -> s != ImportSource.YOUTUBE_MUSIC.key } == true)
        }
        if (locals.isEmpty()) return@launchTask appText(R.string.txt_every_local_playlist_is_already)
        var created = 0
        val failed = mutableListOf<String>()
        locals.forEachIndexed { index, playlist ->
            setLabel(appText(R.string.txt_uploading, playlist.playlist.name, index + 1, locals.size))
            if (YouTubePlaylistMirror.mirror(context, database, playlist.playlist.id, playlist.playlist.name)) {
                PendingYouTubePlaylists.confirmCreate(context, playlist.playlist.id)
                created++
            } else {
                failed += playlist.playlist.name
            }
            delay(350)
        }
        buildString {
            append(appPlural(R.plurals.txt_uploaded_playlists_to_yt, created, created))
            if (failed.isNotEmpty()) append(" ").append(appText(R.string.txt_failed, failed.joinToString(", ")))
        }
    }

    fun cleanupDuplicates() = launchTask(appText(R.string.txt_cleaning_up_duplicate_playlists)) {
        syncUtils.cleanupDuplicatePlaylistsSuspend()
        appText(R.string.txt_checked_for_and_removed_any)
    }

    fun clearSyncedContent() = launchTask(appText(R.string.txt_clearing_synced_youtube_content)) {
        syncUtils.clearAllSyncedContentSuspend()
        appText(R.string.txt_cleared_synced_youtube_likes_library)
    }

    fun clearMessage() {
        if (!_state.value.running) {
            _state.value = _state.value.copy(message = null)
        }
    }

    private class SyncPreconditionException(message: String) : Exception(message)

    private suspend fun requireOnlineAndSignedIn() {
        if (!syncUtils.hasYouTubeAccount()) throw SyncPreconditionException("Sign in to YouTube Music first.")
        if (!context.isInternetConnected()) throw SyncPreconditionException("No internet connection. Changes are queued for when you're back online.")
    }

    private fun setLabel(label: String) {
        _state.value = _state.value.copy(label = label)
    }

    private fun launchTask(label: String, block: suspend () -> String) {
        if (job?.isActive == true) return
        _state.value = _state.value.copy(running = true, label = label, message = null)
        job = scope.launch {
            var message: String? = null
            try {
                message = block()
            } catch (e: CancellationException) {
                message = appText(R.string.txt_stopped)
                throw e
            } catch (e: SyncPreconditionException) {
                message = e.message
            } catch (e: Exception) {
                Timber.e(e, "YouTube sync task failed")
                message = appText(R.string.yt_sync_error, e.message ?: e.javaClass.simpleName)
            } finally {
                val lastSynced = runCatching { context.dataStore.get(LastFullSyncKey, 0L) }.getOrDefault(0L)
                _state.value = YtSyncState(
                    running = false,
                    message = message,
                    canUndo = SyncUndo.canUndo(context),
                    pendingCount = syncUtils.pendingOperationsCount(),
                    lastSyncedAtSec = lastSynced,
                )
            }
        }
    }
}

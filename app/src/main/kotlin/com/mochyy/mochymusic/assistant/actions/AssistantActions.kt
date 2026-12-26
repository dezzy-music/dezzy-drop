/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.actions

import android.content.Context
import android.media.AudioManager
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.assistant.AssistantHost
import com.mochyy.mochymusic.assistant.phrases.Heard
import com.mochyy.mochymusic.assistant.phrases.Numbers
import com.mochyy.mochymusic.audiobook.AudiobookPlaybackHelper
import com.mochyy.mochymusic.audiobook.AudiobookWorkEntryPoint
import com.mochyy.mochymusic.audiobook.chapterIn
import com.mochyy.mochymusic.backend.CatalogBackend
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.db.entities.PlaylistEntity
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.playback.ExoDownloadService
import com.mochyy.mochymusic.playback.PlayerConnection
import com.mochyy.mochymusic.playback.queues.ListQueue
import com.mochyy.mochymusic.playback.queues.Queue
import com.mochyy.mochymusic.playback.queues.YouTubeQueue
import com.mochyy.mochymusic.playback.voice.VoicePicker
import com.mochyy.mochymusic.playback.voice.VoiceRequest
import com.mochyy.mochymusic.playback.voice.VoiceSearch
import com.mochyy.mochymusic.podcast.PodcastLibrary
import com.mochyy.mochymusic.radio.RadioBrowser
import com.mochyy.mochymusic.radio.RadioCatalogCursor
import com.mochyy.mochymusic.radio.RadioStation
import com.mochyy.mochymusic.radio.RadioStore
import com.mochyy.mochymusic.radio.playRadioStation
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.video.VideoLaunchBridge
import dagger.hilt.android.EntryPointAccessors
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Carries out what was understood. Everything here goes through the same doors the buttons use. Main thread. */
class AssistantActions(private val context: Context) {
    private fun s(id: Int, vararg args: Any): String = context.getString(id, *args)
    private val open get() = AssistantHost.visible.value && AssistantHost.navigate != null

    suspend fun run(heard: Heard): Reply = try {
        act(heard)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        timber.log.Timber.tag("Assistant").w(e, "couldn't do %s", heard.action)
        Reply.Failed(s(R.string.asst_failed), s(R.string.asst_failed_net))
    }

    private suspend fun act(heard: Heard): Reply {
        // screens don't need a player
        when (heard.action) {
            "open_home" -> return go(Screens.Home.route, tab = true)
            "open_library" -> return go(Screens.Library.route, tab = true)
            "open_settings" -> return go(Screens.Settings.route)
            "open_dj" -> return go("dj")
            "open_roulette" -> return go("roulette")
            "search_video" -> {
                if (!open) return needsApp()
                VideoLaunchBridge.requestSearch(heard["texto"].orEmpty())
                return go(Screens.Videos.route, tab = true)
            }
        }
        val c = AssistantHost.connection ?: return needsApp()
        return when (heard.action) {
            "pause" -> { c.pause(); done(R.string.asst_do_pause, R.drawable.pause) }
            "resume" -> resume(c)
            "next" -> moved(c) { c.seekToNext() }
            "previous" -> moved(c) { c.skipToPreviousSong() }
            "restart" -> { c.seekTo(0); c.play(); now(c, R.string.asst_do_restart) }
            "repeat_one" -> repeatMode(c, Player.REPEAT_MODE_ONE, R.string.asst_do_repeat_one)
            "repeat_off" -> repeatMode(c, Player.REPEAT_MODE_OFF, R.string.asst_do_repeat_off)
            "shuffle_on" -> shuffle(c, true)
            "shuffle_off" -> shuffle(c, false)
            "skip_forward" -> skip(c, Numbers.minutes(heard["minutos"].orEmpty()) ?: return Reply.NotUnderstood)
            "volume_up" -> step(c, up = true)
            "volume_down" -> step(c, up = false)
            "volume_to" -> volume(c, (Numbers.parse(heard["numero"].orEmpty()) ?: return Reply.NotUnderstood).let { if (it in 1..9) it * 10 else it }.coerceIn(0, 100) / 100f)
            "mute" -> { c.setMuted(true); Reply.Done(s(R.string.asst_do_mute), icon = R.drawable.volume_off, undo = { c.setMuted(false) }) }
            "like", "unlike" -> like(c, heard.action == "like")
            "save_library" -> saveToLibrary(c)
            "download" -> download(c)
            "what_song" -> what(c)
            "who_sings" -> who(c)
            "play_liked" -> play(c, VoiceRequest.Liked(shuffle = false), s(R.string.liked_songs))
            "play_library" -> playLibrary(c)
            "similar" -> similar(c)
            "lyrics" -> {
                if (!open) return needsApp()
                c.mediaMetadata.value ?: return nothingPlaying()
                AssistantHost.expandPlayer?.invoke(true)
                c.requestLyrics()
                Reply.Quiet
            }
            "play_song" -> playSong(c, heard["cancion"].orEmpty(), heard["artista"])
            "play_artist" -> play(c, VoiceRequest.Artist(heard["artista"].orEmpty(), shuffle = false), heard["artista"].orEmpty())
            "play_genre" -> play(c, VoiceRequest.Playlist(heard["genero"].orEmpty(), shuffle = false), heard["genero"].orEmpty())
            "play_album" -> play(c, VoiceRequest.Album(heard["album"].orEmpty(), heard["artista"], shuffle = false), heard["album"].orEmpty())
            "play_playlist" -> play(c, VoiceRequest.Playlist(heard["lista"].orEmpty(), shuffle = false), heard["lista"].orEmpty())
            "play_this_list" -> playList(c, heard["id"].orEmpty())
            "queue_song", "next_song" -> enqueue(c, heard)
            "clear_queue" -> clearQueue(c)
            "add_to_playlist" -> addTo(c, heard["lista"].orEmpty())
            "create_playlist" -> create(c, heard["lista"].orEmpty())
            "delete_playlist" -> deleteList(c, heard["lista"].orEmpty())
            "remove_from_playlist" -> removeFrom(c, heard["lista"].orEmpty())
            "play_radio" -> radio(c, null)
            "radio_country" -> radio(c, heard["pais"].orEmpty())
            "continue_podcast" -> podcast(c)
            "continue_audiobook" -> audiobook(c)
            "cast_to" -> castTo(c, heard["aparato"].orEmpty())
            "cast_phone" -> castPhone(c)
            "sleep_minutes" -> {
                val minutes = (Numbers.minutes(heard["minutos"].orEmpty()) ?: return Reply.NotUnderstood).coerceAtMost(720)
                c.service.sleepTimer.start(minutes)
                Reply.Done(s(R.string.asst_sleep_in, minutes), icon = R.drawable.timer, undo = { c.service.sleepTimer.clear() })
            }
            "sleep_end" -> {
                c.service.sleepTimer.start(-1)
                Reply.Done(s(R.string.asst_do_sleep_end), icon = R.drawable.timer, undo = { c.service.sleepTimer.clear() })
            }
            "sleep_off" -> { c.service.sleepTimer.clear(); done(R.string.asst_do_sleep_off, R.drawable.timer) }
            else -> Reply.NotUnderstood
        }
    }

    private fun done(text: Int, icon: Int) = Reply.Done(s(text), icon = icon)
    private fun nothingPlaying() = Reply.Failed(s(R.string.asst_nothing_playing), s(R.string.asst_nothing_playing_hint))
    private fun needsApp() = Reply.Failed(s(R.string.asst_open_app))
    private fun notFound(what: String) = Reply.Failed(s(R.string.asst_not_found, what), s(R.string.asst_not_found_hint))

    private fun go(route: String, tab: Boolean = false): Reply {
        if (!open) return needsApp()
        AssistantHost.expandPlayer?.invoke(false)
        AssistantHost.navigate?.invoke(route, tab)
        return Reply.Quiet
    }

    // -- playback

    private fun MediaMetadata.names() = artists.joinToString { it.name }

    private fun now(c: PlayerConnection, fallback: Int): Reply {
        val song = c.mediaMetadata.value ?: return Reply.Done(s(fallback))
        return Reply.Done(song.title, song.names(), song.thumbnailUrl)
    }

    private suspend fun resume(c: PlayerConnection): Reply {
        if (c.mediaMetadata.value == null) return play(c, VoiceRequest.Resume, s(R.string.asst_music))
        c.setMuted(false)
        c.play()
        return now(c, R.string.asst_music)
    }

    private suspend fun moved(c: PlayerConnection, move: () -> Unit): Reply {
        val before = c.mediaMetadata.value ?: return nothingPlaying()
        move()
        c.play()
        withTimeoutOrNull(1500) { c.mediaMetadata.first { it?.id != before.id } }
        return now(c, R.string.asst_music)
    }

    private fun repeatMode(c: PlayerConnection, mode: Int, text: Int): Reply {
        // the button walks round its three states, so it is pressed until it lands on the one asked for
        val before = c.repeatMode.value
        val away = c.steersAway
        if (away) {
            c.toggleRepeat()
        } else {
            c.player.repeatMode = mode
        }
        return Reply.Done(s(text), icon = if (mode == Player.REPEAT_MODE_ONE) R.drawable.repeat_one else R.drawable.repeat, undo = { if (!away) c.player.repeatMode = before })
    }

    private fun shuffle(c: PlayerConnection, on: Boolean): Reply {
        c.setShuffle(on, smart = false)
        return Reply.Done(s(if (on) R.string.asst_do_shuffle_on else R.string.asst_do_shuffle_off), icon = R.drawable.shuffle, undo = { c.setShuffle(!on, smart = false) })
    }

    private suspend fun skip(c: PlayerConnection, minutes: Int): Reply {
        c.mediaMetadata.value ?: return nothingPlaying()
        val cast = c.service.castConnectionHandler?.takeIf { it.isCasting.value }
        val at = cast?.castPosition?.value ?: c.player.currentPosition
        val target = at + minutes * 60_000L
        val length = c.player.duration
        if (length > 0 && target >= length) return moved(c) { c.seekToNext() }
        c.seekTo(target)
        return Reply.Done(s(R.string.asst_skipped, minutes), icon = R.drawable.forward, undo = { c.seekTo(at) })
    }

    // -- volume: the tv's when it is playing there, the phone's when not

    private suspend fun step(c: PlayerConnection, up: Boolean): Reply {
        val cast = c.service.castConnectionHandler?.takeIf { it.isCasting.value }
        if (cast != null && cast.isRelativeVolume.value) {
            // this tv only knows "more" and "less"
            repeat(4) { cast.volumeStep(up); delay(120) }
            return done(if (up) R.string.asst_do_volume_up else R.string.asst_do_volume_down, if (up) R.drawable.volume_up else R.drawable.volume_down)
        }
        val from = cast?.castVolume?.value ?: phoneVolume()
        return volume(c, (from + if (up) 0.15f else -0.15f).coerceIn(0f, 1f))
    }

    private val audio get() = context.getSystemService<AudioManager>()!!
    private fun phoneVolume() = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    private fun volume(c: PlayerConnection, share: Float): Reply {
        val cast = c.service.castConnectionHandler?.takeIf { it.isCasting.value }
        if (cast != null && cast.isRelativeVolume.value) return Reply.Failed(s(R.string.asst_tv_volume))
        val before = cast?.castVolume?.value ?: phoneVolume()
        fun set(value: Float) {
            if (cast != null) cast.setVolume(value)
            else audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).roundToInt(), 0)
        }
        if (share > 0f) c.setMuted(false)
        set(share)
        return Reply.Done(s(R.string.asst_volume_at, (share * 100).roundToInt()), icon = if (share >= before) R.drawable.volume_up else R.drawable.volume_down, undo = { set(before) })
    }

    // -- the song that's on

    private fun isSong(id: String) = !id.startsWith("radio:") && !id.startsWith("podcast:") && !id.startsWith("AB_")

    private suspend fun like(c: PlayerConnection, on: Boolean): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        if (!isSong(song.id)) return Reply.Failed(s(R.string.asst_only_songs))
        val liked = withContext(Dispatchers.IO) { c.database.getSongByIdBlocking(song.id)?.song?.liked == true }
        if (liked != on) c.toggleLike()
        return Reply.Done(
            song.title, s(if (on) R.string.asst_liked else R.string.asst_unliked), song.thumbnailUrl,
            speech = s(if (on) R.string.asst_liked else R.string.asst_unliked),
            undo = { c.toggleLike() }.takeIf { liked != on },
        )
    }

    private suspend fun saveToLibrary(c: PlayerConnection): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        if (!isSong(song.id)) return Reply.Failed(s(R.string.asst_only_songs))
        val saved = withContext(Dispatchers.IO) { c.database.getSongByIdBlocking(song.id)?.song?.inLibrary != null }
        if (!saved) c.toggleLibrary()
        return Reply.Done(song.title, s(R.string.asst_in_library), song.thumbnailUrl, speech = s(R.string.asst_in_library), undo = { c.toggleLibrary() }.takeIf { !saved })
    }

    private fun download(c: PlayerConnection): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        if (!isSong(song.id) || song.id.startsWith("LOCAL_")) return Reply.Failed(s(R.string.asst_only_songs))
        val request = DownloadRequest.Builder(song.id, song.id.toUri()).setCustomCacheKey(song.id).setData(song.title.toByteArray()).build()
        DownloadService.sendAddDownload(context, ExoDownloadService::class.java, request, false)
        return Reply.Done(song.title, s(R.string.asst_downloading), song.thumbnailUrl, speech = s(R.string.asst_downloading))
    }

    private fun what(c: PlayerConnection): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        return Reply.Done(song.title, song.names(), song.thumbnailUrl, speech = s(R.string.asst_say_song, song.title, song.names()))
    }

    private fun who(c: PlayerConnection): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        return Reply.Done(song.names(), song.title, song.thumbnailUrl)
    }

    private fun similar(c: PlayerConnection): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        if (!isSong(song.id)) return Reply.Failed(s(R.string.asst_only_songs))
        c.startRadioSeamlessly()
        return Reply.Done(s(R.string.asst_do_similar), song.title, song.thumbnailUrl)
    }

    // -- find and play

    private suspend fun start(c: PlayerConnection, queue: Queue): Reply {
        val before = c.mediaMetadata.value?.id
        c.service.djSession.stop()
        c.setMuted(false)
        c.playQueue(queue)
        withTimeoutOrNull(4000) { c.mediaMetadata.first { it != null && it.id != before } }
        return now(c, R.string.asst_music)
    }

    private suspend fun play(c: PlayerConnection, request: VoiceRequest, what: String): Reply {
        val queue = VoicePicker(context, c.database).queueFor(request) ?: return notFound(what)
        return start(c, queue)
    }

    private suspend fun playLibrary(c: PlayerConnection): Reply {
        val songs = withContext(Dispatchers.IO) { c.database.songsByCreateDateAsc().first() }
        if (songs.isEmpty()) return play(c, VoiceRequest.Resume, s(R.string.asst_music))
        return start(c, ListQueue(title = s(R.string.asst_music), items = songs.shuffled().take(400).map { it.toMediaItem() }))
    }

    private suspend fun find(text: String): List<SongItem> = withContext(Dispatchers.IO) {
        CatalogBackend.search(text, SearchFilter.FILTER_SONG).getOrThrow().items.filterIsInstance<SongItem>()
    }

    private suspend fun playSong(c: PlayerConnection, title: String, artist: String?): Reply {
        if (title.isBlank()) return Reply.NotUnderstood
        if (artist != null) return play(c, VoiceRequest.Song("$title $artist", shuffle = false), title)
        // the same name by different people: yours goes first, and when none is yours it asks
        val same = runCatching { find(title) }.getOrNull().orEmpty().take(4)
            .filter { VoiceSearch.nameMatch(it.title, title) == 3 }
            .distinctBy { it.artists.firstOrNull()?.name?.lowercase() }
        if (same.size > 1) {
            val mine = withContext(Dispatchers.IO) { same.firstOrNull { c.database.getSongByIdBlocking(it.id)?.song?.let { song -> song.liked || song.inLibrary != null } == true } }
            if (mine != null) return start(c, YouTubeQueue.radio(mine.toMediaMetadata()))
            if (open) {
                return Reply.Choices(same.take(3).map { song ->
                    Choice(song.title, song.artists.joinToString { it.name }, song.thumbnail) { start(c, YouTubeQueue.radio(song.toMediaMetadata())) }
                })
            }
        }
        return play(c, VoiceRequest.Top(title, shuffle = false), title)
    }

    private suspend fun enqueue(c: PlayerConnection, heard: Heard): Reply {
        val text = listOfNotNull(heard["cancion"], heard["artista"]).joinToString(" ")
        if (text.isBlank()) return Reply.NotUnderstood
        val song = find(text).firstOrNull() ?: return notFound(text)
        val next = heard.action == "next_song"
        val had = c.queueWindows.value.map { it.uid.hashCode() }.toSet()
        if (next) c.playNext(song.toMediaItem()) else c.addToQueue(song.toMediaItem())
        return Reply.Done(
            song.title, s(if (next) R.string.asst_next_up else R.string.asst_queued), song.thumbnail,
            speech = s(if (next) R.string.asst_next_up else R.string.asst_queued),
            undo = { c.removeQueueItems(c.queueWindows.value.filter { it.uid.hashCode() !in had && it.mediaItem.mediaId == song.id }.map { it.uid.hashCode() }) },
        )
    }

    private fun clearQueue(c: PlayerConnection): Reply {
        val count = c.queueWindows.value.size - 1
        if (count <= 0) return Reply.Failed(s(R.string.asst_queue_empty))
        return Reply.Confirm(s(R.string.asst_queue), songs(count), R.drawable.queue_music, s(R.string.asst_clear_queue)) {
            c.removeQueueItems(c.queueWindows.value.map { it.uid.hashCode() })
            done(R.string.asst_clear_queue, R.drawable.queue_music)
        }
    }

    // -- playlists

    private fun songs(count: Int) = context.resources.getQuantityString(R.plurals.n_song, count, count)

    /** the user's lists that go by that name, the closest ones only */
    private suspend fun lists(c: PlayerConnection, name: String, editable: Boolean): List<Playlist> = withContext(Dispatchers.IO) {
        val all = if (editable) c.database.editablePlaylistsByNameAsc().first() else c.database.playlistsByNameAsc().first()
        val scored = all.map { it to VoiceSearch.nameMatch(it.playlist.name, name) }.filter { it.second > 0 }
        val best = scored.maxOfOrNull { it.second } ?: return@withContext emptyList()
        scored.filter { it.second == best }.map { it.first }
    }

    private suspend fun onList(c: PlayerConnection, name: String, editable: Boolean, missing: () -> Reply, run: suspend (Playlist) -> Reply): Reply {
        val found = lists(c, name, editable)
        return when (found.size) {
            0 -> missing()
            1 -> run(found[0])
            else -> Reply.Choices(found.take(3).map { list ->
                Choice(list.playlist.name, songs(list.songCount), list.playlist.thumbnailUrl ?: list.thumbnails.firstOrNull(), R.drawable.library_music) { run(list) }
            })
        }
    }

    private suspend fun playList(c: PlayerConnection, id: String): Reply {
        val list = withContext(Dispatchers.IO) { c.database.playlist(id).first() } ?: return Reply.NotUnderstood
        val songs = withContext(Dispatchers.IO) { c.database.playlistSongs(id).first().map { it.song.toMediaItem() } }
        if (songs.isEmpty()) return Reply.Failed(list.playlist.name, s(R.string.asst_list_empty))
        return start(c, ListQueue(title = list.playlist.name, items = songs))
    }

    private suspend fun addTo(c: PlayerConnection, name: String): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        if (!isSong(song.id)) return Reply.Failed(s(R.string.asst_only_songs))
        if (name.isBlank()) return Reply.NotUnderstood
        return onList(c, name, editable = true, missing = {
            // it isn't there: it offers to make it instead of only saying no
            Reply.Choices(listOf(Choice(nice(name), s(R.string.asst_create_and_add), icon = R.drawable.playlist_add) {
                val made = make(c, nice(name))
                put(c, made, song)
            }))
        }) { put(c, it, song) }
    }

    private suspend fun put(c: PlayerConnection, list: Playlist, song: MediaMetadata): Reply {
        val inside = withContext(Dispatchers.IO) { c.database.playlistSongMaps(song.id).any { it.playlistId == list.id } }
        if (inside) return Reply.Done(list.playlist.name, s(R.string.asst_already_there), icon = R.drawable.playlist_add)
        withContext(Dispatchers.IO) {
            val stored = c.database.getSongByIdBlocking(song.id)
            c.database.withTransaction {
                if (stored == null) insert(song)
                addSongToPlaylist(list, listOf(song.id))
            }
        }
        c.service.syncUtils.addSongsToSyncedPlaylist(list.id, list.playlist.browseId, listOf(song.id))
        return Reply.Done(list.playlist.name, s(R.string.asst_now_has, songs(list.songCount + 1)), icon = R.drawable.playlist_add, undo = {
            withContext(Dispatchers.IO) { c.database.withTransaction { removeAddedSongs(list.id, listOf(song.id), list.songCount) } }
            c.service.syncUtils.removeSongsFromSyncedPlaylist(list.id, list.playlist.browseId, listOf(song.id to null))
        })
    }

    private fun nice(name: String) = name.trim().replaceFirstChar { it.titlecase() }

    private suspend fun make(c: PlayerConnection, name: String): Playlist {
        val entity = PlaylistEntity(name = name, bookmarkedAt = LocalDateTime.now(), isEditable = true)
        withContext(Dispatchers.IO) { c.database.withTransaction { insert(entity) } }
        return Playlist(playlist = entity, songCount = 0, songThumbnails = emptyList())
    }

    private suspend fun create(c: PlayerConnection, name: String): Reply {
        if (name.isBlank()) return Reply.NotUnderstood
        val same = lists(c, name, editable = true).firstOrNull { VoiceSearch.nameMatch(it.playlist.name, name) == 3 }
        if (same != null) return Reply.Done(same.playlist.name, s(R.string.asst_list_exists), icon = R.drawable.library_music)
        val made = make(c, nice(name))
        return Reply.Done(made.playlist.name, s(R.string.asst_list_created), icon = R.drawable.playlist_add, undo = {
            withContext(Dispatchers.IO) { c.database.withTransaction { delete(made.playlist) } }
        })
    }

    private suspend fun deleteList(c: PlayerConnection, name: String): Reply = onList(c, name, editable = true, missing = { notFound(name) }) { list ->
        Reply.Confirm(list.playlist.name, songs(list.songCount), R.drawable.library_music, s(R.string.asst_delete_list)) {
            withContext(Dispatchers.IO) { c.database.withTransaction { delete(list.playlist) } }
            if (list.playlist.browseId != null) c.service.syncUtils.deleteSyncedPlaylist(list.playlist)
            Reply.Done(list.playlist.name, s(R.string.asst_list_deleted), icon = R.drawable.delete)
        }
    }

    private suspend fun removeFrom(c: PlayerConnection, name: String): Reply {
        val song = c.mediaMetadata.value ?: return nothingPlaying()
        return onList(c, name, editable = true, missing = { notFound(name) }) { list ->
            val map = withContext(Dispatchers.IO) { c.database.playlistSongMaps(song.id).firstOrNull { it.playlistId == list.id } }
                ?: return@onList Reply.Failed(list.playlist.name, s(R.string.asst_not_in_list))
            Reply.Confirm(song.title, list.playlist.name, R.drawable.library_music, s(R.string.asst_remove)) {
                withContext(Dispatchers.IO) { c.database.withTransaction { delete(map) } }
                c.service.syncUtils.removeSongsFromSyncedPlaylist(list.id, list.playlist.browseId, listOf(song.id to map.setVideoId))
                Reply.Done(song.title, s(R.string.asst_removed), song.thumbnailUrl, speech = s(R.string.asst_removed))
            }
        }
    }

    // -- radio, podcasts and books

    private suspend fun radio(c: PlayerConnection, country: String?): Reply {
        val library = withContext(Dispatchers.IO) { RadioStore.load(context); delay(250); RadioStore.library.value }
        val stations: List<RadioStation> = if (country == null) {
            (library.recent + library.favorites).ifEmpty { stations(library.country ?: context.resources.configuration.locales[0].country) }
        } else {
            stations(countryCode(country) ?: return notFound(country))
        }
        // some stations are off the air, so the next one is tried
        for (station in stations.take(4)) {
            val stream = withTimeoutOrNull(8000) { runCatching { withContext(Dispatchers.IO) { RadioBrowser.stream(station) } }.getOrNull() } ?: continue
            playRadioStation(c, station, stream)
            return Reply.Done(station.name, station.location, station.logo, R.drawable.radio)
        }
        return notFound(country ?: s(R.string.asst_do_play_radio))
    }

    private suspend fun stations(code: String) = withContext(Dispatchers.IO) {
        RadioBrowser.stationsPage(country = code, query = "", tag = null, language = null, cursor = RadioCatalogCursor()).stations
    }

    private fun countryCode(name: String): String? {
        val tongues = listOf(context.resources.configuration.locales[0], Locale("es"), Locale.ENGLISH)
        return Locale.getISOCountries()
            .map { code -> code to tongues.maxOf { VoiceSearch.nameMatch(Locale("", code).getDisplayCountry(it), name) } }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }

    private suspend fun podcast(c: PlayerConnection): Reply {
        val library = withContext(Dispatchers.IO) { PodcastLibrary.load(context) }
        val id = library.index.progress.filter { !it.value.finished && it.key in library.episodes }.maxByOrNull { it.value.playedAt }?.key
            ?: return Reply.Failed(s(R.string.asst_no_podcast))
        c.service.djSession.stop()
        if (!c.playPodcast(id)) return Reply.Failed(s(R.string.asst_failed), s(R.string.asst_failed_net))
        return Reply.Done(library.episodes[id]?.title ?: s(R.string.asst_music), icon = R.drawable.play)
    }

    private suspend fun audiobook(c: PlayerConnection): Reply {
        val repository = EntryPointAccessors.fromApplication(context.applicationContext, AudiobookWorkEntryPoint::class.java).audiobookRepository()
        withContext(Dispatchers.IO) { repository.load() }
        val progress = repository.progressMap.value.values.filter { !it.finished }.maxByOrNull { it.updatedAtMs }
            ?: return Reply.Failed(s(R.string.asst_no_book))
        val book = withContext(Dispatchers.IO) { repository.openBook(progress.bookId) }
        c.service.djSession.stop()
        val playing = AudiobookPlaybackHelper.playBook(c, repository, book, progress.chapterIn(book), progress.positionMs, progress.speed)
        if (!playing) return Reply.Failed(s(R.string.asst_failed), s(R.string.asst_failed_net))
        return Reply.Done(book.title, book.author, book.coverUrl)
    }

    // -- televisions

    private suspend fun castTo(c: PlayerConnection, name: String): Reply {
        val cast = c.service.castConnectionHandler ?: return Reply.Failed(s(R.string.asst_no_devices))
        // "la tele de la sala" is called "Sala" on the network
        val wanted = VoiceWordsForTv.replace(name.lowercase(), " ").trim()
        val anyTv = wanted.isEmpty()
        fun match(title: String) = if (anyTv) 0 else VoiceSearch.nameMatch(title, wanted)
        cast.startDiscovery()
        try {
            val sure = withTimeoutOrNull(6000) { cast.targets.first { found -> found.any { match(it.name) >= 2 } } }
            val found = sure ?: cast.targets.value
            if (found.isEmpty()) return Reply.Failed(s(R.string.asst_no_devices), s(R.string.asst_no_devices_hint))
            val best = found.maxByOrNull { match(it.name) }?.takeIf { match(it.name) > 0 } ?: found.singleOrNull()?.takeIf { anyTv }
            if (best != null) return connect(c, best.id, best.name)
            return Reply.Choices(found.take(3).map { target -> Choice(target.name, target.detail, icon = R.drawable.cast) { connect(c, target.id, target.name) } })
        } finally {
            cast.stopDiscovery()
        }
    }

    private suspend fun connect(c: PlayerConnection, id: String, name: String): Reply {
        val cast = c.service.castConnectionHandler ?: return Reply.Failed(s(R.string.asst_no_devices))
        cast.connectTo(id)
        val joined = withTimeoutOrNull(12_000) { cast.isCasting.first { it } } == true
        return if (joined) Reply.Done(name, s(R.string.asst_on_tv), icon = R.drawable.cast_connected, speech = s(R.string.asst_on_tv), undo = { cast.disconnect(keepPlaying = true) })
        else Reply.Failed(name, s(R.string.asst_tv_no_answer))
    }

    private fun castPhone(c: PlayerConnection): Reply {
        c.service.castConnectionHandler?.takeIf { it.isCasting.value }?.disconnect(keepPlaying = true)
        return done(R.string.asst_do_cast_phone, R.drawable.volume_up)
    }

    private companion object {
        val VoiceWordsForTv = Regex("\\b(la|el|mi|the|my|en|de|del|tele|television|televisión|tv|pantalla|chromecast|roku|screen)\\b")
    }
}

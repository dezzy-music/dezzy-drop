/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.assistant.actions

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.mochyy.mochymusic.R

enum class ActionGroup(@StringRes val title: Int) {
    MUSIC(R.string.asst_group_music),
    LIBRARY(R.string.asst_group_library),
    PLACES(R.string.asst_group_places),
    DEVICES(R.string.asst_group_devices),
}

class ActionName(val id: String, @StringRes val label: Int, @DrawableRes val icon: Int, val group: ActionGroup)

/** The actions by the name a person gives them, for the settings pages and for teaching. Deleting ones can't be taught. */
object ActionNames {
    private fun music(id: String, label: Int, icon: Int) = ActionName(id, label, icon, ActionGroup.MUSIC)
    private fun library(id: String, label: Int, icon: Int) = ActionName(id, label, icon, ActionGroup.LIBRARY)
    private fun place(id: String, label: Int, icon: Int) = ActionName(id, label, icon, ActionGroup.PLACES)
    private fun device(id: String, label: Int, icon: Int) = ActionName(id, label, icon, ActionGroup.DEVICES)

    val All = listOf(
        music("play_song", R.string.asst_do_play_song, R.drawable.play),
        music("play_artist", R.string.asst_do_play_artist, R.drawable.person),
        music("play_genre", R.string.asst_do_play_genre, R.drawable.album),
        music("play_album", R.string.asst_do_play_album, R.drawable.album),
        music("pause", R.string.asst_do_pause, R.drawable.pause),
        music("resume", R.string.asst_do_resume, R.drawable.play),
        music("next", R.string.asst_do_next, R.drawable.skip_next),
        music("previous", R.string.asst_do_previous, R.drawable.skip_previous),
        music("restart", R.string.asst_do_restart, R.drawable.skip_previous),
        music("repeat_one", R.string.asst_do_repeat_one, R.drawable.repeat_one),
        music("repeat_off", R.string.asst_do_repeat_off, R.drawable.repeat),
        music("shuffle_on", R.string.asst_do_shuffle_on, R.drawable.shuffle),
        music("shuffle_off", R.string.asst_do_shuffle_off, R.drawable.shuffle),
        music("skip_forward", R.string.asst_do_skip_forward, R.drawable.forward),
        music("similar", R.string.asst_do_similar, R.drawable.radio),
        music("queue_song", R.string.asst_do_queue_song, R.drawable.queue_music),
        music("next_song", R.string.asst_do_next_song, R.drawable.queue_music),
        music("what_song", R.string.asst_do_what_song, R.drawable.info),
        music("lyrics", R.string.asst_do_lyrics, R.drawable.lyrics),
        library("like", R.string.asst_do_like, R.drawable.favorite),
        library("unlike", R.string.asst_do_unlike, R.drawable.favorite_border),
        library("save_library", R.string.asst_do_save_library, R.drawable.library_music),
        library("download", R.string.asst_do_download, R.drawable.download),
        library("add_to_playlist", R.string.asst_do_add_to_playlist, R.drawable.playlist_add),
        library("create_playlist", R.string.asst_do_create_playlist, R.drawable.playlist_add),
        library("play_playlist", R.string.asst_do_play_playlist, R.drawable.queue_music),
        library("play_liked", R.string.asst_do_play_liked, R.drawable.favorite),
        library("play_library", R.string.asst_do_play_library, R.drawable.library_music),
        place("play_radio", R.string.asst_do_play_radio, R.drawable.radio),
        place("radio_country", R.string.asst_do_radio_country, R.drawable.radio),
        place("continue_podcast", R.string.asst_do_continue_podcast, R.drawable.mic),
        place("continue_audiobook", R.string.asst_do_continue_audiobook, R.drawable.play),
        place("open_dj", R.string.asst_do_open_dj, R.drawable.sparks),
        place("open_roulette", R.string.asst_do_open_roulette, R.drawable.shuffle),
        place("search_video", R.string.asst_do_search_video, R.drawable.videocam),
        place("open_library", R.string.asst_do_open_library, R.drawable.library_music),
        device("volume_up", R.string.asst_do_volume_up, R.drawable.volume_up),
        device("volume_down", R.string.asst_do_volume_down, R.drawable.volume_down),
        device("volume_to", R.string.asst_do_volume_to, R.drawable.volume_up),
        device("mute", R.string.asst_do_mute, R.drawable.volume_off),
        device("cast_to", R.string.asst_do_cast_to, R.drawable.cast),
        device("cast_phone", R.string.asst_do_cast_phone, R.drawable.cast),
        device("sleep_minutes", R.string.asst_do_sleep_minutes, R.drawable.timer),
        device("sleep_end", R.string.asst_do_sleep_end, R.drawable.timer),
        device("sleep_off", R.string.asst_do_sleep_off, R.drawable.timer),
    )
    private val byId = All.associateBy { it.id }
    fun of(id: String): ActionName? = byId[id]

    @StringRes
    fun slot(name: String): Int = when (name) {
        "cancion" -> R.string.asst_slot_song
        "artista" -> R.string.asst_slot_artist
        "genero" -> R.string.asst_slot_genre
        "album" -> R.string.asst_slot_album
        "lista" -> R.string.asst_slot_playlist
        "pais" -> R.string.asst_slot_country
        "aparato" -> R.string.asst_slot_device
        "minutos" -> R.string.asst_slot_minutes
        "numero" -> R.string.asst_slot_number
        else -> R.string.asst_slot_text
    }
}

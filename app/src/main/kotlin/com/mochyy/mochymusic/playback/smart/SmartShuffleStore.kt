// what smart shuffle remembers: whether it's on, how many new songs you want, and which suggestions you threw out of each list

package com.mochyy.mochymusic.playback.smart

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** one new song for every [every] of yours */
enum class SmartAmount(val every: Int) { Few(5), Normal(3), More(2) }

object SmartShuffleStore {
    private const val PREFS_NAME = "smart_shuffle"
    private const val KEY_ON = "on"
    private const val KEY_AMOUNT = "amount"
    private const val KEY_REMOVED = "removed:"
    private const val KEY_ARTISTS = "removed_artists:"

    private lateinit var prefs: SharedPreferences
    private val onFlow = MutableStateFlow(false)
    private val amountFlow = MutableStateFlow(SmartAmount.Normal)

    val on: StateFlow<Boolean> get() = onFlow
    val amount: StateFlow<SmartAmount> get() = amountFlow

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        onFlow.value = prefs.getBoolean(KEY_ON, false)
        amountFlow.value = SmartAmount.entries.firstOrNull { it.name == prefs.getString(KEY_AMOUNT, null) } ?: SmartAmount.Normal
    }

    fun setOn(on: Boolean) {
        onFlow.value = on
        prefs.edit { putBoolean(KEY_ON, on) }
    }

    fun setAmount(amount: SmartAmount) {
        amountFlow.value = amount
        prefs.edit { putString(KEY_AMOUNT, amount.name) }
    }

    /** songs taken out of [listId] with the minus button; they never come back to it */
    fun removed(listId: String): Set<String> = prefs.getStringSet(KEY_REMOVED + listId, null).orEmpty().toSet()

    /** how many songs by each artist were taken out of [listId], keyed like [SmartSong.artist] */
    fun removedArtists(listId: String): Map<String, Int> =
        prefs.getStringSet(KEY_ARTISTS + listId, null).orEmpty().groupingBy { it.substringAfter('|') }.eachCount()

    @Synchronized
    fun remove(listId: String, song: SmartSong) {
        val songs = removed(listId) + song.id
        val artists = prefs.getStringSet(KEY_ARTISTS + listId, null).orEmpty() + "${song.id}|${song.artist}"
        prefs.edit {
            putStringSet(KEY_REMOVED + listId, songs)
            putStringSet(KEY_ARTISTS + listId, artists)
        }
    }
}

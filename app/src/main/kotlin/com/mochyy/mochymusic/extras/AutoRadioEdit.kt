package com.mochyy.mochymusic.extras

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * The saved radio edit playing by itself. The music service asks [planFor] when a song starts; it answers null (and
 * costs one file check) for a song with no saved cuts. The person can switch to the Original from the radio edit screen
 * ([useOriginal]); and while any Extras screen is open ([screens] above 0) the edit stays out of the way.
 */
object AutoRadioEdit {
    private const val PREFS = "extras_prefs"
    private const val KEY = "radio_edit_use_original"

    /** off while the radio edit screen is hidden: a saved edit could not be switched off from anywhere */
    private const val AVAILABLE = false

    /** how many Extras screens are open now; the automatic edit does nothing while one is */
    val screens = AtomicInteger(0)

    private val _useOriginal = MutableStateFlow(false)
    val useOriginal: StateFlow<Boolean> = _useOriginal.asStateFlow()

    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        _useOriginal.value = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
        loaded = true
    }

    fun setUseOriginal(context: Context, value: Boolean) {
        loaded = true
        _useOriginal.value = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }

    /** cheap check, safe on any thread: false when no edit was ever saved */
    fun anySaved(context: Context): Boolean = AVAILABLE && File(File(context.filesDir, "extras"), "radio_edits.json").exists()

    /** the parts of the song to play (the saved cuts taken out), or null when there is nothing to do */
    fun planFor(context: Context, songId: String, durationMs: Long): List<Segment>? {
        if (durationMs <= 0L) return null
        val cuts = ExtrasStore(context).radioEdit(songId)?.filter { it.lengthMs > 0 }?.sortedBy { it.startMs } ?: return null
        if (cuts.isEmpty()) return null
        val out = ArrayList<Segment>()
        var at = 0L
        for (c in cuts) {
            val s = c.startMs.coerceIn(0L, durationMs)
            val e = c.endMs.coerceIn(0L, durationMs)
            if (s > at) out += Segment(at, s)
            if (e > at) at = e
        }
        if (at < durationMs) out += Segment(at, durationMs)
        return out.takeIf { it.isNotEmpty() && it.size < 40 }
    }
}

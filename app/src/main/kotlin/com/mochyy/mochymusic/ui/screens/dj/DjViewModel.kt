// DjViewModel.kt

package com.mochyy.mochymusic.ui.screens.dj

import android.content.Context
import android.media.MediaPlayer
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.constants.DjLanguageKey
import com.mochyy.mochymusic.constants.DjNameKey
import com.mochyy.mochymusic.constants.DjNoKeyOkKey
import com.mochyy.mochymusic.constants.DjStyleKey
import com.mochyy.mochymusic.constants.DjTalkKey
import com.mochyy.mochymusic.constants.DjVoiceKey
import com.mochyy.mochymusic.constants.DjVoiceNameKey
import com.mochyy.mochymusic.dj.DjSession
import com.mochyy.mochymusic.dj.DjVoice
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

/** what the DJ pages read from the settings store; the defaults are the ones the DJ itself falls back to */
data class DjPrefs(
    val name: String = "",
    val style: String = "radio",
    val talk: String = "blocks",
    val language: String = "auto",
    val noKeyOk: Boolean = false,
)

/** the voice as saved: who speaks, whether a key is kept, and the voices that can be picked */
data class DjVoiceUi(
    val provider: String = DjVoice.FREE,
    val voiceId: String = "",
    val hasKey: Boolean = false,
    val voices: List<DjVoice.Voice> = emptyList(),
)

/** the outcome of the last key check; [message] is shown as is */
data class DjKeyStatus(val busy: Boolean = false, val ok: Boolean = false, val message: String? = null)

/** Wraps the DJ session (which lives on past this screen) and the DJ settings. */
@HiltViewModel
class DjViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    val session: DjSession,
) : ViewModel() {

    val prefs: StateFlow<DjPrefs> = context.dataStore.data
        .map(::toPrefs)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DjPrefs())

    private val _geminiConnected = MutableStateFlow<Boolean?>(null)
    val geminiConnected: StateFlow<Boolean?> = _geminiConnected.asStateFlow()

    private val _voice = MutableStateFlow(DjVoiceUi())
    val voice: StateFlow<DjVoiceUi> = _voice.asStateFlow()

    private val _geminiStatus = MutableStateFlow(DjKeyStatus())
    val geminiStatus: StateFlow<DjKeyStatus> = _geminiStatus.asStateFlow()

    private val _voiceStatus = MutableStateFlow(DjKeyStatus())
    val voiceStatus: StateFlow<DjKeyStatus> = _voiceStatus.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _testError = MutableStateFlow<String?>(null)
    val testError: StateFlow<String?> = _testError.asStateFlow()

    private var player: MediaPlayer? = null

    private fun toPrefs(p: Preferences) = DjPrefs(
        name = p[DjNameKey].orEmpty(),
        style = p[DjStyleKey] ?: "radio",
        talk = p[DjTalkKey] ?: "blocks",
        language = p[DjLanguageKey] ?: "auto",
        noKeyOk = p[DjNoKeyOkKey] ?: false,
    )

    /** reads what is saved (keys, provider, voice) once a settings page opens */
    fun load() {
        viewModelScope.launch {
            _geminiConnected.value = DjVoice.geminiKey(context).isNotBlank()
            val provider = DjVoice.provider(context)
            val saved = context.dataStore.data.first()
            val hasKey = provider != DjVoice.FREE && DjVoice.apiKey(context).isNotBlank()
            _voice.value = DjVoiceUi(
                provider = provider,
                voiceId = DjVoice.voiceFor(provider, saved[DjVoiceKey]),
                hasKey = hasKey,
                voices = if (hasKey && provider == DjVoice.OPENAI) DjVoice.OPENAI_VOICES else emptyList(),
            )
        }
    }

    private fun save(block: suspend (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        viewModelScope.launch {
            context.dataStore.edit(block)
            session.refreshKeys()
        }
    }

    fun saveName(value: String) = save { it[DjNameKey] = value.trim() }
    fun saveStyle(value: String) = save { it[DjStyleKey] = value }
    fun saveTalk(value: String) = save { it[DjTalkKey] = value }
    fun saveLanguage(value: String) = save { it[DjLanguageKey] = value }
    fun useWithoutKey() = save { it[DjNoKeyOkKey] = true }

    /* ---- Gemini ---- */

    fun saveGeminiKey(key: String) {
        if (_geminiStatus.value.busy) return
        viewModelScope.launch {
            _geminiStatus.value = DjKeyStatus(busy = true)
            val check = DjVoice.checkGemini(key)
            if (check.ok) {
                DjVoice.saveGeminiKey(context, key)
                _geminiConnected.value = true
                session.refreshKeys()
            }
            _geminiStatus.value = DjKeyStatus(ok = check.ok, message = check.message)
        }
    }

    fun forgetGeminiKey() {
        viewModelScope.launch {
            DjVoice.saveGeminiKey(context, "")
            _geminiConnected.value = false
            _geminiStatus.value = DjKeyStatus()
            session.refreshKeys()
        }
    }

    fun clearGeminiStatus() {
        _geminiStatus.value = DjKeyStatus()
    }

    /* ---- voice ---- */

    fun useFreeVoice() {
        viewModelScope.launch {
            DjVoice.forget(context)
            _voice.value = DjVoiceUi()
            _voiceStatus.value = DjKeyStatus()
        }
    }

    /** checks the key with the provider and, when it works, keeps provider, key and voice together */
    fun saveVoiceKey(provider: String, key: String) {
        if (_voiceStatus.value.busy) return
        viewModelScope.launch {
            _voiceStatus.value = DjKeyStatus(busy = true)
            val check = DjVoice.check(provider, key)
            if (check.ok) {
                val current = _voice.value
                val voiceId = DjVoice.voiceFor(provider, current.voiceId.takeIf { current.provider == provider })
                val voices = check.voices.ifEmpty { if (provider == DjVoice.OPENAI) DjVoice.OPENAI_VOICES else emptyList() }
                DjVoice.save(context, provider, key, voiceId, voices.firstOrNull { it.id == voiceId }?.name.orEmpty())
                _voice.value = DjVoiceUi(provider, voiceId, hasKey = true, voices = voices)
            }
            _voiceStatus.value = DjKeyStatus(ok = check.ok, message = check.message)
        }
    }

    fun pickVoice(voice: DjVoice.Voice) {
        val current = _voice.value
        if (current.provider == DjVoice.FREE) return
        viewModelScope.launch {
            val key = DjVoice.apiKey(context)
            DjVoice.save(context, current.provider, key, voice.id, voice.name)
            _voice.value = current.copy(voiceId = voice.id)
        }
    }

    /** speaks [text] once with the chosen voice; [key] blank uses the saved one */
    fun testVoice(provider: String, key: String, voiceId: String, text: String, style: String) {
        if (_testing.value || provider == DjVoice.FREE) return
        viewModelScope.launch {
            _testing.value = true
            _testError.value = null
            val usedKey = key.ifBlank { DjVoice.apiKey(context) }
            val out = File(context.cacheDir, "dj_voice_test.mp3")
            DjVoice.synthesizeWith(provider, usedKey, voiceId, text, out, style)
                .onSuccess { play(it) }
                .onFailure {
                    _testError.value = it.message ?: it.javaClass.simpleName
                    _testing.value = false
                }
        }
    }

    fun clearTestError() {
        _testError.value = null
    }

    private fun play(file: File) {
        releasePlayer()
        try {
            val mp = MediaPlayer()
            player = mp
            mp.setDataSource(file.path)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener {
                releasePlayer()
                _testing.value = false
            }
            mp.setOnErrorListener { _, what, _ ->
                releasePlayer()
                _testError.value = "MediaPlayer $what"
                _testing.value = false
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            releasePlayer()
            _testError.value = e.message ?: e.javaClass.simpleName
            _testing.value = false
        }
    }

    private fun releasePlayer() {
        player?.let { runCatching { it.release() } }
        player = null
    }

    override fun onCleared() {
        releasePlayer()
        super.onCleared()
    }
}

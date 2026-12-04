// SocialAccountViewModel.kt: welcome, key and restore screens of the social network

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.constants.ProfilePicUriKey
import com.mochyy.mochymusic.constants.UsernameKey
import com.mochyy.mochymusic.social.RestoreResult
import com.mochyy.mochymusic.social.SocialIdentity
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.utils.dataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class WelcomeUiState(
    val name: String = "",
    /** The photo the app already has for the person, as something Coil can load. */
    val photo: String? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
)

data class RestoreUiState(val busy: Boolean = false, val invalid: Boolean = false, val failed: Boolean = false)

/** The photo preference is a file path or a uri; Coil and the uploader both want a uri string. */
internal fun photoUriString(stored: String?): String? =
    stored?.takeIf { it.isNotBlank() }?.let { if (it.contains("://")) it else Uri.fromFile(File(it)).toString() }

@HiltViewModel
class SocialAccountViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val identity: SocialIdentity,
    private val repository: SocialRepository,
) : ViewModel() {

    private val _welcome = MutableStateFlow(WelcomeUiState())
    val welcome: StateFlow<WelcomeUiState> = _welcome.asStateFlow()

    private val _restore = MutableStateFlow(RestoreUiState())
    val restore: StateFlow<RestoreUiState> = _restore.asStateFlow()

    private val _words = MutableStateFlow<Set<String>>(emptySet())

    /** The BIP-39 list, to light up each word as it is typed. Empty until loaded. */
    val wordSet: StateFlow<Set<String>> = _words.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = context.dataStore.data.first()
            _welcome.update {
                it.copy(
                    name = prefs[UsernameKey].orEmpty().trim().take(SocialUser.NAME_MAX),
                    photo = photoUriString(prefs[ProfilePicUriKey]),
                )
            }
        }
        viewModelScope.launch { _words.value = identity.wordList().toSet() }
    }

    /** True when this phone already has a key, so Welcome has nothing to offer. */
    suspend fun alreadyHasKey(): Boolean {
        identity.awaitLoaded()
        return identity.keys.value != null
    }

    fun setName(value: String) = _welcome.update { it.copy(name = value.take(SocialUser.NAME_MAX)) }

    /** Makes the key, then publishes the first profile with the name and photo the app already had. */
    fun create(onDone: () -> Unit) {
        if (_welcome.value.busy) return
        _welcome.update { it.copy(busy = true, failed = false) }
        viewModelScope.launch {
            val ok = runCatching { identity.create() }.isSuccess
            if (ok) {
                val s = _welcome.value
                repository.createInitialProfile(s.name, s.photo?.let { Uri.parse(it) })
                repository.start()
            }
            _welcome.update { it.copy(busy = false, failed = !ok) }
            if (ok) onDone()
        }
    }

    fun words(): List<String> = identity.backupWords().orEmpty()

    fun nsec(): String? = identity.nsec()

    fun markBackedUp() = identity.markBackedUp()

    fun restore(input: String, onDone: () -> Unit) {
        if (_restore.value.busy) return
        _restore.value = RestoreUiState(busy = true)
        viewModelScope.launch {
            val result = identity.restore(input)
            _restore.value = RestoreUiState(invalid = result == RestoreResult.INVALID, failed = result == RestoreResult.FAILED)
            if (result == RestoreResult.OK) {
                repository.start()
                onDone()
            }
        }
    }
}

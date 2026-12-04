// SocialEditViewModel.kt: editing my profile (name, username, about, photo, cover) and what I share

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.MediaProblem
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.social.WhoCanWrite
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/** Everything the edit screen can change. */
data class EditForm(
    val name: String = "",
    val username: String = "",
    val about: String = "",
    val isPrivate: Boolean = false,
    val shareListening: Boolean = false,
    val showFriends: Boolean = false,
    val appearNearby: Boolean = false,
    val whoCanWrite: WhoCanWrite = WhoCanWrite.EVERYONE,
)

data class EditUiState(
    val loaded: Boolean = false,
    val form: EditForm = EditForm(),
    val pubkey: String = "",
    /** Current published values, shown until something new is picked. */
    val picture: String? = null,
    val banner: String? = null,
    val bannerVideo: String? = null,
    val newAvatar: Uri? = null,
    val newCover: Uri? = null,
    val newCoverIsVideo: Boolean = false,
    val saving: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val usernameOk: Boolean get() = form.username.isEmpty() || SocialUser.isValidUsername(form.username)
    val canSave: Boolean get() = loaded && !saving && form.name.isNotBlank() && usernameOk
}

private class UploadFailed : Exception()

@HiltViewModel
class SocialEditViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: SocialRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(EditUiState())
    val state: StateFlow<EditUiState> = _state.asStateFlow()

    private var initial = EditForm()

    init {
        viewModelScope.launch {
            repository.awaitReady()
            // a brand new account may still be publishing its first profile: wait a moment for it
            val profile = withTimeoutOrNull(1_500) { repository.myProfile.first { it != null } } ?: repository.myProfile.value
            val privacy = repository.privacy.value
            val form = EditForm(
                name = profile?.name.orEmpty(),
                username = profile?.username.orEmpty(),
                about = profile?.about.orEmpty(),
                isPrivate = privacy.isPrivate,
                shareListening = privacy.shareListening,
                showFriends = privacy.showFriends,
                appearNearby = privacy.appearNearby,
                whoCanWrite = privacy.whoCanWrite,
            )
            initial = form
            _state.value = EditUiState(
                loaded = true,
                form = form,
                pubkey = repository.me.value.orEmpty(),
                picture = profile?.picture,
                banner = profile?.banner,
                bannerVideo = profile?.bannerVideo,
            )
        }
    }

    val isDirty: Boolean
        get() = _state.value.let { it.form != initial || it.newAvatar != null || it.newCover != null }

    fun edit(block: (EditForm) -> EditForm) = _state.update { it.copy(form = block(it.form), error = null) }

    fun pickAvatar(uri: Uri?) = _state.update { it.copy(newAvatar = uri ?: it.newAvatar, error = null) }

    fun pickCover(uri: Uri?, isVideo: Boolean) =
        _state.update { it.copy(newCover = uri ?: it.newCover, newCoverIsVideo = if (uri != null) isVideo else it.newCoverIsVideo, error = null) }

    /** Uploads what was picked, then saves the settings and publishes the profile. [onDone] runs when it is saved. */
    fun save(onDone: () -> Unit) {
        val s = _state.value
        if (!s.canSave) return
        _state.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            try {
                var picture = s.picture
                var banner = s.banner
                var bannerVideo = s.bannerVideo
                s.newAvatar?.let { picture = repository.uploadAvatar(it) ?: throw UploadFailed() }
                s.newCover?.let { cover ->
                    if (s.newCoverIsVideo) {
                        val (video, poster) = repository.uploadCoverVideo(cover) ?: throw UploadFailed()
                        bannerVideo = video
                        banner = poster
                    } else {
                        banner = repository.uploadCoverPhoto(cover) ?: throw UploadFailed()
                        bannerVideo = null
                    }
                }
                val f = s.form
                repository.setPrivacy(republish = false) {
                    it.copy(
                        isPrivate = f.isPrivate,
                        whoCanWrite = f.whoCanWrite,
                        shareListening = f.shareListening,
                        showFriends = f.showFriends,
                        appearNearby = f.appearNearby,
                    )
                }
                val result = repository.updateMyProfile {
                    it.copy(
                        name = f.name.trim(),
                        username = f.username,
                        about = f.about.trim(),
                        picture = picture,
                        banner = banner,
                        bannerVideo = bannerVideo,
                    )
                }
                if (result == ActionResult.REJECTED) throw UploadFailed()
                if (result == ActionResult.OFFLINE) Toast.makeText(context, R.string.social_saved_offline, Toast.LENGTH_LONG).show()
                _state.update { it.copy(saving = false) }
                onDone()
            } catch (e: MediaProblem) {
                val message = when (e.reason) {
                    MediaProblem.Reason.TOO_BIG -> R.string.social_media_too_big
                    MediaProblem.Reason.TOO_LONG -> R.string.social_media_too_long
                    MediaProblem.Reason.UNREADABLE -> R.string.social_media_unreadable
                }
                _state.update { it.copy(saving = false, error = message) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(saving = false, error = R.string.social_upload_failed) }
            }
        }
    }
}

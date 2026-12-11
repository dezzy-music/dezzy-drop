// EditProfileSheet.kt
//
// "Edit profile": the username, picture and passcode the profile already has, ready to change. Built from the
// onboarding's own pieces, so it reads like the profile step you filled in on day one.

package com.mochyy.mochymusic.ui.screens.profile

import com.mochyy.mochymusic.social.SocialFeatures

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.profiles.MochyProfile
import com.mochyy.mochymusic.profiles.ProfileActions
import com.mochyy.mochymusic.profiles.Profiles
import com.mochyy.mochymusic.social.SocialRepository
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.screens.setup.PhotoCropperContainer
import com.mochyy.mochymusic.ui.screens.setup.onboarding.Onb
import com.mochyy.mochymusic.ui.screens.profiles.PasscodeChange
import com.mochyy.mochymusic.ui.screens.profiles.showBackupQuestionSheet
import com.mochyy.mochymusic.ui.screens.profiles.showPasscodeSheet
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButton
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbButtonStyle
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnbTextField
import com.mochyy.mochymusic.ui.screens.setup.onboarding.OnboardingPage
import com.mochyy.mochymusic.ui.screens.setup.onboarding.PageBadge
import com.mochyy.mochymusic.ui.screens.social.FadedCoverMedia
import com.mochyy.mochymusic.ui.screens.social.SocialButton
import com.mochyy.mochymusic.ui.screens.social.SocialColors
import com.mochyy.mochymusic.ui.screens.social.SocialHeading
import com.mochyy.mochymusic.ui.screens.social.SocialTextButton
import com.mochyy.mochymusic.ui.screens.social.socialTextStyle
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.viewmodels.UserProfileViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.sheetHandleRoom

private val EditPage get() = AppThemeState.palette.let { if (it.isDark) Onb.Page else it.page }
private val EditMuted get() = AppThemeState.palette.let { if (it.isDark) Onb.Muted else it.secondary }
private val EditFaint get() = AppThemeState.palette.let { if (it.isDark) Onb.Faint else it.secondary }

/** Opens the editor filled in with the name and picture the profile shows now; [profileId] is a closed profile's, null for the open one. */
fun PopupSheetState.showEditProfileSheet(
    currentName: String,
    currentPhoto: Any?,
    profileId: String? = null,
    onOpenSocialWelcome: (() -> Unit)? = null,
) {
    val popup = this
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle(fullBleed = true, surface = EditPage) {
        EditProfileContent(
            currentName = currentName,
            currentPhoto = currentPhoto,
            profileId = profileId,
            popup = popup,
            onOpenSocialWelcome = onOpenSocialWelcome,
            onDismiss = { sheet?.dismiss() },
            onSaved = { sheet?.dismiss() },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProfileContent(
    currentName: String,
    currentPhoto: Any?,
    profileId: String?,
    popup: PopupSheetState,
    onOpenSocialWelcome: (() -> Unit)?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profiles by Profiles.profiles.collectAsState()
    val activeId by Profiles.activeId.collectAsState()
    val profile = profiles.firstOrNull { it.id == (profileId ?: activeId) }
    val userProfileViewModel: UserProfileViewModel = hiltViewModel()
    val socialPubkey by userProfileViewModel.socialPubkey.collectAsState()
    val socialProfile by userProfileViewModel.socialProfile.collectAsState()
    val privacyState by userProfileViewModel.privacy.collectAsState()
    val hasSocialAccount = profileId == null && socialPubkey != null
    val canPickCover = hasSocialAccount || (!SocialFeatures.Enabled && profileId == null)
    val localCover = rememberLocalProfileCover().takeIf { profileId == null && !hasSocialAccount }

    var name by rememberSaveable { mutableStateOf(currentName) }
    // a picked picture goes through the cropper first; only the cropped copy is kept
    var uncropped by remember { mutableStateOf<Uri?>(null) }
    var cropped by remember { mutableStateOf<Uri?>(null) }
    var newCover by remember { mutableStateOf<Uri?>(null) }
    var newCoverIsVideo by remember { mutableStateOf(false) }
    var isPrivate by rememberSaveable { mutableStateOf(privacyState.isPrivate) }
    LaunchedEffect(privacyState.isPrivate) {
        isPrivate = privacyState.isPrivate
    }
    var askPrivate by remember { mutableStateOf(false) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var copyingCover by remember { mutableStateOf(false) }
    var coverStage by remember { mutableStateOf<SocialRepository.CoverStage?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) uncropped = picked
    }
    fun pickPhoto() = picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            copyingCover = true
            errorRes = null
            scope.launch {
                val cached = withContext(Dispatchers.IO) { copyPickedCoverToCache(context, uri) }
                if (cached != null) {
                    newCover = Uri.fromFile(cached.first)
                    newCoverIsVideo = cached.second
                } else {
                    errorRes = R.string.social_media_unreadable
                }
                copyingCover = false
            }
        }
    }
    fun pickCover() = coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))

    fun submitSave() {
        saving = true
        errorRes = null
        coverStage = null
        scope.launch {
            val cover = newCover
            if (canPickCover && !hasSocialAccount && cover != null &&
                !ProfileStore.saveCover(context, cover, newCoverIsVideo)
            ) {
                errorRes = R.string.social_media_unreadable
                saving = false
                return@launch
            }
            if (profileId == null) ProfileStore.save(context, name.trim(), cropped)
            else ProfileActions.editClosed(context, profileId, name.trim(), cropped)

            if (hasSocialAccount) {
                val err = userProfileViewModel.saveSocialProfile(
                    name = name.trim(),
                    newAvatar = cropped,
                    newCover = newCover,
                    newCoverIsVideo = newCoverIsVideo,
                    isPrivate = isPrivate,
                    onCoverStage = { stage -> coverStage = stage },
                )
                if (err != null) {
                    errorRes = err
                    saving = false
                    coverStage = null
                    return@launch
                }
            }
            saving = false
            coverStage = null
            onSaved()
        }
    }

    PhotoCropperContainer(
        uri = uncropped,
        onDone = {
            cropped = it
            uncropped = null
        },
        onCancel = { uncropped = null },
        onSelectNewImage = ::pickPhoto,
    ) {
        OnboardingPage(
            badge = { PageBadge(painterResource(R.drawable.person)) },
            title = stringResource(R.string.profile_edit_title),
            // the page scrolls from the sheet's top edge, under its handle
            contentTop = sheetHandleRoom() + 22.dp,
            modifier = Modifier.background(EditPage),
            footer = {
                if (errorRes != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                    ) {
                        Text(
                            text = stringResource(errorRes!!),
                            color = SocialColors.Danger,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        SocialTextButton(
                            text = stringResource(R.string.social_retry),
                            onClick = { if (!saving && !copyingCover && name.isNotBlank()) submitSave() },
                        )
                    }
                }
                Text(
                    stringResource(R.string.profile_data_privacy_hint),
                    color = EditFaint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp),
                )
                OnbButton(
                    text = when {
                        saving && newCover != null && newCoverIsVideo && coverStage == SocialRepository.CoverStage.UPLOADING ->
                            stringResource(R.string.profile_uploading_video)
                        saving && newCover != null && newCoverIsVideo ->
                            stringResource(R.string.profile_preparing_video)
                        else -> stringResource(R.string.profile_done)
                    },
                    enabled = name.isNotBlank() && !saving && !copyingCover,
                    onClick = { submitSave() },
                )
            },
        ) {
            Text(stringResource(R.string.profile_username_label), color = EditMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            OnbTextField(value = name, onValueChange = { name = it.take(32) }, placeholder = stringResource(R.string.profile_username_placeholder), palette = AppThemeState.palette.takeUnless { it.isDark })
            Spacer(Modifier.height(24.dp))

            Text(stringResource(R.string.profile_edit_photo_and_cover), color = EditMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            EditablePhotoAndCover(
                photo = cropped ?: currentPhoto,
                coverKey = socialPubkey.orEmpty(),
                coverImageUrl = when {
                    newCover != null && !newCoverIsVideo -> newCover.toString()
                    newCover != null && newCoverIsVideo -> null
                    else -> socialProfile?.banner ?: localCover?.image
                },
                coverVideoUrl = when {
                    newCover != null && newCoverIsVideo -> newCover.toString()
                    newCover != null && !newCoverIsVideo -> null
                    else -> socialProfile?.bannerVideo ?: localCover?.video
                },
                coverEnabled = canPickCover,
                onPickPhoto = ::pickPhoto,
                onPickCover = {
                    if (canPickCover) {
                        pickCover()
                    } else if (SocialFeatures.Enabled && onOpenSocialWelcome != null) {
                        onDismiss()
                        onOpenSocialWelcome()
                    }
                },
            )

            if (SocialFeatures.Enabled) {
                Spacer(Modifier.height(24.dp))
                Text(stringResource(R.string.profile_edit_privacy_label), color = EditMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(AppThemeState.palette.card)
                        .alpha(if (hasSocialAccount) 1f else 0.45f)
                        .clickable(enabled = !hasSocialAccount && onOpenSocialWelcome != null) {
                            onDismiss()
                            onOpenSocialWelcome?.invoke()
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.profile_edit_private_title),
                            color = AppThemeState.palette.primary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(
                                if (hasSocialAccount) R.string.profile_edit_private_subtitle else R.string.profile_edit_create_social_hint,
                            ),
                            color = AppThemeState.palette.secondary,
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    AppSwitch(
                        checked = isPrivate && hasSocialAccount,
                        enabled = hasSocialAccount,
                        onCheckedChange = { checked ->
                            if (checked) askPrivate = true else isPrivate = false
                        },
                    )
                }
            }

            if (profile != null) {
                Spacer(Modifier.height(24.dp))
                PasscodeButtons(profile, popup)
            }
        }
    }

    if (SocialFeatures.Enabled && askPrivate) {
        ModalBottomSheet(
            onDismissRequest = { askPrivate = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SocialColors.SheetSurface,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(SocialColors.Peach),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.lock), contentDescription = null, tint = Color(0xFF3A1A0A), modifier = Modifier.size(26.dp))
                }
                SocialHeading(stringResource(R.string.social_private_sheet_title), size = 28)
                listOf(
                    R.string.social_private_sheet_1,
                    R.string.social_private_sheet_2,
                    R.string.social_private_sheet_3,
                    R.string.social_private_sheet_4,
                    R.string.social_private_sheet_5,
                ).forEach { res ->
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(painterResource(R.drawable.check), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp))
                        Text(stringResource(res), style = socialTextStyle(15))
                    }
                }
                Spacer(Modifier.height(4.dp))
                SocialButton(
                    text = stringResource(R.string.social_private_sheet_confirm),
                    onClick = {
                        isPrivate = true
                        askPrivate = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                SocialTextButton(stringResource(R.string.social_cancel), { askPrivate = false })
            }
        }
    }
}

// "Set passcode" under the picture, or change, remove and the backup question once there is one
@Composable
private fun PasscodeButtons(profile: MochyProfile, popup: PopupSheetState) {
    Text(stringResource(R.string.profiles_passcode), color = EditMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!profile.hasPasscode) {
            OnbButton(stringResource(R.string.profiles_set_passcode), onClick = { popup.showPasscodeSheet(profile.id, PasscodeChange.Set) }, style = OnbButtonStyle.Secondary)
            return@Column
        }
        OnbButton(stringResource(R.string.profiles_change_passcode), onClick = { popup.showPasscodeSheet(profile.id, PasscodeChange.Change) }, style = OnbButtonStyle.Secondary)
        OnbButton(
            stringResource(if (profile.hasBackupQuestion) R.string.profiles_change_backup_question else R.string.profiles_add_backup_question),
            onClick = { popup.showBackupQuestionSheet(profile.id) },
            style = OnbButtonStyle.Secondary,
        )
        OnbButton(stringResource(R.string.profiles_remove_passcode), onClick = { popup.showPasscodeSheet(profile.id, PasscodeChange.Remove) }, style = OnbButtonStyle.Secondary)
    }
}

/** Preview of cover (~132 dp, 22 dp corners) + overlapping circular photo (with pencils on each). */
@Composable
private fun EditablePhotoAndCover(
    photo: Any?,
    coverKey: String,
    coverImageUrl: String?,
    coverVideoUrl: String?,
    coverEnabled: Boolean,
    onPickPhoto: () -> Unit,
    onPickCover: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(166.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(AppThemeState.palette.card)
                .alpha(if (coverEnabled) 1f else 0.45f)
                .clickable(onClick = onPickCover),
        ) {
            if (!coverImageUrl.isNullOrBlank() || !coverVideoUrl.isNullOrBlank()) {
                FadedCoverMedia(
                    pubkey = coverKey,
                    imageUrl = coverImageUrl,
                    videoUrl = coverVideoUrl,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.edit),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.profile_edit_cover_label),
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp)
                .size(86.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = if (pressed) 0.95f else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .border(3.dp, EditPage, CircleShape)
                    .background(ProfilePhotoGrey)
                    .clickable(interactionSource = interaction, indication = RemoteFocus, onClick = onPickPhoto),
            ) {
                if (photo != null) {
                    AsyncImage(
                        model = photo,
                        contentDescription = stringResource(R.string.profile_picture_cd),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painterResource(R.drawable.add),
                        contentDescription = stringResource(R.string.profile_picture_add_cd),
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(AppThemeState.palette.pillActiveBg)
                    .border(2.dp, EditPage, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.edit),
                    contentDescription = null,
                    tint = AppThemeState.palette.pillActiveText,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

private val VideoExtensions = setOf("mp4", "mov", "mkv", "webm", "3gp", "m4v", "avi")

private fun copyPickedCoverToCache(context: Context, uri: Uri): Pair<File, Boolean>? = runCatching {
    val resolver = context.contentResolver
    val mime = resolver.getType(uri)
    val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
    val ext = displayName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() }
    val outFile = File(context.cacheDir, "picked_cover_${System.currentTimeMillis()}.${ext ?: "tmp"}")
    resolver.openInputStream(uri)?.use { input ->
        outFile.outputStream().use { output -> input.copyTo(output) }
    } ?: return null
    if (outFile.length() <= 0L) {
        outFile.delete()
        return null
    }
    val isVideo = when {
        mime?.startsWith("video/") == true -> true
        ext != null && ext in VideoExtensions -> true
        else -> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(outFile.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            } catch (_: Exception) {
                false
            } finally {
                retriever.release()
            }
        }
    }
    outFile to isVideo
}.getOrNull()

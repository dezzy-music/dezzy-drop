// SocialEditScreen.kt: edit my profile, top and bottom (perfil-boceto 4 and 5) and the sheet for going private (perfil-boceto 8)

package com.mochyy.mochymusic.ui.screens.social

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.social.WhoCanWrite
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialEditScreen(navController: NavController, viewModel: SocialEditViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val form = state.form
    var askDiscard by remember { mutableStateOf(false) }
    var askPrivate by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { viewModel.pickAvatar(it) }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val video = uri != null && context.contentResolver.getType(uri)?.startsWith("video/") == true
        viewModel.pickCover(uri, video)
    }

    fun close() {
        if (viewModel.isDirty) askDiscard = true else navController.popBackStack()
    }
    BackHandler(enabled = !state.saving) { close() }

    Box(Modifier.fillMaxSize().background(Color(0xFF111112))) {
        Column(Modifier.fillMaxSize()) {
            // top bar: close, title, save (stays in place while the form scrolls)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
            ) {
                SocialIconButton(R.drawable.close, stringResource(R.string.social_close), { close() })
                SocialHeading(stringResource(R.string.social_edit_title), Modifier.weight(1f), size = 20)
                SocialButton(
                    text = stringResource(if (state.saving) R.string.social_saving else R.string.social_save),
                    onClick = { viewModel.save { navController.popBackStack() } },
                    enabled = state.canSave,
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = ltBottomInset() + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // cover
                Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                    val cover = state.newCover
                    when {
                        cover != null && state.newCoverIsVideo -> CoverMedia(state.pubkey, null, cover.toString(), Modifier.fillMaxSize())
                        cover != null -> CoverMedia(state.pubkey, cover.toString(), null, Modifier.fillMaxSize())
                        else -> CoverMedia(state.pubkey, state.banner, state.bannerVideo, Modifier.fillMaxSize())
                    }
                    Box(Modifier.fillMaxSize().background(coverFade(0.4f)))
                    SocialButton(
                        text = stringResource(R.string.social_edit_cover_change),
                        onClick = { coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                        primary = false,
                        icon = R.drawable.slow_motion_video,
                    )
                }
                Text(stringResource(R.string.social_edit_cover_hint), style = socialTextStyle(13, color = SocialColors.Soft))

                // photo
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.social_edit_avatar_change)) {
                            avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                ) {
                    SocialAvatar(state.pubkey, form.name.ifBlank { "?" }, state.newAvatar?.toString() ?: state.picture, 96.dp)
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(32.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.edit), contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                    }
                }

                OutlinedTextField(
                    value = form.name,
                    onValueChange = { v -> viewModel.edit { it.copy(name = v.take(SocialUser.NAME_MAX)) } },
                    label = { Text(stringResource(R.string.social_edit_name)) },
                    supportingText = { Text(stringResource(R.string.social_edit_counter, form.name.length, SocialUser.NAME_MAX)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.username,
                    onValueChange = { v -> viewModel.edit { it.copy(username = SocialUser.cleanUsername(v)) } },
                    label = { Text(stringResource(R.string.social_edit_username)) },
                    prefix = { Text("@") },
                    isError = !state.usernameOk,
                    supportingText = { if (!state.usernameOk) Text(stringResource(R.string.social_edit_username_error)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = form.about,
                    onValueChange = { v -> viewModel.edit { it.copy(about = v.take(SocialUser.ABOUT_MAX)) } },
                    label = { Text(stringResource(R.string.social_edit_about)) },
                    supportingText = { Text(stringResource(R.string.social_edit_counter, form.about.length, SocialUser.ABOUT_MAX)) },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )

                // public / private
                SectionTitle(stringResource(R.string.social_edit_account_is))
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard(
                        selected = !form.isPrivate,
                        title = stringResource(R.string.social_public),
                        description = stringResource(R.string.social_account_public_desc),
                        icon = R.drawable.globe,
                        modifier = Modifier.weight(1f),
                    ) { viewModel.edit { it.copy(isPrivate = false) } }
                    ChoiceCard(
                        selected = form.isPrivate,
                        title = stringResource(R.string.social_private),
                        description = stringResource(R.string.social_account_private_desc),
                        icon = R.drawable.lock,
                        modifier = Modifier.weight(1f),
                    ) { if (!form.isPrivate) askPrivate = true }
                }

                SectionTitle(stringResource(R.string.social_edit_shared))
                ToggleRow(stringResource(R.string.social_share_listening), stringResource(R.string.social_share_listening_desc), form.shareListening) { v ->
                    viewModel.edit { it.copy(shareListening = v) }
                }
                ToggleRow(stringResource(R.string.social_share_friends), stringResource(R.string.social_share_friends_desc), form.showFriends) { v ->
                    viewModel.edit { it.copy(showFriends = v) }
                }

                SectionTitle(stringResource(R.string.social_write_title))
                Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallChoice(stringResource(R.string.social_write_everyone), form.whoCanWrite == WhoCanWrite.EVERYONE, Modifier.weight(1f)) {
                        viewModel.edit { it.copy(whoCanWrite = WhoCanWrite.EVERYONE) }
                    }
                    SmallChoice(stringResource(R.string.social_write_friends), form.whoCanWrite == WhoCanWrite.FRIENDS, Modifier.weight(1f)) {
                        viewModel.edit { it.copy(whoCanWrite = WhoCanWrite.FRIENDS) }
                    }
                }

                state.error?.let {
                    Column(Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                        Text(stringResource(it), style = socialTextStyle(15, FontWeight.Medium, SocialColors.Danger))
                        SocialButton(
                            text = stringResource(R.string.social_retry),
                            onClick = { viewModel.save { navController.popBackStack() } },
                            primary = false,
                            enabled = state.canSave,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text(stringResource(R.string.social_discard_title)) },
            text = { Text(stringResource(R.string.social_discard_body)) },
            confirmButton = { TextButton(onClick = { askDiscard = false; navController.popBackStack() }) { Text(stringResource(R.string.social_discard)) } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text(stringResource(R.string.social_keep_editing)) } },
        )
    }
    if (askPrivate) {
        ModalBottomSheet(
            onDismissRequest = { askPrivate = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF1A1A1C),
        ) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = ltBottomInset() + 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(SocialColors.Peach), contentAlignment = Alignment.Center) {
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
                        Text(stringResource(res), style = socialTextStyle(15, color = Color.White))
                    }
                }
                Spacer(Modifier.height(4.dp))
                SocialButton(
                    text = stringResource(R.string.social_private_sheet_confirm),
                    onClick = { viewModel.edit { it.copy(isPrivate = true) }; askPrivate = false },
                    modifier = Modifier.fillMaxWidth(),
                )
                SocialTextButton(stringResource(R.string.social_cancel), { askPrivate = false })
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = socialTextStyle(14, FontWeight.Bold, SocialColors.Soft), modifier = Modifier.padding(top = 8.dp).semantics { heading() })
}

@Composable
private fun ChoiceCard(selected: Boolean, title: String, description: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color.White else SocialColors.Field)
            .border(2.dp, if (selected) SocialColors.Peach else Color.Transparent, RoundedCornerShape(20.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (selected) Color.Black else Color.White, modifier = Modifier.size(22.dp))
        Text(title, style = socialTextStyle(16, FontWeight.Bold, if (selected) Color.Black else Color.White))
        Text(description, style = socialTextStyle(13, color = if (selected) Color(0xFF555555) else SocialColors.Soft))
    }
}

@Composable
private fun SmallChoice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) Color.White else SocialColors.Field)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(text, style = socialTextStyle(15, FontWeight.Bold, if (selected) Color.Black else Color.White))
    }
}

/** Title, explanation and switch as one single node for TalkBack. */
@Composable
private fun ToggleRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = socialTextStyle(16, FontWeight.SemiBold))
            Text(description, style = socialTextStyle(13, color = SocialColors.Soft))
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

// SocialSettingsScreens.kt: "Red social" settings, Privacy, Notifications and Report (social-boceto 9, cuentas-boceto 4, 5, 7, 8)

package com.mochyy.mochymusic.ui.screens.social

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.SocialHomeShowKey
import com.mochyy.mochymusic.constants.SocialNotifyCommentsKey
import com.mochyy.mochymusic.constants.SocialNotifyFriendsListeningKey
import com.mochyy.mochymusic.constants.SocialNotifyLikesKey
import com.mochyy.mochymusic.constants.SocialNotifyMessagesKey
import com.mochyy.mochymusic.constants.SocialNotifyNearbyKey
import com.mochyy.mochymusic.constants.SocialNotifyRequestsKey
import com.mochyy.mochymusic.constants.SocialSnoozeUntilKey
import com.mochyy.mochymusic.social.ActionResult
import com.mochyy.mochymusic.social.ReportReason
import com.mochyy.mochymusic.social.WhoCanWrite
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date

// ───────────────────────────── Settings of your network ─────────────────────────────

@Composable
fun SocialSettingsScreen(navController: NavController, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val privacy by viewModel.privacy.collectAsStateWithLifecycle()
    val blocked by viewModel.blocked.collectAsStateWithLifecycle()
    val muted by viewModel.muted.collectAsStateWithLifecycle()
    val postIds by viewModel.postIds.collectAsStateWithLifecycle()
    val counting by viewModel.counting.collectAsStateWithLifecycle()
    val offline by viewModel.offline.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    var askWho by remember { mutableStateOf(false) }

    SocialPage(title = stringResource(R.string.social_settings_title), onBack = { navController.popBackStack() }) {
        OfflineBanner(offline)
        SocialSectionLabel(stringResource(R.string.social_settings_privacy))
        SettingRow(
            title = stringResource(R.string.social_settings_account),
            description = stringResource(R.string.social_settings_account_desc),
            value = stringResource(if (privacy.isPrivate) R.string.social_private else R.string.social_public),
            icon = R.drawable.lock,
            onClick = { navController.navigate(SocialRoutes.Privacy) },
        )
        SettingRow(
            title = stringResource(R.string.social_write_title),
            description = stringResource(R.string.social_settings_write_desc),
            value = stringResource(if (privacy.whoCanWrite == WhoCanWrite.EVERYONE) R.string.social_write_everyone else R.string.social_write_friends),
            icon = R.drawable.social_messages,
            onClick = { askWho = true },
        )
        SettingToggle(
            stringResource(R.string.social_share_listening),
            stringResource(R.string.social_share_listening_desc),
            privacy.listeningOn,
            { v -> viewModel.setPrivacy { it.copy(shareListening = v) } },
            enabled = !privacy.isPrivate,
        )
        val nearby by hiltViewModel<SocialNearbyViewModel>().state.collectAsStateWithLifecycle()
        val hoursLeft = ((nearby.expiresAt - java.time.Instant.now().epochSecond + 3599) / 3600).coerceAtLeast(1)
        SettingRow(
            title = stringResource(R.string.social_share_nearby),
            value = if (nearby.on) stringResource(R.string.social_nearby_row_on, hoursLeft) else stringResource(R.string.social_nearby_row_off),
            icon = R.drawable.location_on,
            onClick = { navController.navigate(SocialRoutes.Nearby) },
        )

        SocialSectionLabel(stringResource(R.string.social_settings_accounts))
        SettingRow(
            title = stringResource(R.string.social_blocked_title),
            description = stringResource(R.string.social_settings_blocked_desc),
            value = blocked.size.toString(),
            icon = R.drawable.social_block,
            onClick = { navController.navigate(SocialRoutes.Blocked) },
        )
        SettingRow(
            title = stringResource(R.string.social_muted_title),
            description = stringResource(R.string.social_settings_muted_desc),
            value = muted.size.toString(),
            icon = R.drawable.volume_off,
            onClick = { navController.navigate(SocialRoutes.Muted) },
        )

        SocialSectionLabel(stringResource(R.string.social_settings_you))
        var showOnHome by rememberPreference(SocialHomeShowKey, true)
        SettingToggle(stringResource(R.string.social_home_setting), stringResource(R.string.social_home_setting_desc), showOnHome, { showOnHome = it })
        SettingRow(
            title = stringResource(R.string.social_notifications_title),
            description = stringResource(R.string.social_settings_notifications_desc),
            icon = R.drawable.notification,
            onClick = { navController.navigate(SocialRoutes.Notifications) },
        )
        SettingRow(
            title = stringResource(R.string.call_settings_row),
            description = stringResource(R.string.call_settings_row_desc),
            icon = R.drawable.call,
            onClick = { navController.navigate("social/settings/calls") },
        )
        SettingRow(
            title = stringResource(R.string.social_settings_key),
            description = stringResource(R.string.social_settings_key_desc),
            icon = R.drawable.key,
            onClick = { navController.navigate(SocialRoutes.Key) },
        )
        SettingRow(
            title = stringResource(R.string.social_settings_servers),
            description = stringResource(R.string.social_settings_servers_desc),
            value = viewModel.serverCount.toString(),
            icon = R.drawable.wifi_proxy,
        )
        SettingRow(
            title = stringResource(R.string.social_delete_posts),
            description = stringResource(R.string.social_delete_posts_desc),
            icon = R.drawable.delete,
            danger = true,
            onClick = { if (!counting) viewModel.askDeletePosts() },
        )
        notice?.let { NoticeLine(it) }
    }

    if (askWho) {
        AlertDialog(
            onDismissRequest = { askWho = false },
            title = { Text(stringResource(R.string.social_write_title)) },
            text = {
                Column {
                    listOf(WhoCanWrite.EVERYONE to R.string.social_write_everyone, WhoCanWrite.FRIENDS to R.string.social_write_friends).forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = privacy.whoCanWrite == value, role = Role.RadioButton) {
                                    viewModel.setPrivacy { it.copy(whoCanWrite = value) }
                                    askWho = false
                                },
                        ) {
                            RadioButton(selected = privacy.whoCanWrite == value, onClick = null)
                            Spacer(Modifier.size(8.dp))
                            Text(stringResource(label))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { askWho = false }) { Text(stringResource(R.string.social_close)) } },
        )
    }
    // "Delete your posts": says how many were found and what deleting really does
    postIds?.let { ids ->
        if (ids.isEmpty()) {
            AlertDialog(
                onDismissRequest = { viewModel.closeDeletePosts() },
                title = { Text(stringResource(R.string.social_delete_none_title)) },
                text = { Text(stringResource(R.string.social_delete_none_body)) },
                confirmButton = { TextButton(onClick = { viewModel.closeDeletePosts() }) { Text(stringResource(R.string.social_close)) } },
            )
        } else {
            ConfirmSheet(
                icon = R.drawable.delete,
                title = pluralStringResource(R.plurals.social_delete_sheet_title, ids.size, ids.size),
                points = listOf(
                    R.drawable.check to stringResource(R.string.social_delete_sheet_1),
                    R.drawable.check to stringResource(R.string.social_delete_sheet_2, viewModel.serverCount),
                    R.drawable.globe to stringResource(R.string.social_delete_sheet_3),
                    R.drawable.lock to stringResource(R.string.social_delete_sheet_4),
                ),
                confirm = stringResource(R.string.social_delete_all),
                onConfirm = { viewModel.deletePosts() },
                onDismiss = { viewModel.closeDeletePosts() },
            )
        }
    }
}

// ───────────────────────────── Privacy ─────────────────────────────

@Composable
fun SocialPrivacyScreen(navController: NavController, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    val privacy by viewModel.privacy.collectAsStateWithLifecycle()
    val blocked by viewModel.blocked.collectAsStateWithLifecycle()
    var askPrivate by remember { mutableStateOf(false) }
    var askSignOut by remember { mutableStateOf(false) }

    SocialPage(title = stringResource(R.string.social_privacy_title), onBack = { navController.popBackStack() }) {
        SocialSectionLabel(stringResource(R.string.social_privacy_who_listens))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            AudienceCard(R.drawable.lock, R.string.social_audience_nobody, R.string.social_audience_nobody_desc, !privacy.listeningOn, Modifier.weight(1f)) {
                viewModel.setPrivacy { it.copy(shareListening = false) }
            }
            AudienceCard(R.drawable.group, R.string.social_audience_friends, R.string.social_audience_friends_desc, privacy.listeningOn, Modifier.weight(1f)) {
                if (!privacy.isPrivate) viewModel.setPrivacy { it.copy(shareListening = true) }
            }
        }
        SocialSectionLabel(stringResource(R.string.social_privacy_account))
        SettingToggle(
            stringResource(R.string.social_privacy_approve),
            stringResource(R.string.social_privacy_approve_desc),
            privacy.isPrivate,
            { on -> if (on) askPrivate = true else viewModel.setPrivacy { it.copy(isPrivate = false) } },
        )
        SettingToggle(
            stringResource(R.string.social_share_friends),
            stringResource(R.string.social_share_friends_desc),
            privacy.showFriends,
            { v -> viewModel.setPrivacy { it.copy(showFriends = v) } },
        )
        SettingRow(
            title = stringResource(R.string.social_privacy_words),
            description = stringResource(R.string.social_privacy_words_desc),
            onClick = { navController.navigate(SocialRoutes.Key) },
        )
        SettingRow(
            title = stringResource(R.string.social_blocked_title),
            description = if (blocked.isEmpty()) stringResource(R.string.social_none) else pluralStringResource(R.plurals.social_blocked_count, blocked.size, blocked.size),
            onClick = { navController.navigate(SocialRoutes.Blocked) },
        )
        Spacer(Modifier.height(12.dp))
        SocialTextButton(stringResource(R.string.social_sign_out), { askSignOut = true }, color = SocialColors.Danger)
    }

    if (askPrivate) {
        ConfirmSheet(
            icon = R.drawable.lock,
            title = stringResource(R.string.social_private_sheet_title),
            points = listOf(
                R.drawable.check to stringResource(R.string.social_private_sheet_1),
                R.drawable.check to stringResource(R.string.social_private_sheet_2),
                R.drawable.check to stringResource(R.string.social_private_sheet_3),
                R.drawable.globe to stringResource(R.string.social_private_sheet_4),
                R.drawable.edit to stringResource(R.string.social_private_sheet_5),
            ),
            confirm = stringResource(R.string.social_private_sheet_confirm),
            onConfirm = {
                askPrivate = false
                viewModel.setPrivacy { it.copy(isPrivate = true) }
            },
            onDismiss = { askPrivate = false },
        )
    }
    if (askSignOut) {
        AlertDialog(
            onDismissRequest = { askSignOut = false },
            title = { Text(stringResource(R.string.social_sign_out_title)) },
            text = { Text(stringResource(R.string.social_sign_out_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askSignOut = false
                    viewModel.signOut {
                        navController.navigate(SocialRoutes.Welcome) {
                            popUpTo(SocialRoutes.Me) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }) { Text(stringResource(R.string.social_sign_out_confirm)) }
            },
            dismissButton = { TextButton(onClick = { askSignOut = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
}

@Composable
private fun AudienceCard(icon: Int, title: Int, description: Int, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .heightIn(min = 96.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color.White else SocialColors.Field)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(icon),
            contentDescription = null,
            tint = if (selected) Color.Black else Color.White,
            modifier = Modifier.size(22.dp),
        )
        Text(stringResource(title), style = socialTextStyle(16, FontWeight.Bold, if (selected) Color.Black else Color.White))
        Text(stringResource(description), style = socialTextStyle(13, color = if (selected) Color(0xFF555555) else SocialColors.Soft))
    }
}

// ───────────────────────────── Notifications ─────────────────────────────

/**
 * Only the choices are kept here. The real notices (a request arrives, a message, a like) are part of the next
 * step and will read these same preferences.
 */
@Composable
fun SocialNotificationsScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var requests by rememberPreference(SocialNotifyRequestsKey, true)
    var messages by rememberPreference(SocialNotifyMessagesKey, true)
    var comments by rememberPreference(SocialNotifyCommentsKey, true)
    var likes by rememberPreference(SocialNotifyLikesKey, false)
    var listening by rememberPreference(SocialNotifyFriendsListeningKey, false)
    var nearby by rememberPreference(SocialNotifyNearbyKey, false)
    var snoozeUntil by rememberPreference(SocialSnoozeUntilKey, 0L)
    var askSnooze by remember { mutableStateOf(false) }
    // so the "until" line goes away when the time passes
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(snoozeUntil) {
        now = System.currentTimeMillis()
        if (snoozeUntil > now) {
            kotlinx.coroutines.delay(snoozeUntil - now)
            now = System.currentTimeMillis()
        }
    }
    val snoozed = snoozeUntil > now

    SocialPage(title = stringResource(R.string.social_notifications_title), onBack = { navController.popBackStack() }) {
        Spacer(Modifier.height(8.dp))
        SettingToggle(stringResource(R.string.social_notify_requests), stringResource(R.string.social_notify_requests_desc), requests, { requests = it })
        SettingToggle(stringResource(R.string.social_notify_messages), stringResource(R.string.social_notify_messages_desc), messages, { messages = it })
        SettingToggle(stringResource(R.string.social_notify_comments), stringResource(R.string.social_notify_comments_desc), comments, { comments = it })
        SettingToggle(stringResource(R.string.social_notify_likes), stringResource(R.string.social_notify_likes_desc), likes, { likes = it })
        SettingToggle(stringResource(R.string.social_notify_listening), stringResource(R.string.social_notify_listening_desc), listening, { listening = it })
        SettingToggle(stringResource(R.string.social_notify_nearby), stringResource(R.string.social_notify_nearby_desc), nearby, { nearby = it })
        Spacer(Modifier.height(12.dp))
        Box(Modifier.clip(RoundedCornerShape(20.dp)).background(SocialColors.Field)) {
            SettingRow(
                title = stringResource(R.string.social_snooze_title),
                description = if (snoozed) {
                    stringResource(R.string.social_snooze_until, DateFormat.getTimeFormat(context).format(Date(snoozeUntil)))
                } else {
                    stringResource(R.string.social_snooze_desc)
                },
                icon = R.drawable.notification,
                onClick = { if (snoozed) scope.launch { snoozeUntil = 0L } else askSnooze = true },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        Text(stringResource(R.string.social_notify_later), style = socialTextStyle(13, color = SocialColors.Soft), modifier = Modifier.padding(top = 12.dp))
    }

    if (askSnooze) {
        fun snoozeFor(millis: Long) {
            snoozeUntil = System.currentTimeMillis() + millis
            askSnooze = false
        }
        AlertDialog(
            onDismissRequest = { askSnooze = false },
            title = { Text(stringResource(R.string.social_snooze_title)) },
            text = {
                Column {
                    TextButton(onClick = { snoozeFor(60 * 60_000L) }) { Text(stringResource(R.string.social_snooze_1h)) }
                    TextButton(onClick = { snoozeFor(8 * 60 * 60_000L) }) { Text(stringResource(R.string.social_snooze_8h)) }
                    TextButton(onClick = {
                        val tomorrow = Calendar.getInstance().apply {
                            add(Calendar.DAY_OF_YEAR, 1)
                            set(Calendar.HOUR_OF_DAY, 8)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                        }
                        snoozeFor(tomorrow.timeInMillis - System.currentTimeMillis())
                    }) { Text(stringResource(R.string.social_snooze_tomorrow)) }
                }
            },
            confirmButton = { TextButton(onClick = { askSnooze = false }) { Text(stringResource(R.string.social_cancel)) } },
        )
    }
}

// ───────────────────────────── Report ─────────────────────────────

private val reasonLabels = listOf(
    ReportReason.SPAM to R.string.social_report_spam,
    ReportReason.PROFANITY to R.string.social_report_profanity,
    ReportReason.NUDITY to R.string.social_report_nudity,
    ReportReason.ILLEGAL to R.string.social_report_illegal,
    ReportReason.IMPERSONATION to R.string.social_report_impersonation,
    ReportReason.OTHER to R.string.social_report_other,
)

@Composable
fun SocialReportScreen(navController: NavController, viewModel: SocialNetworkViewModel = hiltViewModel()) {
    // the person comes from the route; the Navigation arguments are read by a tiny holder so this screen can share the view model
    val holder: SocialReportTarget = hiltViewModel()
    val pubkey = holder.pubkey
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val user = profiles[pubkey]
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(ReportReason.SPAM) }
    var note by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }

    LaunchedEffect(pubkey) { if (user == null) viewModel.profile(pubkey) }

    SocialPage(title = stringResource(R.string.social_report_title), onBack = { navController.popBackStack() }) {
        PersonRow(pubkey, user, onClick = null)
        if (sent) {
            Text(stringResource(R.string.social_report_sent_title), style = socialTextStyle(20, FontWeight.ExtraBold), modifier = Modifier.padding(top = 16.dp))
            Text(stringResource(R.string.social_report_sent_body), style = socialTextStyle(15, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 8.dp))
            SocialButton(stringResource(R.string.social_done), { navController.popBackStack() }, modifier = Modifier.fillMaxWidth())
        } else {
            Text(stringResource(R.string.social_report_question), style = socialTextStyle(15, FontWeight.SemiBold, SocialColors.Soft), modifier = Modifier.padding(top = 8.dp))
            reasonLabels.forEach { (value, label) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .selectable(selected = reason == value, role = Role.RadioButton) { reason = value },
                ) {
                    RadioButton(selected = reason == value, onClick = null)
                    Spacer(Modifier.size(12.dp))
                    Text(stringResource(label), style = socialTextStyle(16))
                }
            }
            TextField(
                value = note,
                onValueChange = { note = it.take(300) },
                placeholder = { Text(stringResource(R.string.social_report_note), style = socialTextStyle(14, color = SocialColors.Soft)) },
                textStyle = socialTextStyle(15),
                keyboardOptions = KeyboardOptions.Default,
                shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = SocialColors.Field,
                    unfocusedContainerColor = SocialColors.Field,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Text(stringResource(R.string.social_report_footer), style = socialTextStyle(13, color = SocialColors.Soft), modifier = Modifier.padding(vertical = 12.dp))
            if (failed) NoticeLine(R.string.social_failed)
            SocialButton(
                text = stringResource(R.string.social_report_send),
                onClick = {
                    sending = true
                    failed = false
                    scope.launch {
                        val result = viewModel.sendReport(pubkey, reason, note)
                        sending = false
                        if (result == ActionResult.REJECTED) failed = true else sent = true
                    }
                },
                enabled = !sending,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Reads the `pubkey` argument of the report route. */
@dagger.hilt.android.lifecycle.HiltViewModel
class SocialReportTarget @javax.inject.Inject constructor(savedStateHandle: SavedStateHandle) : androidx.lifecycle.ViewModel() {
    val pubkey: String = savedStateHandle.get<String>("pubkey")?.lowercase().orEmpty()
}

// SocialNetworkKit.kt: the pieces the friends, settings and account screens of part 2 share (page, rows, switches, confirm sheet)

package com.mochyy.mochymusic.ui.screens.social

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.SocialUser
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset

/** The link a card QR holds and "Copy link" copies. The scanner and the add box read it with `SocialRepository.parsePublicKey`. */
internal fun socialLink(npub: String): String = "dezzy://social?npub=$npub"

internal fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** "2 days ago" in the phone's language. [seconds] is a Nostr time. */
internal fun relativeTime(seconds: Long): String =
    DateUtils.getRelativeTimeSpanString(seconds * 1000L, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

/** A dark page with a back button and a title, scrolling when the content is long. */
@Composable
internal fun SocialPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(SocialColors.Ink)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(top = ltTopInset() + 8.dp, start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            SocialIconButton(R.drawable.arrow_back, stringResource(R.string.social_back), onBack)
            SocialHeading(title, Modifier.weight(1f), size = 22)
            trailing?.invoke(this)
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = ltBottomInset() + 24.dp),
            content = content,
        )
    }
}

@Composable
internal fun SocialSectionLabel(text: String) {
    Text(
        text,
        style = socialTextStyle(14, FontWeight.Bold, SocialColors.Soft),
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp).semantics { heading() },
    )
}

/** A person in a list: photo, name, a small line, and whatever goes on the right. */
@Composable
internal fun PersonRow(
    pubkey: String,
    user: SocialUser?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    note: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val name = user?.name?.takeIf { it.isNotBlank() } ?: stringResource(R.string.social_user_short, pubkey.take(6))
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
    ) {
        SocialAvatar(pubkey, name, user?.picture, 48.dp)
        Column(Modifier.weight(1f)) {
            Text(name, style = socialTextStyle(16, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            user?.handle?.let { Text(it, style = socialTextStyle(13, color = SocialColors.Soft), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            note?.let { Text(it, style = socialTextStyle(13, color = SocialColors.Peach), maxLines = 2) }
        }
        trailing()
    }
}

/** A small pill button for a row (Accept, Cancel, Unblock, Add). */
@Composable
internal fun SocialPill(text: String, onClick: () -> Unit, primary: Boolean = false, enabled: Boolean = true) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (primary) Color.White else SocialColors.Glass)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
    ) {
        Text(text, style = socialTextStyle(14, FontWeight.Bold, (if (primary) Color.Black else Color.White).copy(alpha = if (enabled) 1f else 0.5f)))
    }
}

/** A round 48 dp icon button used for the "X" that rejects. */
@Composable
internal fun SocialRoundIcon(icon: Int, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(SocialColors.Glass)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}

/** A line of a settings list: icon, title, small text, a value on the right and a chevron when it leads somewhere. */
@Composable
internal fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    value: String? = null,
    icon: Int? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = if (danger) SocialColors.Danger else Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = socialTextStyle(16, FontWeight.SemiBold, if (danger) SocialColors.Danger else Color.White))
            if (description != null) Text(description, style = socialTextStyle(13, color = SocialColors.Soft))
        }
        if (value != null) Text(value, style = socialTextStyle(14, color = SocialColors.Soft))
        if (onClick != null && !danger) {
            Icon(painterResource(R.drawable.navigate_next), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp))
        }
    }
}

/** Title, explanation and switch as one single node for TalkBack. */
@Composable
internal fun SettingToggle(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = socialTextStyle(16, FontWeight.SemiBold))
            Text(description, style = socialTextStyle(13, color = SocialColors.Soft))
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * The sheet that says what an action really does before it is done (block, delete, make private).
 * Each point is an icon and a line; [danger] colours the round icon and the button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConfirmSheet(
    icon: Int,
    title: String,
    points: List<Pair<Int, String>>,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SocialColors.SheetSurface,
    ) {
        Column(
            Modifier.padding(horizontal = 24.dp).padding(bottom = ltBottomInset() + 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(SocialColors.Peach), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), contentDescription = null, tint = Color(0xFF3A1A0A), modifier = Modifier.size(26.dp))
            }
            SocialHeading(title, size = 28)
            points.forEach { (pointIcon, text) ->
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(painterResource(pointIcon), contentDescription = null, tint = SocialColors.Soft, modifier = Modifier.size(20.dp))
                    Text(text, style = socialTextStyle(15, color = Color.White))
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(SocialColors.Peach.copy(alpha = if (enabled) 1f else 0.4f))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onConfirm)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Text(confirm, style = socialTextStyle(16, FontWeight.Bold, Color(0xFF3A1A0A)))
            }
            SocialTextButton(stringResource(R.string.social_cancel), onDismiss)
        }
    }
}

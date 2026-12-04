// ListenTogetherCreateScreen.kt: make a room: the song that plays is its cover, it starts private, two switches for the guests

package com.mochyy.mochymusic.ui.screens.listentogether

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.InterFontFamily

@Composable
fun ListenTogetherCreateScreen(navController: NavController, viewModel: ListenTogetherViewModel = hiltViewModel()) {
    val roomState by viewModel.roomState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val asleep by viewModel.asleep.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val pc = LocalPlayerConnection.current
    val meta = pc?.mediaMetadata?.collectAsStateWithLifecycle()?.value

    var name by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (name == null) name = viewModel.savedName() }
    var isPublic by rememberSaveable { mutableStateOf(false) }
    var canControl by rememberSaveable { mutableStateOf(false) }
    var canAdd by rememberSaveable { mutableStateOf(true) }

    val inRoom = roomState != null
    LaunchedEffect(inRoom) {
        if (inRoom) {
            navController.navigate(LtRoutes.Room) {
                popUpTo(LtRoutes.Entry) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val shownName = name.orEmpty()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        CoverHero(meta?.thumbnailUrl, 400.dp)
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(196.dp))
            Column(Modifier.padding(horizontal = 16.dp)) {
                LtText(stringResource(R.string.lt_preview), size = 13.sp, color = Color.White.copy(alpha = 0.8f))
                Row(
                    Modifier.padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Face(shownName.ifBlank { "?" }, shownName.ifBlank { "me" }, 44.dp)
                    LtText(
                        stringResource(R.string.lt_room_of, shownName.ifBlank { stringResource(R.string.lt_default_name) }),
                        size = 30.sp,
                        weight = FontWeight.ExtraBold,
                        letterSpacing = (-1.2).sp,
                        maxLines = 2,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 520.dp)
                    .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                    .background(Color(0xFF140E0F).copy(alpha = 0.92f))
                    .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = ltBottomInset() + 24.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VisibilityChoice(R.drawable.lock, R.string.lt_private, R.string.lt_private_sub, selected = !isPublic, modifier = Modifier.weight(1f)) { isPublic = false }
                    VisibilityChoice(R.drawable.globe, R.string.lt_public, R.string.lt_public_sub, selected = isPublic, modifier = Modifier.weight(1f)) { isPublic = true }
                }
                Spacer(Modifier.height(22.dp))
                LtText(stringResource(R.string.lt_your_name), size = 15.sp, weight = FontWeight.SemiBold, color = LtSoft)
                Spacer(Modifier.height(8.dp))
                NameField(shownName) { name = it.take(24) }
                Spacer(Modifier.height(22.dp))
                LtText(stringResource(R.string.lt_guests_can), size = 15.sp, weight = FontWeight.SemiBold, color = LtSoft)
                SwitchRow(stringResource(R.string.lt_guest_control), stringResource(R.string.lt_guest_control_sub), canControl) { canControl = it }
                SwitchRow(stringResource(R.string.lt_guest_add), stringResource(R.string.lt_guest_add_sub), canAdd) { canAdd = it }
                if (error != null || asleep) {
                    LtText(
                        if (asleep) stringResource(R.string.lt_asleep_body) else error.orEmpty(),
                        size = 13.sp,
                        color = Color(0xFFFFB0B0),
                        modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                Spacer(Modifier.height(24.dp))
                LtPill(
                    text = stringResource(if (busy) R.string.lt_connecting else R.string.listen_together_create_room),
                    onClick = { viewModel.createRoom(shownName, isPublic, canControl, canAdd) },
                    filled = true,
                    height = 58.dp,
                    enabled = !busy && name != null,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        LtIconButton(
            icon = R.drawable.close,
            description = stringResource(R.string.close),
            onClick = { navController.navigateUp() },
            modifier = Modifier.padding(start = 16.dp, top = ltTopInset() + 8.dp),
        )
    }
}

@Composable
private fun VisibilityChoice(
    @DrawableRes icon: Int,
    title: Int,
    subtitle: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fg = if (selected) Color.Black else Color.White
    Column(
        modifier
            .heightIn(min = 128.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(if (selected) Color.White else Color.White.copy(alpha = 0.08f))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
    ) {
        Icon(painterResource(icon), null, tint = fg, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(16.dp))
        LtText(stringResource(title), size = 18.sp, weight = FontWeight.SemiBold, color = fg)
        LtText(stringResource(subtitle), size = 13.sp, color = if (selected) Color(0xFF444444) else LtSoft)
    }
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontFamily = InterFontFamily, fontSize = 16.sp, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(LtField)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) { inner() }
        },
    )
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 66.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LtText(title, size = 16.sp, weight = FontWeight.SemiBold)
            LtText(subtitle, size = 13.sp, color = LtSoft)
        }
        // 54 x 32 track with a 26 dp knob, the way the sketch draws it
        Box(
            Modifier
                .size(width = 54.dp, height = 32.dp)
                .clip(CircleShape)
                .background(if (checked) LtAccent else Color.White.copy(alpha = 0.18f)),
        ) {
            Box(
                Modifier
                    .padding(3.dp)
                    .padding(start = if (checked) 22.dp else 0.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (checked) LtAccentInk else Color.White),
            )
        }
    }
}

// ExKit.kt: the page frame and small pieces of the Climate, Flashlights, Alarm, Capsule and Dedication screens.
// Same colors as the other Experiences screens (light, dark or the wallpaper image behind).

package com.mochyy.mochymusic.ui.screens.extras

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.experiences.ExperienceSurface
import com.mochyy.mochymusic.ui.screens.experiences.experiencePageColor
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.LocalAppPalette

@Composable
internal fun ExPage(title: String, navController: NavController, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalAppPalette.current
    Box(Modifier.fillMaxSize().background(experiencePageColor())) {
        Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ navController.popBackStack() }) {
                    Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.mapv2_back), tint = palette.primary)
                }
                ExText(title, size = 22, bold = true)
            }
            Column(Modifier.padding(top = 12.dp, bottom = com.mochyy.mochymusic.ui.component.barsBottomPadding() + 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}

@Composable
internal fun ExText(text: String, size: Int = 14, bold: Boolean = false, secondary: Boolean = false, accent: Boolean = false) {
    val palette = LocalAppPalette.current
    Text(
        text, fontFamily = InterFontFamily, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        color = when { accent -> palette.accent; secondary -> palette.secondary; else -> palette.primary },
    )
}

@Composable
internal fun ExCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    ExperienceSurface(modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun ExButton(label: String, selected: Boolean = true, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val palette = LocalAppPalette.current
    val base = modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick)
    val body: @Composable () -> Unit = {
        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(
                label, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                color = if (selected) palette.pillActiveText else palette.primary,
            )
        }
    }
    if (selected) Box(base.background(palette.pillActiveBg)) { body() }
    else ExperienceSurface(base, shape = CircleShape, surface = palette.chip) { body() }
}

@Composable
internal fun ExSwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            ExText(title, size = 16, bold = true)
            if (detail != null) ExText(detail, size = 12, secondary = true)
        }
        Switch(checked, onChange)
    }
}

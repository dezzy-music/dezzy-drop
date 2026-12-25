// AddDeviceSheet.kt

package com.mochyy.mochymusic.ui.screens.devices

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.link.LinkPeer
import com.mochyy.mochymusic.link.PairingCode
import com.mochyy.mochymusic.ui.player.menu.MenuRowSurface
import com.mochyy.mochymusic.ui.theme.InterFontFamily

// this phone's code in big type, with a barcode strip made from it and a line saying which device it is
@Composable
internal fun PairingCodeBlock(code: PairingCode?) {
    val digits = code?.code ?: "––––––"
    CodeWithBars(text = digits.take(3) + "  " + digits.drop(3), seed = digits + Build.MODEL.orEmpty())
    Spacer(Modifier.height(4.dp))
    val caption = listOfNotNull(
        digits.take(3) + " " + digits.drop(3),
        "ANDROID ${Build.VERSION.RELEASE}",
        code?.deviceName?.uppercase(),
        code?.address,
    ).joinToString("  ·  ")
    Text(caption, fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

// a code in big type over a barcode strip made from [seed]; the screen that links a computer shows its code the same way
@Composable
internal fun CodeWithBars(text: String, seed: String, letterSpacing: TextUnit = 10.sp) {
    Text(
        text,
        fontFamily = FontFamily.Monospace,
        fontSize = 40.sp,
        letterSpacing = letterSpacing,
        color = DevicePrimary,
        maxLines = 1,
    )
    Spacer(Modifier.height(8.dp))
    val bars = remember(seed) { barsFor(seed) }
    val barColor = DevicePrimary.copy(alpha = 0.85f)
    Canvas(Modifier.width(220.dp).height(20.dp)) {
        val unit = size.width / bars.sum()
        var x = 0f
        bars.forEachIndexed { index, width ->
            if (index % 2 == 0) drawRect(barColor, Offset(x, 0f), Size(width * unit, size.height))
            x += width * unit
        }
    }
}

// bar and gap widths, one to three units each, worked out from the characters so every code draws its own strip
private fun barsFor(seed: String): List<Int> = buildList {
    seed.forEach { char ->
        val bits = char.code
        add(1 + (bits and 1) + (bits shr 3 and 1))
        add(1 + (bits shr 1 and 1))
        add(1 + (bits shr 2 and 1))
    }
}

// a device in pairing mode nearby, with a button to type its code
@Composable
internal fun DetectedRow(peer: LinkPeer, onConnect: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MenuRowSurface)
            .clickable(onClick = onConnect)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(peer.kind.icon, contentDescription = null, tint = DevicePrimary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(peer.name, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = DevicePrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(peer.kind.label(), fontFamily = InterFontFamily, fontSize = 12.sp, color = Muted)
        }
        PillButton(stringResource(R.string.devices_connect), onClick = onConnect)
    }
}


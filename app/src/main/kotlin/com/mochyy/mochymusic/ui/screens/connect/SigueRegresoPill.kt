package com.mochyy.mochymusic.ui.screens.connect

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.connect.DezzyConnectSession

/**
 * "Sigue en la PC": cuando la música pasó a la computadora, el celular dice «Pasó a tu PC /
 * Toca para traerla de vuelta» (como el boceto). Usa los colores del tema, así sirve en claro y oscuro.
 * No se pinta si la música no está en una PC.
 */
@Composable
fun SigueRegresoPill(modifier: Modifier = Modifier) {
    val role by DezzyConnectSession.role.collectAsStateWithLifecycle()
    val members by DezzyConnectSession.members.collectAsStateWithLifecycle()
    if (role != DezzyConnectSession.Role.REMOTE || members.firstOrNull()?.kind != "pc") return
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.92f))
            .clickable(role = Role.Button) { DezzyConnectSession.bringHere() }
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(R.string.sigue_moved_title),
            color = scheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.sigue_moved_sub),
            color = scheme.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center,
        )
    }
}

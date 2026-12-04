// the first onboarding page: Dezzy's character under a big welcome, a tap anywhere moves on

package com.mochyy.mochymusic.ui.screens.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.damageBoundary
import com.mochyy.mochymusic.ui.screens.setup.welcome.DezzyWelcomeArt
import com.mochyy.mochymusic.ui.screens.setup.welcome.WelcomeColors
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import kotlin.math.min

@Composable
fun WelcomeStep(isHiding: Boolean, onNext: () -> Unit) {
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    val leave by animateFloatAsState(
        targetValue = if (isHiding) 1f else 0f,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "welcomeLeave",
    )
    // the title grows with the system font only up to 130%, so it never runs into the graffiti on short screens
    val fontScale = LocalDensity.current.fontScale

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WelcomeColors.Page)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = stringResource(R.string.next),
                role = Role.Button,
                onClick = onNext,
            )
            // the art moves every frame; bounded, it never makes the app behind the sheet repaint
            .damageBoundary(),
    ) {
        DezzyWelcomeArt(Modifier.graphicsLayer { alpha = 1f - leave })

        Text(
            text = stringResource(R.string.dezzy_welcome),
            color = Color.White,
            fontFamily = InterFontFamily,
            fontSize = (45f * min(fontScale, 1.3f) / fontScale).sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 24.dp, end = 24.dp)
                .semantics { heading() }
                .graphicsLayer {
                    alpha = enter.value * (1f - leave)
                    translationY = (1f - enter.value) * 18.dp.toPx()
                },
        )

        Text(
            text = stringResource(R.string.welcome_tap_anywhere),
            color = Color(0xFF8C8C8C),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
                .graphicsLayer { alpha = enter.value * (1f - leave) },
        )
    }
}

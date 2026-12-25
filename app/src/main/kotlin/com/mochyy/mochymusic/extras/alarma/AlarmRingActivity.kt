// AlarmRingActivity.kt: the wake-up screen. It shows over the lock screen, the sky turns from night to sunrise as the volume
// rises, and "Slide to turn off" stops the alarm. Colors here are the sunrise of the design, not the app theme.

package com.mochyy.mochymusic.extras.alarma

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

class AlarmRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            val progress by AlarmService.progress.collectAsState()
            val ringing by AlarmService.ringing.collectAsState()
            val greeting by AlarmService.greeting.collectAsState()
            var now by remember { mutableStateOf(LocalDateTime.now()) }
            LaunchedEffect(Unit) {
                while (true) {
                    now = LocalDateTime.now()
                    delay(10_000)
                }
            }
            LaunchedEffect(ringing) { if (!ringing && progress > 0f) finish() }

            val top = lerp(Color(0xFF1B1530), Color(0xFF7A5A9A), progress)
            val bottom = lerp(Color(0xFF2A1F3D), Color(0xFFF2A65A), progress)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom)))) {
                Column(Modifier.fillMaxSize().statusBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()).replaceFirstChar { it.titlecase() },
                        color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp,
                    )
                    Text(now.format(DateTimeFormatter.ofPattern("H:mm")), color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.padding(bottom = (progress * 40f).dp).size(160.dp).clip(CircleShape)
                                .background(lerp(Color(0xFFFFB86B), Color(0xFFFFF1B8), progress)),
                        )
                    }
                    Text(greeting, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Box(Modifier.height(20.dp))
                    SlideToStop { AlarmService.stop(this@AlarmRingActivity); finish() }
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun SlideToStop(onDone: () -> Unit) {
    val thumb = 56.dp
    BoxWithConstraints(Modifier.fillMaxWidth().height(thumb + 8.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))) {
        val maxPx = with(LocalDensity.current) { (maxWidth - thumb - 8.dp).toPx() }
        var x by remember { mutableFloatStateOf(0f) }
        Text(
            stringResource(R.string.extras_alarm_swipe), color = Color.White, fontSize = 15.sp,
            modifier = Modifier.align(Alignment.Center),
        )
        Box(
            Modifier.offset { IntOffset(x.roundToInt(), 0) }.padding(4.dp).size(thumb).clip(CircleShape).background(Color.White)
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { d -> x = (x + d).coerceIn(0f, maxPx) },
                    onDragStopped = { if (x >= maxPx * 0.85f) onDone() else x = 0f },
                ),
        )
    }
}

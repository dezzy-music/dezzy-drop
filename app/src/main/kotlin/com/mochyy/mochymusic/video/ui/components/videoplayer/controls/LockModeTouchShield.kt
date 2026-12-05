// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.videoplayer.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import com.mochyy.mochymusic.R

@Composable
fun LockModeTouchShield(
    onRevealUnlock: () -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val unlockLabel = stringResource(R.string.vid_player_unlock_controls)

    Box(
        modifier =
            modifier
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            onRevealUnlock()
                            event.changes.forEach { it.consume() }
                        }
                    }
                }.semantics {
                    onClick(label = unlockLabel) {
                        onUnlock()
                        true
                    }
                },
    )
}

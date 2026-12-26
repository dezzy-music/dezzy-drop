package com.mochyy.mochymusic.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.CoverDoubleTap
import com.mochyy.mochymusic.ui.component.PopupSheetHandle
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetLabel
import com.mochyy.mochymusic.ui.component.SheetOptionRow
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.utils.stableSystemBars

// how a double tap on the cover reads in settings
@Composable
internal fun coverDoubleTapName(mode: CoverDoubleTap): String = stringResource(
    when (mode) {
        CoverDoubleTap.PAUSE -> R.string.player_double_tap_pause
        CoverDoubleTap.LIKE -> R.string.player_double_tap_like
        CoverDoubleTap.NOTHING -> R.string.player_double_tap_nothing
    },
)

// picks what a double tap on the cover does, in every player
fun PopupSheetState.showCoverDoubleTapSheet(selected: CoverDoubleTap, onSelect: (CoverDoubleTap) -> Unit) {
    var sheet: PopupSheetHandle? = null
    sheet = showWithHandle {
        CoverDoubleTapPicker(selected) { picked ->
            onSelect(picked)
            sheet?.dismiss()
        }
    }
}

@Composable
private fun CoverDoubleTapPicker(selected: CoverDoubleTap, onPick: (CoverDoubleTap) -> Unit) {
    val navBottom = WindowInsets.stableSystemBars.asPaddingValues().calculateBottomPadding()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = sheetHandleRoom(), bottom = 12.dp + navBottom),
    ) {
        SheetLabel(stringResource(R.string.player_double_tap_cover), Modifier.padding(start = 4.dp, bottom = 4.dp))
        for (mode in CoverDoubleTap.entries) {
            SheetOptionRow(
                title = coverDoubleTapName(mode),
                subtitle = stringResource(
                    when (mode) {
                        CoverDoubleTap.PAUSE -> R.string.player_double_tap_pause_desc
                        CoverDoubleTap.LIKE -> R.string.player_double_tap_like_desc
                        CoverDoubleTap.NOTHING -> R.string.player_double_tap_nothing_desc
                    },
                ),
                subtitleLines = 2,
                onClick = { onPick(mode) },
                leading = { ChoiceMark(mode == selected) },
            )
        }
    }
}

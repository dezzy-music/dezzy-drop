// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.shared.quickactions

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel

/**
 * The activity's [QuickActionsViewModel]. Cards, menus and search share it, so a route that opens a
 * menu never builds a second copy with its own subscription observers.
 */
@Composable
fun sharedQuickActionsViewModel(): QuickActionsViewModel {
    val activity = LocalContext.current as? ComponentActivity
    return if (activity != null) hiltViewModel(activity) else hiltViewModel()
}

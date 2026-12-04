// RecognizeHistoryScreen.kt: every song Dezzy recognized (screen 8), plus the two shortcuts for recognizing from outside the app

package com.mochyy.mochymusic.ui.screens.recognize

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.RecognitionHistory
import com.mochyy.mochymusic.recognition.RecognizeBubble
import com.mochyy.mochymusic.recognition.RecognizeTileService
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val PrefsName = "recognize_ui"
private const val TileCardDone = "tile_card_done"

@Composable
fun RecognizeHistoryScreen(
    navController: NavController,
    viewModel: RecognizeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    val songs by remember(query) { viewModel.history(query) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val hasHistory by viewModel.hasHistory.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var canOverlay by remember { mutableStateOf(RecognizeBubble.canShow(context)) }
    var tileCardDone by remember { mutableStateOf(context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE).getBoolean(TileCardDone, false)) }
    // back from the system screen where the permission is given
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canOverlay = RecognizeBubble.canShow(context) }

    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val today = remember { LocalDate.now() }
    val dateFormat = remember { DateTimeFormatter.ofPattern("dd/MMM/yyyy", Locale.getDefault()) }
    val timeFormat = remember { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
    val groups = remember(songs) { songs.groupBy { it.recognizedAt.toLocalDate() }.toList() }

    RecognizePage {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BackButton(onClick = { navController.popBackStack() })
                Heading(stringResource(R.string.recognize_history_title), modifier = Modifier.weight(1f), size = 22)
                if (hasHistory) {
                    TextButton(onClick = { confirmClear = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.recognize_clear_all), color = palette.primary, fontSize = 14.sp)
                    }
                }
            }
            SearchBox(query, onChange = { query = it }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottom + 96.dp),
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !tileCardDone && query.isBlank()) {
                    item(key = "tile_card") {
                        InfoCard(
                            title = stringResource(R.string.recognize_tile_card_title),
                            body = stringResource(R.string.recognize_tile_card_body),
                            button = stringResource(R.string.recognize_tile_card_add),
                            onClick = {
                                requestTile(context) {
                                    context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE).edit().putBoolean(TileCardDone, true).apply()
                                    tileCardDone = true
                                }
                            },
                        )
                    }
                }
                if (!canOverlay && query.isBlank()) {
                    item(key = "bubble_card") {
                        InfoCard(
                            title = stringResource(R.string.recognize_bubble_card_title),
                            body = stringResource(R.string.recognize_bubble_card_body),
                            button = stringResource(R.string.recognize_bubble_card_allow),
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                        )
                    }
                }
                if (songs.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            stringResource(if (query.isBlank()) R.string.recognize_history_empty else R.string.recognize_history_no_matches),
                            color = palette.secondary,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }
                groups.forEach { (date, entries) ->
                    item(key = "header_$date") {
                        Heading(
                            when (date) {
                                today -> stringResource(R.string.recognize_today)
                                today.minusDays(1) -> stringResource(R.string.recognize_yesterday)
                                else -> date.format(dateFormat)
                            },
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp, start = 8.dp),
                            size = 16,
                        )
                    }
                    items(entries, key = { it.id }) { entry ->
                        HistoryRow(
                            entry = entry,
                            time = entry.recognizedAt.format(timeFormat),
                            onOpen = { navController.navigate("recognize/result/${entry.id}") },
                            onDelete = { viewModel.delete(entry.id) },
                        )
                    }
                }
            }
        }

        PillButton(
            stringResource(R.string.recognize_tile_label),
            onClick = { navController.navigate("recognize") },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottom + 16.dp),
            icon = Icons.Rounded.Mic,
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(R.string.recognize_clear_title)) },
            text = { Text(stringResource(R.string.recognize_clear_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearAll()
                    confirmClear = false
                }) { Text(stringResource(R.string.recognize_clear_all)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.recognize_action_cancel)) }
            },
        )
    }
}

@Composable
private fun SearchBox(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(palette.field, RoundedCornerShape(50))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MaterialIcon(Icons.Rounded.Search, contentDescription = null, tint = palette.secondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(stringResource(R.string.recognize_history_search), color = palette.placeholder, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = palette.primary, fontSize = 15.sp),
                cursorBrush = SolidColor(palette.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Box(
                Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button) { onChange("") },
                contentAlignment = Alignment.Center,
            ) {
                MaterialIcon(Icons.Rounded.Close, contentDescription = stringResource(R.string.recognize_action_cancel), tint = palette.secondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun HistoryRow(entry: RecognitionHistory, time: String, onOpen: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = entry.coverArtUrl ?: entry.coverArtHqUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(palette.tile),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = palette.primary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(entry.artist, color = palette.secondary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(time, color = palette.secondary, fontSize = 12.sp)
        Box {
            Box(
                Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button) { menu = true },
                contentAlignment = Alignment.Center,
            ) {
                MaterialIcon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.recognize_more_options), tint = palette.secondary)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.recognize_delete)) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(bottom = 12.dp)
            .fillMaxWidth()
            .background(palette.tile, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Heading(title, size = 16)
        Text(body, color = palette.secondary, fontSize = 14.sp)
        Spacer(Modifier.size(4.dp))
        PillButton(button, onClick = onClick)
    }
}

// the system asks the person; whatever the answer, the card is done: it is either added, was already there, or was turned down
private fun requestTile(context: Context, done: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val manager = context.getSystemService(StatusBarManager::class.java) ?: return
    manager.requestAddTileService(
        ComponentName(context, RecognizeTileService::class.java),
        context.getString(R.string.recognize_tile_label),
        Icon.createWithResource(context, R.drawable.ic_recognize),
        ContextCompat.getMainExecutor(context),
    ) { _ -> done() }
}

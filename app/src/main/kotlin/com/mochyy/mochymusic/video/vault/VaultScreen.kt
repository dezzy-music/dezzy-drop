package com.mochyy.mochymusic.video.vault

import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.theme.LocalAppPalette
import com.mochyy.mochymusic.video.ui.components.layout.LocalFlowSnackbarHostState
import com.mochyy.mochymusic.video.ui.components.layout.flowBottomContentPadding
import com.mochyy.mochymusic.video.utils.formatDurationMillis
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class PinMode { Create, Enter, Change }

private tailrec fun Context.findFragmentActivity(): FragmentActivity? =
    when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }

/** The private vault: locked until the phone's lock (or the vault's own PIN) says it is you. */
@Composable
internal fun VaultScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val snackbar = LocalFlowSnackbarHostState.current
    val unlocked by VaultSession.unlocked.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    var pinMode by remember { mutableStateOf<PinMode?>(null) }
    var playing by remember { mutableStateOf<VaultVideo?>(null) }
    var deleting by remember { mutableStateOf<VaultVideo?>(null) }
    var busy by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(VaultPin.exists(context)) }
    var biometric by remember { mutableStateOf(VaultPin.biometricsEnabled(context)) }
    var prompt by remember { mutableStateOf<androidx.biometric.BiometricPrompt?>(null) }
    var active by remember { mutableStateOf(true) }
    var confirmErase by remember { mutableStateOf(false) }

    // No screenshots and a blank card in recents while the vault is on screen; locked again on the way out.
    DisposableEffect(Unit) {
        val window = activity?.window
        val already = window != null && (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (!already) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        VaultSession.watchApp()
        onDispose {
            active = false
            prompt?.cancelAuthentication()
            if (!already) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            VaultSession.lock()
        }
    }

    val announce: (String) -> Unit = { text ->
        if (snackbar != null) scope.launch { snackbar.showSnackbar(text) } else Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        Unit
    }

    val startUnlock: () -> Unit = {
        failed = false
        pinMode = if (configured) PinMode.Enter else PinMode.Create
    }
    LaunchedEffect(Unit) { if (!configured) startUnlock() }
    // Locking (leaving the app) closes whatever was playing.
    LaunchedEffect(unlocked) {
        if (!unlocked) {
            playing = null
            if (pinMode == PinMode.Change) pinMode = null
        }
    }

    BackHandler(onBack = onBack)
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.vault_back), tint = palette.primary)
                }
                Text(
                    stringResource(R.string.vault_title),
                    color = palette.primary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (unlocked) {
                    TextButton(onClick = { pinMode = PinMode.Change }) {
                        Text(stringResource(R.string.vault_password_change))
                    }
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = palette.accent, trackColor = palette.tile)
            if (!unlocked) {
                LockedPane(
                    failed = failed,
                    onUnlock = startUnlock,
                    onErase = if (configured) ({ confirmErase = true }) else null,
                    onBiometric = if (biometric && activity != null && VaultAuth.available(context)) ({
                        if (prompt == null) {
                            failed = false
                            prompt = runCatching {
                                VaultAuth.prompt(
                                    activity,
                                    context.getString(R.string.vault_unlock_title),
                                    context.getString(R.string.vault_biometric),
                                    context.getString(R.string.vault_cancel),
                                ) { ok ->
                                    prompt = null
                                    if (active && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                                        if (ok) VaultSession.unlock() else failed = true
                                    }
                                }
                            }.onFailure { failed = true }.getOrNull()
                        }
                    }) else null,
                )
            } else {
                val changes by VideoVault.changes.collectAsStateWithLifecycle()
                val videos by produceState<List<VaultVideo>?>(null, changes) {
                    value = runCatching { VideoVault.videos(context) }.getOrDefault(emptyList())
                }
                val list = videos
                when {
                    list == null -> Unit
                    list.isEmpty() -> EmptyPane()
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(160.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = flowBottomContentPadding()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(list, key = { it.id }) { video ->
                            VaultCard(
                                video = video,
                                onPlay = { playing = video },
                                onTakeOut = {
                                    if (!busy) scope.launch {
                                        busy = true
                                        val ok = runCatching { exportFromVault(context, video) }.getOrDefault(false)
                                        busy = false
                                        announce(context.getString(if (ok) R.string.vault_taken_out else R.string.vault_take_out_failed))
                                    }
                                },
                                onDelete = { deleting = video },
                            )
                        }
                    }
                }
            }
        }
        if (unlocked) playing?.let { video ->
            VaultPlayer(
                video = video,
                onClose = { playing = null },
                onError = {
                    playing = null
                    announce(context.getString(R.string.vault_play_failed))
                },
            )
        }
    }

    deleting?.let { video ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.vault_delete_title)) },
            text = { Text(stringResource(R.string.vault_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    scope.launch {
                        runCatching { VideoVault.forget(context, video) }
                            .onSuccess { announce(context.getString(R.string.vault_deleted)) }
                    }
                }) { Text(stringResource(R.string.vault_delete)) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.vault_cancel)) } },
        )
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmErase = false },
            title = { Text(stringResource(R.string.vault_reset_title)) },
            text = { Text(stringResource(R.string.vault_reset_body)) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        val erased = runCatching { VideoVault.erase(context) }.getOrDefault(false)
                        busy = false
                        if (erased) {
                            VaultSession.lock()
                            configured = false
                            biometric = false
                            confirmErase = false
                            pinMode = PinMode.Create
                        } else announce(context.getString(R.string.vault_password_save_error))
                    }
                }) { Text(stringResource(R.string.vault_reset_title)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { confirmErase = false }) {
                    Text(stringResource(R.string.vault_cancel))
                }
            },
        )
    }

    pinMode?.let { mode ->
        PinDialog(
            mode = mode,
            initialBiometric = biometric,
            onDismiss = {
                pinMode = null
                failed = true
            },
            onDone = { useBiometric ->
                configured = true
                biometric = useBiometric
                pinMode = null
                failed = false
                if (active && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) VaultSession.unlock()
            },
        )
    }
}

@Composable
private fun LockedPane(
    failed: Boolean,
    onUnlock: () -> Unit,
    onErase: (() -> Unit)?,
    onBiometric: (() -> Unit)?,
) {
    val palette = LocalAppPalette.current
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Lock, null, tint = palette.faint, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(if (failed) R.string.vault_unlock_failed else R.string.vault_password_locked),
            color = palette.secondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onUnlock) { Text(stringResource(R.string.vault_password_button), color = palette.accent) }
        if (onBiometric != null) {
            TextButton(onClick = onBiometric) { Text(stringResource(R.string.vault_biometric), color = palette.accent) }
        }
        if (onErase != null) {
            TextButton(onClick = onErase) { Text(stringResource(R.string.vault_password_forgot), color = palette.accent) }
        }
    }
}

@Composable
private fun EmptyPane() {
    val palette = LocalAppPalette.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.Lock, null, tint = palette.faint, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.vault_empty_title),
            color = palette.primary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.vault_empty_body), color = palette.secondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.vault_data_warning), color = palette.faint, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun VaultCard(video: VaultVideo, onPlay: () -> Unit, onTakeOut: () -> Unit, onDelete: () -> Unit) {
    val palette = LocalAppPalette.current
    // decoded from the encrypted index and kept in memory only
    val thumbnail = remember(video.id) {
        video.thumbnail?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
    }
    var menu by remember { mutableStateOf(false) }
    Column {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
                .background(palette.tile).clickable(onClick = onPlay),
        ) {
            if (thumbnail != null) {
                androidx.compose.foundation.Image(
                    bitmap = thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Filled.Lock, null, tint = palette.faint, modifier = Modifier.align(Alignment.Center))
            }
            if (video.duration > 0) {
                Text(
                    formatDurationMillis(video.duration),
                    color = palette.primary,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(6.dp))
                        .background(palette.card).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                video.title,
                color = palette.primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(top = 6.dp),
            )
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null, tint = palette.secondary) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.vault_play)) }, onClick = { menu = false; onPlay() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.vault_take_out)) }, onClick = { menu = false; onTakeOut() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.vault_delete)) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

/** Plays a vault video: the player reads through [VaultDataSource], so nothing decrypted touches the disk. */
@OptIn(UnstableApi::class)
@Composable
private fun VaultPlayer(video: VaultVideo, onClose: () -> Unit, onError: () -> Unit) {
    val context = LocalContext.current
    val player = remember(video.id) {
        val factory = DataSource.Factory { VaultDataSource(context, video) { VaultSession.isUnlocked() } }
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(ProgressiveMediaSource.Factory(factory))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri("vault://${video.id}"))
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) = onError()
                })
                prepare()
                playWhenReady = true
            }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx -> PlayerView(ctx).apply { useController = true } },
            update = { it.player = player },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(4.dp)) {
            Icon(Icons.Filled.Close, stringResource(R.string.vault_back), tint = Color.White)
        }
    }
}

@Composable
private fun PinDialog(mode: PinMode, initialBiometric: Boolean, onDismiss: () -> Unit, onDone: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var password by remember(mode) { mutableStateOf("") }
    var current by remember(mode) { mutableStateOf("") }
    var again by remember(mode) { mutableStateOf("") }
    var biometric by remember(mode) { mutableStateOf(initialBiometric) }
    var working by remember(mode) { mutableStateOf(false) }
    var error by remember(mode) { mutableStateOf<Int?>(null) }
    val changesPassword = mode != PinMode.Enter

    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = {
            Text(stringResource(when (mode) {
                PinMode.Create -> R.string.vault_password_create
                PinMode.Enter -> R.string.vault_password_button
                PinMode.Change -> R.string.vault_password_change
            }))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == PinMode.Create) Text(stringResource(R.string.vault_password_help))
                if (mode == PinMode.Change) {
                    VaultPasswordField(current, { current = it }, R.string.vault_password_current)
                }
                VaultPasswordField(password, { password = it }, R.string.vault_password_label)
                if (changesPassword) {
                    VaultPasswordField(again, { again = it }, R.string.vault_password_repeat)
                    if (VaultAuth.available(context)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = biometric, onCheckedChange = { biometric = it })
                            Text(stringResource(R.string.vault_biometric_enable))
                        }
                    }
                }
                error?.let { Text(stringResource(it), color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !working && password.isNotEmpty(), onClick = {
                if (changesPassword && (!VaultPin.isValid(password) || again != password)) {
                    error = R.string.vault_password_invalid
                    return@TextButton
                }
                val submitted = password
                val old = current
                val useBiometric = biometric
                working = true
                scope.launch {
                    error = withContext(Dispatchers.IO) {
                        runCatching {
                            when {
                                mode == PinMode.Enter && !VaultPin.check(context, submitted) -> R.string.vault_password_wrong
                                mode == PinMode.Change && !VaultPin.check(context, old) -> R.string.vault_password_wrong
                                changesPassword && !VaultPin.set(context, submitted, useBiometric) -> R.string.vault_password_save_error
                                else -> null
                            }
                        }.getOrElse { R.string.vault_password_save_error }
                    }
                    working = false
                    if (error == null) onDone(VaultPin.biometricsEnabled(context))
                }
            }) { Text(stringResource(R.string.vault_ok)) }
        },
        dismissButton = {
            TextButton(enabled = !working, onClick = onDismiss) { Text(stringResource(R.string.vault_cancel)) }
        },
    )
}

@Composable
private fun VaultPasswordField(value: String, onChange: (String) -> Unit, label: Int) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(128)) },
        singleLine = true,
        label = { Text(stringResource(label)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

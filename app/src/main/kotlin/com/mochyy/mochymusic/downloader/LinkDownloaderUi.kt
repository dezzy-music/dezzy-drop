package com.mochyy.mochymusic.downloader

import android.app.WallpaperManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.extensions.toMediaItem
import com.mochyy.mochymusic.playback.queues.ListQueue
import kotlinx.coroutines.flow.first
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.LocalBottomSheetPageState
import com.mochyy.mochymusic.ui.screens.Screens
import com.mochyy.mochymusic.ui.screens.video.VideoLaunchBridge
import com.mochyy.mochymusic.video.data.localmedia.LocalMediaItem
import com.mochyy.mochymusic.video.data.localmedia.toVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val LinkDownloadsRoute = "library/link_downloads"

internal object LinkDownloadOpener {
    data class Open(val url: String, val fromClipboard: Boolean)
    val pending = MutableStateFlow<Open?>(null)

    fun share(text: String): Boolean {
        val url = DownloadLinks.fromText(text) ?: return false
        pending.value = Open(url, false)
        return true
    }

    fun clipboard(context: Context) {
        val prefs = linkDownloadPrefs(context)
        if (!prefs.getBoolean("clipboard", true) || pending.value != null) return
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val text = clipboard.primaryClip?.run { if (itemCount > 0) getItemAt(0).text else null } ?: return
        val url = DownloadLinks.fromText(text.toString()) ?: return
        if (!DownloadLinks.offerFromClipboard(url)) return
        val key = "offered:" + java.util.UUID.nameUUIDFromBytes(url.toByteArray())
        if (prefs.getBoolean(key, false)) return
        prefs.edit().putBoolean(key, true).apply()
        LinkExtractor.warmUp(context)
        pending.value = Open(url, true)
    }
}

@Composable
internal fun LinkDownloadHost(navController: NavController, enabled: Boolean, showProgress: Boolean) {
    val context = LocalContext.current
    val sheet = LocalBottomSheetPageState.current
    val pending by LinkDownloadOpener.pending.collectAsStateWithLifecycle()
    val work = remember(context) { WorkManager.getInstance(context).getWorkInfosByTagFlow(DownloadWorkTag) }
    val jobs by work.collectAsStateWithLifecycle(initialValue = emptyList())
    val active = jobs.filter { !it.state.isFinished }
    var sheetOpen by remember { mutableStateOf(false) }

    LaunchedEffect(pending, enabled, sheetOpen) {
        val request = pending ?: return@LaunchedEffect
        if (!enabled || sheetOpen) return@LaunchedEffect
        LinkDownloadOpener.pending.value = null
        sheetOpen = true
        sheet.show(onClosed = { sheetOpen = false }) {
            LinkDownloadSheet(request, onDismiss = { sheet.dismiss() })
        }
    }
    if (enabled && showProgress && active.isNotEmpty()) {
        val percent = active.map { it.progress.getInt("progress", 0) }.average().toInt()
        val detail = active.singleOrNull()?.progress?.getString("detail").orEmpty()
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                onClick = { navController.navigate(LinkDownloadsRoute) { launchSingleTop = true } },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(progress = { percent / 100f }, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(if (active.size == 1 && detail.isNotBlank()) detail else
                        stringResource(R.string.link_download_progress, active.size, percent))
                }
            }
        }
    }
}

@Composable
internal fun ClipboardDownloadToggle() {
    val context = LocalContext.current
    val prefs = remember(context) { linkDownloadPrefs(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("clipboard", true)) }
    ListItem(
        headlineContent = { Text(stringResource(R.string.link_download_detect)) },
        trailingContent = {
            Switch(checked = enabled, onCheckedChange = {
                enabled = it
                prefs.edit().putBoolean("clipboard", it).apply()
            })
        },
    )
}

@Composable
private fun LinkDownloadSheet(request: LinkDownloadOpener.Open, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { linkDownloadPrefs(context) }
    var input by remember { mutableStateOf(request.url) }
    var submitted by remember { mutableStateOf(if (request.fromClipboard) null else request.url.takeIf(String::isNotBlank)) }
    var results by remember { mutableStateOf<List<DownloadPost>>(emptyList()) }
    var selected by remember { mutableStateOf<List<Int>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    var mode by remember {
        mutableStateOf(prefs.getString("mode", null)?.let { runCatching { DownloadMode.valueOf(it) }.getOrNull() } ?: DownloadMode.VIDEO)
    }
    var rememberChoice by remember { mutableStateOf(prefs.contains("height")) }
    var height by remember {
        mutableIntStateOf(prefs.getInt("height", if (context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered) 720 else 0))
    }
    var saveSong by remember { mutableStateOf(true) }
    var awaitingStorage by remember { mutableStateOf<(() -> Unit)?>(null) }
    val storagePermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) awaitingStorage?.invoke()
        else error = R.string.link_download_storage
        awaitingStorage = null
    }

    LaunchedEffect(Unit) {
        LinkExtractor.warmUp(context)
        enqueueExtractorUpdate(context)
    }
    LaunchedEffect(submitted) {
        val url = submitted ?: return@LaunchedEffect
        loading = true
        error = 0
        results = emptyList()
        try {
            results = LinkExtractor.inspect(context, url)
            selected = if (results.size == 1) listOf(0) else emptyList()
            if (results.isEmpty()) error = R.string.link_download_unsupported
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: Exception) {
            val message = failure.message.orEmpty().lowercase()
            error = when {
                "private" in message || "login" in message || "sign in" in message -> R.string.link_download_private
                "network" in message || "timed out" in message -> R.string.link_download_network
                else -> R.string.link_download_unsupported
            }
        } finally {
            loading = false
        }
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.link_download_paste), style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(input, { input = it }, label = { Text(stringResource(R.string.link_download_link)) }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val url = DownloadLinks.fromText(input)
                if (url == null) error = R.string.link_download_unsupported else submitted = url
            }, enabled = input.isNotBlank() && !loading) { Text(stringResource(R.string.link_download_inspect)) }
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.link_download_later)) }
        }
        DownloadLinks.fromText(submitted ?: input)?.let {
            Text(DownloadLinks.siteName(it), style = MaterialTheme.typography.titleMedium)
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != 0) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
        if (results.size > 1) {
            TextButton(onClick = { selected = results.indices.toList() }) { Text(stringResource(R.string.link_download_all_posts)) }
        }
        results.forEachIndexed { index, post ->
            ListItem(
                headlineContent = { Text(post.title, maxLines = 2) },
                leadingContent = {
                    AsyncImage(post.thumbnail, null, Modifier.size(width = 84.dp, height = 52.dp), contentScale = ContentScale.Crop)
                },
                trailingContent = if (results.size > 1) {{
                    Checkbox(index in selected, {
                        selected = if (it) selected + index else selected - index
                    })
                }} else null,
            )
        }
        val chosenPosts = selected.map(results::get)
        val videos = chosenPosts.filter { it.imageUrl == null }
        val canAudio = videos.isNotEmpty() && videos.all { it.audioSelector != null || it.youtubeId != null }
        if (!canAudio && mode != DownloadMode.VIDEO) {
            SideEffect { mode = DownloadMode.VIDEO }
        }
        if (canAudio) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (choice in listOf(DownloadMode.VIDEO, DownloadMode.MP3, DownloadMode.M4A, DownloadMode.OPUS)) {
                    FilterChip(selected = choice == mode, onClick = { mode = choice }, label = { Text(stringResource(choice.label)) })
                }
            }
        }
        val formats = videos.firstOrNull()?.formats.orEmpty()
        if (mode == DownloadMode.VIDEO && formats.isNotEmpty()) {
            val displayHeight = if (height == 0) 0 else formats.firstOrNull { it.height <= height }?.height ?: 0
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(displayHeight == 0, { height = 0 }, {
                    val size = formats.first().bytes?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
                    Text(listOfNotNull(stringResource(R.string.link_download_best), size).joinToString(" · "))
                })
                formats.filter { it.height > 0 }.forEach { format ->
                    FilterChip(displayHeight == format.height, { height = format.height }, {
                        val size = format.bytes?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
                        Text(listOfNotNull("${format.height}p", size).joinToString(" · "))
                    })
                }
            }
        }
        if (videos.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rememberChoice, { rememberChoice = it })
                Text(stringResource(R.string.link_download_remember))
            }
        }
        if (mode != DownloadMode.VIDEO && canAudio) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(saveSong, { saveSong = it })
                Text(stringResource(R.string.link_download_save_song))
            }
        }
        if (chosenPosts.isNotEmpty()) {
            val possible = if (mode == DownloadMode.VIDEO) videos.all { it.formats.isNotEmpty() } else canAudio
            val beginDownload = {
                val options = chosenPosts.map { post ->
                    post to (post.formats.firstOrNull { height == 0 || it.height <= height } ?: post.formats.firstOrNull())
                }
                prefs.edit().apply {
                    if (rememberChoice) putInt("height", height).putString("mode", mode.name)
                    else remove("height").remove("mode")
                }.apply()
                enqueueLinkDownloads(context, options, mode, saveSong)
                onDismiss()
            }
            Button(enabled = possible, onClick = {
                if (android.os.Build.VERSION.SDK_INT < 29 && context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    awaitingStorage = beginDownload
                    storagePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else beginDownload()
            }) { Text(stringResource(R.string.link_download_start)) }
        }
    }
}

private val DownloadMode.label: Int get() = when (this) {
    DownloadMode.VIDEO -> R.string.link_download_video
    DownloadMode.MP3 -> R.string.link_download_mp3
    DownloadMode.M4A -> R.string.link_download_m4a
    DownloadMode.OPUS -> R.string.link_download_opus
    DownloadMode.IMAGE -> R.string.link_download_photos
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkDownloadsScreen(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val work = remember(context) { WorkManager.getInstance(context) }
    val jobs by remember(work) { work.getWorkInfosByTagFlow(DownloadWorkTag) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val records = remember(jobs) { linkDownloadRecords(context) }
    var filter by remember { mutableIntStateOf(0) }

    fun play(videoId: String) {
        VideoLaunchBridge.requestPlay(videoId)
        navController.navigate(Screens.Videos.route) { launchSingleTop = true }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(LocalPlayerAwareWindowInsets.current)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { navController.navigateUp() }) { Text(stringResource(R.string.link_download_back)) }
            Text(stringResource(R.string.link_downloads), style = MaterialTheme.typography.headlineSmall)
        }
        Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { LinkDownloadOpener.pending.value = LinkDownloadOpener.Open("", false) }) {
                Text(stringResource(R.string.link_download_paste))
            }
            TextButton(onClick = { navController.navigate("library/downloaded_videos") }) {
                Text(stringResource(R.string.link_download_flow))
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.link_download_all, R.string.link_download_video, R.string.link_download_audio, R.string.link_download_photos)
                .forEachIndexed { index, label ->
                    FilterChip(filter == index, { filter = index }, { Text(stringResource(label)) })
                }
        }
        LazyColumn {
            items(jobs.filter { !it.state.isFinished || it.state == WorkInfo.State.FAILED }, key = { it.id.toString() }) { job ->
                val error = job.outputData.getInt("error", 0)
                val progress = job.progress.getInt("progress", 0)
                val title = job.progress.getString("title") ?: job.outputData.getString("title")
                ListItem(
                    headlineContent = { Text(title ?: stringResource(R.string.link_downloads)) },
                    supportingContent = {
                        Text(when {
                            error != 0 -> stringResource(error)
                            job.state == WorkInfo.State.ENQUEUED -> stringResource(R.string.link_download_waiting)
                            else -> stringResource(R.string.link_download_progress, 1, progress)
                        })
                    },
                    trailingContent = if (job.state.isFinished) null else {{
                        TextButton(onClick = { work.cancelWorkById(job.id) }) { Text(stringResource(android.R.string.cancel)) }
                    }},
                )
            }
            items(records.filter {
                when (filter) {
                    1 -> it.kind == DownloadMode.VIDEO
                    2 -> it.kind in setOf(DownloadMode.MP3, DownloadMode.M4A, DownloadMode.OPUS)
                    3 -> it.kind == DownloadMode.IMAGE
                    else -> true
                }
            }) { record ->
                val uri = Uri.parse(record.target)
                ListItem(
                    headlineContent = { Text(record.title) },
                    supportingContent = { Text(stringResource(record.kind.label)) },
                    leadingContent = if (record.kind == DownloadMode.IMAGE || (record.kind == DownloadMode.VIDEO && uri.scheme == "content")) {{
                        AsyncImage(uri, null, Modifier.size(width = 66.dp, height = 46.dp), contentScale = ContentScale.Crop)
                    }} else null,
                    modifier = Modifier.clickable {
                        when (uri.scheme) {
                            "youtube" -> play(uri.schemeSpecificPart)
                            "song" -> scope.launch {
                                val song = database.song(uri.schemeSpecificPart).first()
                                if (song != null) player?.playQueue(ListQueue(title = record.title, items = listOf(song.toMediaItem())))
                            }
                            "content" -> if (record.kind == DownloadMode.VIDEO) {
                                val id = uri.lastPathSegment?.toLongOrNull() ?: return@clickable
                                VideoLaunchBridge.requestLocalVideo(
                                    LocalMediaItem(id, true, record.target, record.title, durationMs = 0, sizeBytes = 0, dateAddedMs = 0).toVideo(),
                                )
                                navController.navigate(Screens.Videos.route) { launchSingleTop = true }
                            } else {
                                val type = if (record.kind == DownloadMode.IMAGE) "image/*" else "audio/*"
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                }
                            }
                        }
                    },
                    trailingContent = if (record.kind == DownloadMode.IMAGE) {{
                        TextButton(onClick = {
                            scope.launch {
                                val success = withContext(Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.openInputStream(uri)?.use {
                                            WallpaperManager.getInstance(context).setStream(it)
                                        } != null
                                    }.getOrDefault(false)
                                }
                                Toast.makeText(context, if (success) R.string.link_download_wallpaper_ok else
                                    R.string.link_download_unsupported, Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(stringResource(R.string.link_download_wallpaper)) }
                    }} else null,
                )
            }
        }
    }
}

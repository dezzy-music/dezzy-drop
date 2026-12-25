package com.mochyy.mochymusic.podcast

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalPlayerConnection
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioIconButton
import com.mochyy.mochymusic.radio.radioOffline
import com.mochyy.mochymusic.ui.component.PagedCatalogController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class PodcastCatalogViewModel @Inject constructor() : ViewModel() {
    internal val chartCatalog = PagedCatalogController<PodcastResult, Int>(
        scope = viewModelScope,
        itemId = { it.feed },
    )
    internal val searchCatalog = PagedCatalogController<PodcastResult, PodcastSearchCursor>(
        scope = viewModelScope,
        itemId = { it.feed },
    )
    internal val cachedChartIds = mutableMapOf<Pair<String, Int?>, List<String>>()
}

internal val PodcastPink = Color(0xFFFF4F7B)
internal val PodcastSpeeds = listOf(0.75f, 1f, 1.2f, 1.5f, 1.75f, 2f, 2.5f, 3f)

internal fun NavController.openPodcast(feed: String) {
    navigate("podcasts/show/${Uri.encode(feed)}") { launchSingleTop = true }
}

@Composable
internal fun podcastRate(speed: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
    }
    return stringResource(R.string.podcast_rate, number.format(speed.toDouble()))
}

@Composable
internal fun podcastLength(ms: Long): String {
    val minutes = (ms / 60_000L).coerceAtLeast(0L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return if (minutes >= 60) stringResource(R.string.podcast_elapsed_hours, minutes / 60, minutes % 60)
    else stringResource(R.string.podcast_elapsed_minutes, minutes)
}

internal fun podcastClock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    else String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

@Composable
internal fun podcastDate(epoch: Long): String {
    if (epoch <= 0L) return ""
    val locale = LocalConfiguration.current.locales[0]
    val day = Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    return when (day) {
        today -> stringResource(R.string.podcast_today)
        today.minusDays(1) -> stringResource(R.string.podcast_yesterday)
        else -> day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "d MMM" else "d MMM yyyy", locale))
    }
}

@Composable
internal fun PodcastArtwork(url: String?, title: String, modifier: Modifier, radius: Dp = 14.dp) {
    val hue = remember(title) { Math.floorMod(title.hashCode(), 360).toFloat() }
    var ready by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(radius)).background(Brush.linearGradient(listOf(
        Color.hsl(hue, 0.58f, 0.46f), Color.hsl((hue + 40f) % 360f, 0.65f, 0.22f),
    ))), contentAlignment = Alignment.Center) {
        if (!ready) Text(title.trim().take(1).uppercase(), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (url != null) AsyncImage(
            model = url, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            onSuccess = { ready = true }, onError = { ready = false },
        )
    }
}

@Composable
internal fun PodcastHeader(title: String, back: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioIconButton(R.drawable.arrow_back_ios, R.string.podcast_back, onClick = back)
        Text(title, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

@Composable
internal fun PodcastBar(fraction: Float, modifier: Modifier = Modifier, thickness: Dp = 4.dp) {
    Box(modifier.height(thickness).clip(CircleShape).background(LocalRadioColors.current.pill)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(PodcastPink))
    }
}

@Composable
internal fun PodcastState(text: Int, onRetry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(text), color = LocalRadioColors.current.secondary, fontSize = 14.sp)
        if (onRetry != null) com.mochyy.mochymusic.radio.RadioPill(stringResource(R.string.podcast_retry), onClick = onRetry)
    }
}

internal fun Context.podcastToast(resource: Int) = Toast.makeText(this, resource, Toast.LENGTH_SHORT).show()

@Composable
internal fun rememberPodcastPlay(): (PodcastEpisode, Float?) -> Unit {
    val context = LocalContext.current
    val player = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    return { episode, speed ->
        scope.launch {
            val local = PodcastLibrary.library.value.downloads.containsKey(episode.id)
            if (!local && radioOffline(context)) {
                context.podcastToast(R.string.podcast_offline)
            } else {
                val played = PodcastDirectory.available { player?.playPodcast(episode.id, speed) == true }
                if (played.getOrDefault(false).not()) context.podcastToast(R.string.podcast_play_error)
            }
        }
    }
}

@Composable
internal fun rememberPodcastWork(): Map<String, WorkInfo.State> {
    val context = LocalContext.current
    val tasks by remember(context) {
        WorkManager.getInstance(context).getWorkInfosByTagFlow(PodcastWork.DownloadTag)
    }.collectAsState(initial = emptyList())
    return remember(tasks) {
        tasks.mapNotNull { work ->
            work.tags.firstOrNull { it.startsWith(PodcastWork.EpisodeTag) }
                ?.removePrefix(PodcastWork.EpisodeTag)?.let { it to work.state }
        }.groupBy({ it.first }, { it.second }).mapValues { (_, states) ->
            when {
                WorkInfo.State.RUNNING in states -> WorkInfo.State.RUNNING
                WorkInfo.State.ENQUEUED in states || WorkInfo.State.BLOCKED in states -> WorkInfo.State.ENQUEUED
                WorkInfo.State.SUCCEEDED in states -> WorkInfo.State.SUCCEEDED
                WorkInfo.State.FAILED in states -> WorkInfo.State.FAILED
                else -> WorkInfo.State.CANCELLED
            }
        }
    }
}

@Composable
internal fun PodcastEpisodeRow(
    episode: PodcastEpisode,
    library: PodcastLibraryState,
    task: WorkInfo.State?,
    play: () -> Unit,
    showName: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = LocalRadioColors.current
    val progress = library.index.progress[episode.id]
    val duration = progress?.durationMs?.takeIf { it > 0L } ?: episode.durationMs
    val queued = episode.id in library.index.queue
    val downloaded = episode.id in library.downloads
    val pending = task == WorkInfo.State.RUNNING || task == WorkInfo.State.ENQUEUED
    val meta = listOf(
        library.index.shows[episode.showId]?.title.orEmpty().takeIf { showName }.orEmpty(),
        podcastDate(episode.published),
        if (duration > 0L) podcastLength(duration) else "",
    ).filter(String::isNotBlank).joinToString(" · ")

    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PodcastArtwork(episode.image, episode.title, Modifier.size(56.dp), 12.dp)
        Column(Modifier.weight(1f)) {
            if (meta.isNotBlank()) Text(meta, color = colors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(episode.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 19.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val status = when {
                    task == WorkInfo.State.RUNNING && !downloaded -> R.string.podcast_download_running
                    pending && !downloaded -> R.string.podcast_download_wait
                    task == WorkInfo.State.FAILED && !downloaded -> R.string.podcast_download_failed
                    episode.id in library.index.inbox -> R.string.podcast_new
                    progress?.finished == true -> R.string.podcast_heard
                    else -> null
                }
                if (status != null) Text(stringResource(status), modifier = Modifier.weight(1f), fontSize = 12.sp,
                    color = if (status == R.string.podcast_new) PodcastPink else colors.secondary, fontWeight = FontWeight.Bold)
                else Spacer(Modifier.weight(1f))
                RadioIconButton(
                    when {
                        downloaded -> R.drawable.check
                        pending -> R.drawable.close
                        else -> R.drawable.download
                    },
                    when {
                        downloaded -> R.string.podcast_remove_download
                        pending -> R.string.podcast_cancel_download
                        else -> R.string.podcast_download
                    },
                    tint = colors.secondary,
                ) {
                    scope.launch {
                        if (downloaded || pending) PodcastWork.removeDownload(context, episode.id)
                        else PodcastWork.download(context, episode.id)
                    }
                }
                RadioIconButton(if (queued) R.drawable.check else R.drawable.playlist_add,
                    if (queued) R.string.podcast_queue_remove else R.string.podcast_queue_add, tint = colors.secondary) {
                    scope.launch { PodcastLibrary.toggleQueue(context, episode.id) }
                }
                PodcastPlayButton(false, play, 32.dp)
            }
            if (duration > 0L && progress != null && !progress.finished && progress.positionMs > 0L) {
                PodcastBar(progress.positionMs.toFloat() / duration, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun PodcastPlayButton(playing: Boolean, onClick: () -> Unit, size: Dp) {
    val colors = LocalRadioColors.current
    val opposite = if (colors.text == Color.White) Color.Black else Color.White
    androidx.compose.material3.IconButton(
        onClick = onClick, modifier = Modifier.size(size).clip(CircleShape).background(colors.text),
    ) {
        Icon(painterResource(if (playing) R.drawable.pause else R.drawable.play),
            stringResource(if (playing) R.string.podcast_pause else R.string.podcast_play),
            modifier = Modifier.size(if (size >= 60.dp) 30.dp else 19.dp), tint = opposite)
    }
}

@Composable
internal fun PodcastSpeedPicker(speed: Float, close: () -> Unit, pick: (Float) -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.podcast_speed)) },
        text = {
            Column {
                PodcastSpeeds.chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { value ->
                            androidx.compose.material3.FilterChip(
                                selected = value == speed, onClick = { pick(value); close() },
                                label = { Text(podcastRate(value)) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = close) { Text(stringResource(R.string.podcast_close)) } },
    )
}

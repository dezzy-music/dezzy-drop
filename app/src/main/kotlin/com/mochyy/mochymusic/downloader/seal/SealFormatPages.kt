// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal's FormatPage (suggested / audio only / video only / combined, clip range, split by chapter, rename)
// and PlaylistSelectionPage, redrawn with Dezzy's palette and components.
package com.mochyy.mochymusic.downloader.seal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape

private const val COLLAPSED_ITEMS = 6

@Composable
private fun SealPickRow(title: String, subtitle: String?, size: String?, selected: Boolean, onClick: () -> Unit) {
    val p = sealPalette
    SealCard(Modifier.padding(bottom = 6.dp), onClick, color = if (selected) p.rowSelected else p.card) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = p.primary, style = MaterialTheme.typography.titleMedium)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = p.secondary, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (size != null) Text(size, color = p.secondary, style = MaterialTheme.typography.bodyMedium)
            if (selected) {
                Icon(painterResource(R.drawable.check), null, tint = p.accent, modifier = Modifier.padding(start = 10.dp).size(20.dp))
            }
        }
    }
}

private fun Format.sizeOf(): Double? = fileSize ?: fileSizeApprox

private fun Format.videoTitle(): String {
    val label = height?.toInt()?.takeIf { it > 0 }?.let { "${it}p" } ?: formatNote ?: formatId.orEmpty()
    return if (fps != null && fps > 30) "$label${fps.toInt()}" else label
}

private fun Format.detail(): String = listOfNotNull(ext, vcodec?.takeIf { it != "none" }?.substringBefore('.'),
    acodec?.takeIf { it != "none" }?.substringBefore('.')).joinToString(" · ")

private fun Format.audioTitle(): String = abr?.takeIf { it > 0 }?.let { "${it.toInt()} kbps" } ?: formatNote ?: formatId.orEmpty()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SealFormatsPage(request: SealFormatsRequest, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val storageGate = rememberSealStorageGate()
    val info = request.info
    val prefs = request.preferences
    val audioMode = prefs.extractAudio
    val all = remember(info) { (info.formats ?: emptyList()).filter { it.formatId != null && !SealEngine.isMarked(it) } }
    val audioOnly = remember(all) { all.filter { it.isAudioOnly() && it.containsAudio() }.reversed() }
    val videoOnly = remember(all) { all.filter { it.containsVideo() && it.isVideoOnly() }.reversed() }
    val combined = remember(all) { all.filter { it.containsVideo() && it.containsAudio() }.reversed() }
    val suggested = info.requestedFormats ?: info.requestedDownloads?.map { it.toFormat() }.orEmpty()

    val pickedAudio = remember { mutableStateListOf<String>() }
    var pickedVideo by remember { mutableStateOf<String?>(null) }
    var pickedCombined by remember { mutableStateOf<String?>(null) }
    var showAllAudio by remember { mutableStateOf(false) }
    var showAllVideo by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var clipOpen by remember { mutableStateOf(false) }
    val duration = (info.duration ?: 0.0).toFloat()
    var range by remember { mutableStateOf(0f..duration) }
    val chapters = info.chapters.orEmpty()
    val pickedChapters = remember { mutableStateListOf<Int>() }
    var split by remember { mutableStateOf(prefs.splitByChapter) }

    fun formatId(): String {
        pickedCombined?.let { return it }
        return (listOfNotNull(pickedVideo) + pickedAudio).joinToString("+")
    }

    val manual = formatId().isNotEmpty()
    val selectedFormats = (listOfNotNull(pickedCombined, pickedVideo) + pickedAudio).mapNotNull { id -> all.firstOrNull { it.formatId == id } }
    val total = (if (manual) selectedFormats else suggested).sumOf { it.sizeOf() ?: 0.0 }

    fun clips(): List<VideoClip> = when {
        pickedChapters.isNotEmpty() -> pickedChapters.sorted().mapNotNull { index ->
            chapters.getOrNull(index)?.let { VideoClip((it.startTime ?: 0.0).toInt(), (it.endTime ?: duration.toDouble()).toInt()) }
        }
        clipOpen && duration > 0 && (range.start > 0.5f || range.endInclusive < duration - 0.5f) -> listOf(VideoClip(range))
        else -> emptyList()
    }

    SubSettingsScaffold(stringResource(R.string.seal_choose_format), onBack) {
        Text(info.title, color = sealPalette.primary, style = MaterialTheme.typography.titleMedium, maxLines = 2)
        Spacer(Modifier.height(8.dp))
        SealField(title, { title = it }, stringResource(R.string.seal_custom_title), Modifier.fillMaxWidth())

        SealSectionTitle(stringResource(R.string.seal_suggested))
        SealPickRow(
            suggested.joinToString(" + ") { if (it.containsVideo()) it.videoTitle() else it.audioTitle() }.ifBlank { info.title },
            suggested.joinToString(" · ") { it.detail() }, formatSealSize(suggested.sumOf { it.sizeOf() ?: 0.0 }),
            !manual, { pickedAudio.clear(); pickedVideo = null; pickedCombined = null },
        )

        if (audioOnly.isNotEmpty()) {
            SealSectionTitle(stringResource(R.string.seal_audio_only) + " · " + stringResource(R.string.seal_pick_one))
            Text(stringResource(R.string.seal_audio_hint), color = sealPalette.secondary,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
            (if (showAllAudio) audioOnly else audioOnly.take(COLLAPSED_ITEMS)).forEach { format ->
                val id = format.formatId!!
                SealPickRow(format.audioTitle(), format.detail(), formatSealSize(format.sizeOf()), id in pickedAudio, {
                    pickedCombined = null
                    if (id in pickedAudio) pickedAudio.remove(id)
                    else {
                        if (!prefs.mergeAudioStream) pickedAudio.clear()
                        pickedAudio.add(id)
                    }
                })
            }
            if (!showAllAudio && audioOnly.size > COLLAPSED_ITEMS) {
                SealButton(stringResource(R.string.seal_show_all, audioOnly.size), { showAllAudio = true }, primary = false)
            }
        }

        if (!audioMode && videoOnly.isNotEmpty()) {
            SealSectionTitle(stringResource(R.string.seal_video_only) + " · " + stringResource(R.string.seal_merge_auto))
            (if (showAllVideo) videoOnly else videoOnly.take(COLLAPSED_ITEMS)).forEach { format ->
                SealPickRow(format.videoTitle(), format.detail(), formatSealSize(format.sizeOf()), pickedVideo == format.formatId, {
                    pickedCombined = null
                    pickedVideo = if (pickedVideo == format.formatId) null else format.formatId
                })
            }
            if (!showAllVideo && videoOnly.size > COLLAPSED_ITEMS) {
                SealButton(stringResource(R.string.seal_show_all, videoOnly.size), { showAllVideo = true }, primary = false)
            }
        }

        if (!audioMode && combined.isNotEmpty()) {
            SealSectionTitle(stringResource(R.string.seal_video_and_audio))
            combined.forEach { format ->
                SealPickRow(format.videoTitle(), format.detail(), formatSealSize(format.sizeOf()), pickedCombined == format.formatId, {
                    pickedVideo = null
                    pickedAudio.clear()
                    pickedCombined = if (pickedCombined == format.formatId) null else format.formatId
                })
            }
        }

        if (!audioMode && duration > 0f) {
            SealSectionTitle(stringResource(R.string.seal_clip_title))
            SealSwitchRow(stringResource(R.string.seal_clip_title), stringResource(R.string.seal_clip_hint), clipOpen, { clipOpen = it })
            if (clipOpen) {
                Spacer(Modifier.height(8.dp))
                SealCard {
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.seal_from), color = sealPalette.secondary, style = MaterialTheme.typography.labelMedium)
                            Text(formatSealDuration(range.start.toInt()), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.seal_to), color = sealPalette.secondary, style = MaterialTheme.typography.labelMedium)
                            Text(formatSealDuration(range.endInclusive.toInt()), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    RangeSlider(
                        value = range, onValueChange = { range = it }, valueRange = 0f..duration,
                        colors = SliderDefaults.colors(
                            thumbColor = sealPalette.accent, activeTrackColor = sealPalette.accent,
                            inactiveTrackColor = sealPalette.pillTrack,
                        ),
                    )
                }
            }
        }
        if (!audioMode && chapters.isNotEmpty()) {
            SealSectionTitle(stringResource(R.string.seal_chapters))
            SealSwitchRow(stringResource(R.string.seal_one_per_file), null, split, { split = it })
            Spacer(Modifier.height(6.dp))
            chapters.forEachIndexed { index, chapter ->
                SealPickRow(
                    chapter.title.orEmpty(), formatSealDuration((chapter.startTime ?: 0.0).toInt()), null, index in pickedChapters,
                    { if (index in pickedChapters) pickedChapters.remove(index) else pickedChapters.add(index) },
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        SealButton(
            if (total > 0) stringResource(R.string.seal_download_total, formatSealSize(total).orEmpty())
            else stringResource(R.string.seal_download),
            {
                val chosen = prefs.copy(
                    formatIdString = formatId(), videoClips = clips(), newTitle = title.trim(),
                    splitByChapter = split && chapters.isNotEmpty() && !audioMode,
                    downloadPlaylist = request.playlistIndex != null,
                )
                storageGate {
                    SealDownloader.init(context)
                    val type = request.playlistIndex?.let { SealTaskType.Playlist(it) } ?: SealTaskType.Url
                    SealDownloader.enqueue(SealTask(request.url, type, chosen, playlistUrl = request.playlistUrl), info)
                }
                SealRouter.reset()
                onBack()
            },
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
internal fun SealPlaylistPage(request: SealPlaylistRequest, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val storageGate = rememberSealStorageGate()
    val entries = request.result.entries.orEmpty()
    val picked = remember { mutableStateListOf<Int>() }
    val p = sealPalette
    SubSettingsScaffold(request.result.title ?: stringResource(R.string.seal_type_playlist), onBack) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.seal_selected_of, picked.size, entries.size), color = p.secondary,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            SealChip(stringResource(R.string.seal_select_all), picked.size == entries.size, {
                if (picked.size == entries.size) picked.clear() else { picked.clear(); picked.addAll(entries.indices.map { it + 1 }) }
            })
        }
        Spacer(Modifier.height(8.dp))
        entries.forEachIndexed { position, entry ->
            val index = position + 1
            val selected = index in picked
            SealCard(Modifier.padding(bottom = 6.dp), { if (selected) picked.remove(index) else picked.add(index) },
                color = if (selected) p.rowSelected else p.card) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        entry.thumbnails?.lastOrNull()?.url, null,
                        Modifier.width(84.dp).height(52.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(entry.title.orEmpty(), color = p.primary, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        entry.duration?.takeIf { it > 0 }?.let {
                            Text(formatSealDuration(it.toInt()), color = p.secondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (selected) Icon(painterResource(R.drawable.check), null, tint = p.accent, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        SealButton(
            stringResource(R.string.seal_download_count, picked.size),
            {
                storageGate {
                    SealDownloader.init(context)
                    val prefs = request.preferences.copy(downloadPlaylist = true)
                    picked.sorted().forEach { index ->
                        val entry = entries[index - 1]
                        SealDownloader.enqueue(
                            SealTask(request.url, SealTaskType.Playlist(index), prefs, title = entry.title.orEmpty(),
                                thumbnail = entry.thumbnails?.lastOrNull()?.url.orEmpty(), playlistUrl = request.url),
                        )
                    }
                }
                SealRouter.reset()
                onBack()
            },
            Modifier.fillMaxWidth(), enabled = picked.isNotEmpty(),
        )
        Spacer(Modifier.height(24.dp))
    }
}

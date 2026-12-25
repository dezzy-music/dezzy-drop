// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Improvements marked "Seal Plus" are adapted from Seal Plus (github.com/MaheshTechnicals/Sealplus), GPL-3.0.
// Seal's DownloadDialogV2 / DownloadDialogViewModel: the "before you download" sheet with the type
// (audio, video, playlist, command), a preset or an exact format, extra options, and the error state with
// retry and "copy report". It remembers the last choices, like Seal's presets.
package com.mochyy.mochymusic.downloader.seal

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import com.mochyy.mochymusic.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID

/** Runs [action] once the app may write files (only old Android versions need to ask). */
@Composable
internal fun rememberSealStorageGate(): ((() -> Unit) -> Unit) {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) waiting?.invoke()
        waiting = null
    }
    return { action ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            waiting = action
            launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else action()
    }
}

@Composable
internal fun sealErrorText(kind: SealErrorKind): String = stringResource(
    when (kind) {
        SealErrorKind.NoSpace -> R.string.seal_error_no_space
        SealErrorKind.Private -> R.string.seal_error_private
        SealErrorKind.Network -> R.string.seal_error_network
        SealErrorKind.Archive -> R.string.seal_error_archive
        SealErrorKind.Other -> R.string.seal_error_other
    },
)

internal fun copySealText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Dezzy", text))
}

private data class SheetError(val kind: SealErrorKind, val report: String)

@Composable
internal fun SealDownloadSheet(initialUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storageGate = rememberSealStorageGate()
    var url by remember { mutableStateOf(initialUrl) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<SheetError?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    val links = remember(url) { SealUrls.findAll(url).distinct() }
    val many = links.size > 1
    val audio = SealPrefs.getBoolean(SealKeys.EXTRACT_AUDIO)
    // Several links are downloaded one by one, so "full playlist" does not apply to them.
    val type = SealPrefs.getDownloadType().let {
        if (many && it == SealDownloadType.Playlist) (if (audio) SealDownloadType.Audio else SealDownloadType.Video) else it
    }
    val quality = SealPrefs.getInt(SealKeys.VIDEO_QUALITY)

    fun setType(value: SealDownloadType) {
        SealPrefs.putInt(SealKeys.DOWNLOAD_TYPE, value.ordinal)
        SealPrefs.putBoolean(SealKeys.PLAYLIST, value == SealDownloadType.Playlist)
        when (value) {
            SealDownloadType.Audio -> SealPrefs.putBoolean(SealKeys.EXTRACT_AUDIO, true)
            SealDownloadType.Video -> SealPrefs.putBoolean(SealKeys.EXTRACT_AUDIO, false)
            else -> {}
        }
    }

    fun fail(cause: Throwable) {
        if (cause is CancellationException) throw cause
        error = SheetError(SealEngine.classify(cause), cause.message.orEmpty().take(2000))
    }

    fun withLink(block: suspend (String) -> Unit) {
        val link = SealUrls.first(url)
        if (link == null) {
            error = SheetError(SealErrorKind.Other, "")
            return
        }
        error = null
        loading = true
        job = scope.launch {
            try {
                block(link)
            } catch (cause: Throwable) {
                fail(cause)
            } finally {
                loading = false
            }
        }
    }

    fun enqueueUrl(link: String, prefs: DownloadPreferences) {
        SealDownloader.init(context)
        SealDownloader.enqueue(SealTask(link, SealTaskType.Url, prefs))
    }

    fun exact() = withLink { link ->
        val prefs = SealEngine.preferences(context)
        val info = SealEngine.fetchVideo(context, link, null, prefs, UUID.randomUUID().toString())
        SealRouter.open(SealPage.Formats(SealFormatsRequest(link, info, prefs)))
        onDismiss()
    }

    fun download() = withLink { link ->
        val prefs = SealEngine.preferences(context)
        SealDownloader.init(context)
        when (type) {
            SealDownloadType.Command -> {
                val template = SealStore.selectedTemplate(context.getString(R.string.seal_template_sample))
                storageGate { SealDownloader.enqueue(SealTask(url, SealTaskType.Command(template), prefs)) }
                onDismiss()
            }
            SealDownloadType.Playlist -> {
                val info = SealEngine.fetchPlaylistOrVideo(context, link, prefs, UUID.randomUUID().toString())
                if (info is PlaylistResult && (info.entries?.size ?: 0) > 1) {
                    SealRouter.open(SealPage.Playlist(SealPlaylistRequest(link, info, prefs)))
                } else {
                    storageGate { enqueueUrl(link, prefs.copy(downloadPlaylist = false)) }
                }
                onDismiss()
            }
            SealDownloadType.Thumbnail -> {
                val tasks = links.ifEmpty { listOf(link) }.map { SealTask(it, SealTaskType.Thumbnail, prefs) }
                storageGate { SealDownloader.enqueueTasks(tasks) }
                onDismiss()
            }
            else -> {
                val chosen = prefs.copy(extractAudio = type == SealDownloadType.Audio, downloadPlaylist = false)
                val tasks = links.ifEmpty { listOf(link) }.map { each ->
                    val pin = if (SealPins.isPinterest(each)) SealPins.inspect(each) else null
                    if (pin != null) SealTask(each, SealTaskType.Image(pin.imageUrl), chosen, title = pin.title)
                    else SealTask(each, SealTaskType.Url, chosen)
                }
                storageGate { SealDownloader.enqueueTasks(tasks) }
                onDismiss()
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            stringResource(R.string.seal_before_download), color = sealPalette.primary,
            style = MaterialTheme.typography.headlineSmall,
        )
        SealField(
            url, { url = it; error = null }, stringResource(R.string.seal_paste_link), Modifier.fillMaxWidth().heightIn(max = 160.dp),
            singleLine = !many,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { }),
        )

        if (many) {
            Text(
                stringResource(R.string.seal_many_links, links.size), color = sealPalette.secondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        SealSectionTitle(stringResource(R.string.seal_what_to_download))
        SealChipRow {
            SealChip(stringResource(R.string.seal_type_audio), type == SealDownloadType.Audio, { setType(SealDownloadType.Audio) })
            SealChip(stringResource(R.string.seal_type_video), type == SealDownloadType.Video, { setType(SealDownloadType.Video) })
            SealChip(stringResource(R.string.seal_type_thumbnail), type == SealDownloadType.Thumbnail, { setType(SealDownloadType.Thumbnail) })
            if (!many) SealChip(stringResource(R.string.seal_type_playlist), type == SealDownloadType.Playlist, { setType(SealDownloadType.Playlist) })
            SealChip(stringResource(R.string.seal_type_command), type == SealDownloadType.Command, { setType(SealDownloadType.Command) })
        }

        if (type == SealDownloadType.Command) {
            val templates by SealStore.templates.collectAsState()
            SealSectionTitle(stringResource(R.string.seal_commands))
            if (templates.isEmpty()) SealStore.selectedTemplate(stringResource(R.string.seal_template_sample))
            SealChipRow {
                templates.forEach { template ->
                    SealChip(template.name, SealPrefs.getInt(SealKeys.TEMPLATE_ID) == template.id,
                        { SealPrefs.putInt(SealKeys.TEMPLATE_ID, template.id) })
                }
            }
        } else if (type == SealDownloadType.Thumbnail) {
            Text(
                stringResource(R.string.seal_thumbnail_hint), color = sealPalette.secondary,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            SealSectionTitle(stringResource(R.string.seal_format))
            SealChipRow {
                val audioMode = type == SealDownloadType.Audio
                if (audioMode) {
                    val convert = SealPrefs.getBoolean(SealKeys.AUDIO_CONVERT)
                    val preset = SealPrefs.getBoolean(SealKeys.USE_CUSTOM_AUDIO_PRESET)
                    val preferred = SealPrefs.getInt(SealKeys.AUDIO_FORMAT)
                    fun audioChoice(convertTo: Boolean, custom: Boolean, format: Int, mp3: Boolean = false) {
                        SealPrefs.putBoolean(SealKeys.AUDIO_CONVERT, convertTo)
                        SealPrefs.putBoolean(SealKeys.USE_CUSTOM_AUDIO_PRESET, custom)
                        SealPrefs.putInt(SealKeys.AUDIO_FORMAT, format)
                        if (convertTo) SealPrefs.putInt(SealKeys.AUDIO_CONVERSION_FORMAT, if (mp3) SEAL_CONVERT_MP3 else SEAL_CONVERT_M4A)
                    }
                    SealChip(stringResource(R.string.seal_best), !convert && !preset, { audioChoice(false, false, 0) })
                    SealChip(stringResource(R.string.seal_fmt_opus), !convert && preset && preferred == SEAL_OPUS, { audioChoice(false, true, SEAL_OPUS) })
                    SealChip(stringResource(R.string.seal_fmt_m4a), !convert && preset && preferred == SEAL_M4A, { audioChoice(false, true, SEAL_M4A) })
                    SealChip(stringResource(R.string.seal_fmt_mp3), convert, { audioChoice(true, false, 0, mp3 = true) })
                } else {
                    SealChip(stringResource(R.string.seal_best), !audio && quality == 0, { SealPrefs.putBoolean(SealKeys.EXTRACT_AUDIO, false); SealPrefs.putInt(SealKeys.VIDEO_QUALITY, 0) })
                    SealChip(stringResource(R.string.seal_res_1080), !audio && quality == 3, { SealPrefs.putBoolean(SealKeys.EXTRACT_AUDIO, false); SealPrefs.putInt(SealKeys.VIDEO_QUALITY, 3) })
                    SealChip(stringResource(R.string.seal_res_720), !audio && quality == 4, { SealPrefs.putBoolean(SealKeys.EXTRACT_AUDIO, false); SealPrefs.putInt(SealKeys.VIDEO_QUALITY, 4) })
                    if (type == SealDownloadType.Playlist) {
                        SealChip(stringResource(R.string.seal_type_audio), audio, { SealPrefs.putBoolean(SealKeys.EXTRACT_AUDIO, !audio) })
                    }
                }
                if (type != SealDownloadType.Playlist && !many) {
                    SealChip(stringResource(R.string.seal_exact), false, { exact() })
                }
            }

            SealSectionTitle(stringResource(R.string.seal_also))
            SealChipRow {
                SealPrefChip(SealKeys.SUBTITLE, R.string.seal_opt_subtitles)
                SealPrefChip(SealKeys.EMBED_THUMBNAIL, R.string.seal_opt_cover)
                SealPrefChip(SealKeys.EMBED_METADATA, R.string.seal_opt_metadata)
                SealPrefChip(SealKeys.SPONSORBLOCK, R.string.seal_opt_sponsor)
                SealPrefChip(SealKeys.SPLIT_CHAPTERS, R.string.seal_opt_chapters)
                SealChip(
                    stringResource(R.string.seal_opt_folder), SealPrefs.getBoolean(SealKeys.SUBDIRECTORY_EXTRACTOR),
                    {
                        val on = !SealPrefs.getBoolean(SealKeys.SUBDIRECTORY_EXTRACTOR)
                        SealPrefs.putBoolean(SealKeys.SUBDIRECTORY_EXTRACTOR, on)
                        SealPrefs.putBoolean(SealKeys.SUBDIRECTORY_PLAYLIST_TITLE, on)
                    },
                )
            }

            if (audio || type == SealDownloadType.Audio) {
                SealSwitchRow(
                    stringResource(R.string.seal_save_library), stringResource(R.string.seal_only_audio),
                    SealPrefs.getBoolean(SealKeys.SAVE_TO_LIBRARY), { SealPrefs.putBoolean(SealKeys.SAVE_TO_LIBRARY, it) },
                )
            }
        }

        error?.let { shown ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.seal_error_title), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
                Text(sealErrorText(shown.kind), color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium)
                if (shown.report.isNotBlank()) {
                    SealButton(stringResource(R.string.seal_copy_report), { copySealText(context, shown.report) }, primary = false)
                }
            }
        }
        if (loading) {
            Text(stringResource(R.string.seal_fetching), color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium)
            SealProgressBar(-1f)
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SealButton(stringResource(R.string.seal_cancel), { job?.cancel(); onDismiss() }, Modifier.weight(1f), primary = false)
            SealButton(
                if (error == null && many) stringResource(R.string.seal_download_count, links.size)
                else stringResource(if (error != null) R.string.seal_retry else R.string.seal_download), { download() },
                Modifier.weight(1f), enabled = !loading && url.isNotBlank(),
            )
        }
    }
}

@Composable
private fun SealPrefChip(key: String, label: Int) {
    SealChip(stringResource(label), SealPrefs.getBoolean(key), { SealPrefs.putBoolean(key, !SealPrefs.getBoolean(key)) })
}

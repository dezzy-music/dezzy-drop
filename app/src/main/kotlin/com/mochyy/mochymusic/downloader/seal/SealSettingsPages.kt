// Ported from Seal (github.com/JunkFood02/Seal), GPL-3.0, adapted for Dezzy.
// Seal's settings pages for downloads (general, folders, format, subtitles, network, cookies with WebView
// login profiles, SponsorBlock categories, command templates), redrawn with Dezzy's components.
// Left out on purpose: Seal's own updater, about, sponsor, language and appearance pages, and aria2c.
package com.mochyy.mochymusic.downloader.seal

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mochyy.mochymusic.LocalPlayerAwareWindowInsets
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.SubSettingsScaffold
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
private fun SealSettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    SubSettingsScaffold(title, onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SealChoiceRow(title: String, selected: Int, options: List<Pair<Int, String>>, onPick: (Int) -> Unit) {
    SealCard {
        Text(title, color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        SealChipRow { options.forEach { (value, label) -> SealChip(label, selected == value, { onPick(value) }) } }
    }
}

@Composable
internal fun SealSettingsHost(page: SealPage, onBack: () -> Unit) {
    when (page) {
        SealPage.Settings -> SealSettingsHome(onBack)
        SealPage.Folders -> SealFoldersPage(onBack)
        SealPage.FormatSettings -> SealFormatSettingsPage(onBack)
        SealPage.Subtitles -> SealSubtitlesPage(onBack)
        SealPage.Network -> SealNetworkPage(onBack)
        SealPage.Cookies -> SealCookiesPage(onBack)
        SealPage.Sponsor -> SealSponsorPage(onBack)
        SealPage.Templates -> SealTemplatesPage(onBack)
        is SealPage.TemplateEdit -> SealTemplateEditPage(page.id, onBack)
        is SealPage.CookieEdit -> SealCookieEditPage(page.id, onBack)
        is SealPage.WebLogin -> SealWebLoginPage(page.profile, onBack)
        else -> Unit
    }
}

// ---- settings home

@Composable
private fun SealSettingsHome(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val templates by SealStore.templates.collectAsState()
    var updating by remember { mutableStateOf(false) }
    val version = SealPrefs.getString(SealKeys.YT_DLP_VERSION, "").ifBlank { SealEngine.version(context) }
    val updatedText = stringResource(R.string.seal_updated)
    val failedText = stringResource(R.string.seal_update_failed)
    SealSettingsPage(stringResource(R.string.seal_download_settings), onBack) {
        SealCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.seal_update_engine), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (updating) R.string.seal_updating else R.string.seal_engine_version, version.ifBlank { "-" }),
                        color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium,
                    )
                }
                SealButton(stringResource(R.string.seal_check), {
                    if (!updating) {
                        updating = true
                        scope.launch {
                            try {
                                SealEngine.update(context)
                                Toast.makeText(context, updatedText, Toast.LENGTH_SHORT).show()
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                Toast.makeText(context, failedText, Toast.LENGTH_LONG).show()
                            } finally {
                                updating = false
                            }
                        }
                    }
                }, enabled = !updating)
            }
            Spacer(Modifier.height(10.dp))
            SealChipRow {
                val channel = SealPrefs.getInt(SealKeys.YT_DLP_UPDATE_CHANNEL)
                SealChip(stringResource(R.string.seal_channel_stable), channel == SEAL_YT_DLP_STABLE, { SealPrefs.putInt(SealKeys.YT_DLP_UPDATE_CHANNEL, SEAL_YT_DLP_STABLE) })
                SealChip(stringResource(R.string.seal_channel_nightly), channel == SEAL_YT_DLP_NIGHTLY, { SealPrefs.putInt(SealKeys.YT_DLP_UPDATE_CHANNEL, SEAL_YT_DLP_NIGHTLY) })
            }
        }
        SealPrefSwitch(SealKeys.YT_DLP_AUTO_UPDATE, stringResource(R.string.seal_auto_update), stringResource(R.string.seal_auto_update_hint))
        SealNavRow(stringResource(R.string.seal_folders), stringResource(R.string.seal_folders_hint), { SealRouter.push(SealPage.Folders) })
        SealNavRow(stringResource(R.string.seal_format), stringResource(R.string.seal_format_hint), { SealRouter.push(SealPage.FormatSettings) })
        SealNavRow(stringResource(R.string.seal_subtitles), null, { SealRouter.push(SealPage.Subtitles) })
        SealNavRow(
            stringResource(R.string.seal_network),
            stringResource(if (SealPrefs.getBoolean(SealKeys.CELLULAR_DOWNLOAD)) R.string.seal_network_any else R.string.seal_network_wifi_only) +
                " · " + stringResource(R.string.seal_parts_at_once, SealPrefs.getInt(SealKeys.CONCURRENT)),
            { SealRouter.push(SealPage.Network) },
        )
        SealNavRow(stringResource(R.string.seal_cookies), stringResource(R.string.seal_cookies_hint), { SealRouter.push(SealPage.Cookies) })
        SealPrefSwitch(SealKeys.SPONSORBLOCK, stringResource(R.string.seal_skip_sponsors), stringResource(R.string.seal_skip_sponsors_hint))
        SealNavRow(stringResource(R.string.seal_sponsor_categories), null, { SealRouter.push(SealPage.Sponsor) })
        SealNavRow(stringResource(R.string.seal_commands), stringResource(R.string.seal_templates_saved, templates.size), { SealRouter.push(SealPage.Templates) })
        SealPrefSwitch(SealKeys.SUGGEST_CLIPBOARD, stringResource(R.string.seal_suggest_links), stringResource(R.string.seal_suggest_links_hint))
    }
}

// ---- folders and files

private fun treeLabel(context: Context, uri: String, fallback: String): String =
    if (uri.isEmpty()) fallback else Uri.parse(uri).lastPathSegment?.substringAfter(':').orEmpty().ifBlank { fallback }

@Composable
private fun SealFoldersPage(onBack: () -> Unit) {
    val context = LocalContext.current
    var picking by remember { mutableStateOf(SealKeys.VIDEO_TREE_URI) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                SealPrefs.putString(picking, uri.toString())
            }
        }
    }
    var confirmArchive by remember { mutableStateOf(false) }
    SealSettingsPage(stringResource(R.string.seal_folders), onBack) {
        val video = SealPrefs.getString(SealKeys.VIDEO_TREE_URI, "")
        val audio = SealPrefs.getString(SealKeys.AUDIO_TREE_URI, "")
        SealNavRow(stringResource(R.string.seal_video_folder), treeLabel(context, video, "Movies/Dezzy"), { picking = SealKeys.VIDEO_TREE_URI; launcher.launch(null) })
        if (video.isNotEmpty()) SealButton(stringResource(R.string.seal_reset_folder), { SealPrefs.remove(SealKeys.VIDEO_TREE_URI) }, primary = false)
        SealNavRow(stringResource(R.string.seal_audio_folder), treeLabel(context, audio, "Music/Dezzy"), { picking = SealKeys.AUDIO_TREE_URI; launcher.launch(null) })
        if (audio.isNotEmpty()) SealButton(stringResource(R.string.seal_reset_folder), { SealPrefs.remove(SealKeys.AUDIO_TREE_URI) }, primary = false)
        SealPrefSwitch(SealKeys.SAVE_TO_LIBRARY, stringResource(R.string.seal_save_library), stringResource(R.string.seal_only_audio))
        SealPrefSwitch(SealKeys.SUBDIRECTORY_EXTRACTOR, stringResource(R.string.seal_opt_folder), stringResource(R.string.seal_subfolder_hint))
        SealPrefSwitch(SealKeys.SUBDIRECTORY_PLAYLIST_TITLE, stringResource(R.string.seal_playlist_folder), null)
        SealPrefSwitch(SealKeys.PRIVATE_DIRECTORY, stringResource(R.string.seal_private_directory), stringResource(R.string.seal_private_directory_hint))
        SealPrefSwitch(SealKeys.PRIVATE_MODE, stringResource(R.string.seal_private_mode), stringResource(R.string.seal_private_mode_hint))
        SealPrefSwitch(SealKeys.RESTRICT_FILENAMES, stringResource(R.string.seal_restrict_filenames), stringResource(R.string.seal_restrict_filenames_hint))
        SealPrefSwitch(SealKeys.DOWNLOAD_ARCHIVE, stringResource(R.string.seal_download_archive), stringResource(R.string.seal_download_archive_hint))
        if (SealPrefs.getBoolean(SealKeys.DOWNLOAD_ARCHIVE)) {
            SealButton(stringResource(R.string.seal_clear_archive), { confirmArchive = true }, primary = false)
        }
        SealCard {
            Text(stringResource(R.string.seal_output_template), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            SealField(
                SealPrefs.getString(SealKeys.OUTPUT_TEMPLATE), { SealPrefs.putString(SealKeys.OUTPUT_TEMPLATE, it) },
                SealOutput.OUTPUT_TEMPLATE_DEFAULT, Modifier.fillMaxWidth(), mono = true,
            )
            Spacer(Modifier.height(8.dp))
            SealChipRow {
                SealChip(stringResource(R.string.seal_template_title), SealPrefs.getString(SealKeys.OUTPUT_TEMPLATE) == SealOutput.OUTPUT_TEMPLATE_DEFAULT,
                    { SealPrefs.putString(SealKeys.OUTPUT_TEMPLATE, SealOutput.OUTPUT_TEMPLATE_DEFAULT) })
                SealChip(stringResource(R.string.seal_template_title_id), SealPrefs.getString(SealKeys.OUTPUT_TEMPLATE) == SealOutput.OUTPUT_TEMPLATE_ID,
                    { SealPrefs.putString(SealKeys.OUTPUT_TEMPLATE, SealOutput.OUTPUT_TEMPLATE_ID) })
            }
        }
    }
    if (confirmArchive) {
        AlertDialog(
            onDismissRequest = { confirmArchive = false }, containerColor = sealPalette.card,
            title = { Text(stringResource(R.string.seal_clear_archive), color = sealPalette.primary) },
            text = { Text(stringResource(R.string.seal_clear_archive_msg), color = sealPalette.secondary) },
            confirmButton = { SealButton(stringResource(R.string.seal_confirm), { SealEngine.env(context).archivePath.let { java.io.File(it).delete() }; confirmArchive = false }) },
            dismissButton = { SealButton(stringResource(R.string.seal_cancel), { confirmArchive = false }, primary = false) },
        )
    }
}

@Composable
private fun SealFormatSettingsPage(onBack: () -> Unit) {
    SealSettingsPage(stringResource(R.string.seal_format), onBack) {
        SealChoiceRow(
            stringResource(R.string.seal_video_format_pref), SealPrefs.getInt(SealKeys.VIDEO_FORMAT),
            listOf(SEAL_FORMAT_QUALITY to stringResource(R.string.seal_prefer_quality), SEAL_FORMAT_COMPATIBILITY to stringResource(R.string.seal_prefer_compat)),
        ) { SealPrefs.putInt(SealKeys.VIDEO_FORMAT, it) }
        SealChoiceRow(
            stringResource(R.string.seal_video_quality), SealPrefs.getInt(SealKeys.VIDEO_QUALITY),
            listOf(
                0 to stringResource(R.string.seal_best), 1 to stringResource(R.string.seal_res_2160), 2 to stringResource(R.string.seal_res_1440),
                3 to stringResource(R.string.seal_res_1080), 4 to stringResource(R.string.seal_res_720), 5 to stringResource(R.string.seal_res_480),
                6 to stringResource(R.string.seal_res_360), 7 to stringResource(R.string.seal_lowest),
            ),
        ) { SealPrefs.putInt(SealKeys.VIDEO_QUALITY, it) }
        SealPrefSwitch(SealKeys.MERGE_OUTPUT_MKV, stringResource(R.string.seal_merge_mkv), null)
        SealPrefSwitch(SealKeys.MERGE_MULTI_AUDIO_STREAM, stringResource(R.string.seal_merge_audio), stringResource(R.string.seal_merge_audio_hint))
        SealPrefSwitch(SealKeys.USE_CUSTOM_AUDIO_PRESET, stringResource(R.string.seal_audio_preset), null)
        if (SealPrefs.getBoolean(SealKeys.USE_CUSTOM_AUDIO_PRESET)) {
            SealChoiceRow(
                stringResource(R.string.seal_audio_format_pref), SealPrefs.getInt(SealKeys.AUDIO_FORMAT),
                listOf(0 to stringResource(R.string.seal_best), SEAL_OPUS to stringResource(R.string.seal_fmt_opus), SEAL_M4A to stringResource(R.string.seal_fmt_m4a)),
            ) { SealPrefs.putInt(SealKeys.AUDIO_FORMAT, it) }
            SealChoiceRow(
                stringResource(R.string.seal_audio_quality), SealPrefs.getInt(SealKeys.AUDIO_QUALITY),
                listOf(
                    0 to stringResource(R.string.seal_best), SEAL_HIGH to stringResource(R.string.seal_quality_high),
                    SEAL_MEDIUM to stringResource(R.string.seal_quality_medium), SEAL_LOW to stringResource(R.string.seal_quality_low),
                    SEAL_ULTRA_LOW to stringResource(R.string.seal_lowest),
                ),
            ) { SealPrefs.putInt(SealKeys.AUDIO_QUALITY, it) }
        }
        SealPrefSwitch(SealKeys.AUDIO_CONVERT, stringResource(R.string.seal_convert_audio), stringResource(R.string.seal_convert_audio_hint))
        if (SealPrefs.getBoolean(SealKeys.AUDIO_CONVERT)) {
            SealChoiceRow(
                stringResource(R.string.seal_convert_audio), SealPrefs.getInt(SealKeys.AUDIO_CONVERSION_FORMAT),
                listOf(SEAL_CONVERT_MP3 to stringResource(R.string.seal_fmt_mp3), SEAL_CONVERT_M4A to stringResource(R.string.seal_fmt_m4a)),
            ) { SealPrefs.putInt(SealKeys.AUDIO_CONVERSION_FORMAT, it) }
        }
        SealPrefSwitch(SealKeys.FORMAT_SORTING, stringResource(R.string.seal_format_sorting), stringResource(R.string.seal_format_sorting_hint))
        if (SealPrefs.getBoolean(SealKeys.FORMAT_SORTING)) {
            SealField(SealPrefs.getString(SealKeys.SORTING_FIELDS), { SealPrefs.putString(SealKeys.SORTING_FIELDS, it) }, "res:1080,ext", Modifier.fillMaxWidth(), mono = true)
        }
        SealPrefSwitch(SealKeys.EMBED_METADATA, stringResource(R.string.seal_opt_metadata), stringResource(R.string.seal_embed_metadata_hint))
        SealPrefSwitch(SealKeys.EMBED_THUMBNAIL, stringResource(R.string.seal_opt_cover), null)
        SealPrefSwitch(SealKeys.CROP_ARTWORK, stringResource(R.string.seal_crop_artwork), stringResource(R.string.seal_crop_artwork_hint))
        SealPrefSwitch(SealKeys.THUMBNAIL, stringResource(R.string.seal_save_thumbnail), null)
    }
}

@Composable
private fun SealSubtitlesPage(onBack: () -> Unit) {
    SealSettingsPage(stringResource(R.string.seal_subtitles), onBack) {
        SealPrefSwitch(SealKeys.SUBTITLE, stringResource(R.string.seal_download_subtitles), null)
        SealCard {
            Text(stringResource(R.string.seal_subtitle_languages), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            SealField(SealPrefs.getString(SealKeys.SUBTITLE_LANGUAGE), { SealPrefs.putString(SealKeys.SUBTITLE_LANGUAGE, it) }, "en.*,.*-orig", Modifier.fillMaxWidth(), mono = true)
        }
        SealPrefSwitch(SealKeys.EMBED_SUBTITLE, stringResource(R.string.seal_embed_subtitles), stringResource(R.string.seal_embed_subtitles_hint))
        SealPrefSwitch(SealKeys.KEEP_SUBTITLE_FILES, stringResource(R.string.seal_keep_subtitles), null)
        SealPrefSwitch(SealKeys.AUTO_SUBTITLE, stringResource(R.string.seal_auto_subtitles), null)
        SealPrefSwitch(SealKeys.AUTO_TRANSLATED_SUBTITLES, stringResource(R.string.seal_translated_subtitles), null)
        SealChoiceRow(
            stringResource(R.string.seal_convert_subtitles), SealPrefs.getInt(SealKeys.CONVERT_SUBTITLE),
            listOf(0 to stringResource(R.string.seal_none), SEAL_CONVERT_SRT to "SRT", SEAL_CONVERT_VTT to "VTT", SEAL_CONVERT_ASS to "ASS", SEAL_CONVERT_LRC to "LRC"),
        ) { SealPrefs.putInt(SealKeys.CONVERT_SUBTITLE, it) }
    }
}

@Composable
private fun SealNetworkPage(onBack: () -> Unit) {
    SealSettingsPage(stringResource(R.string.seal_network), onBack) {
        SealPrefSwitch(SealKeys.CELLULAR_DOWNLOAD, stringResource(R.string.seal_use_cellular), stringResource(R.string.seal_use_cellular_hint))
        SealChoiceRow(
            stringResource(R.string.seal_concurrent), SealPrefs.getInt(SealKeys.CONCURRENT),
            listOf(1, 2, 4, 8, 16).map { it to it.toString() },
        ) { SealPrefs.putInt(SealKeys.CONCURRENT, it) }
        SealPrefSwitch(SealKeys.RATE_LIMIT, stringResource(R.string.seal_rate_limit), stringResource(R.string.seal_rate_limit_hint))
        if (SealPrefs.getBoolean(SealKeys.RATE_LIMIT)) {
            SealField(
                SealPrefs.getString(SealKeys.MAX_RATE), { if (it.all(Char::isDigit) && it.length <= 7) SealPrefs.putString(SealKeys.MAX_RATE, it) },
                stringResource(R.string.seal_max_rate), Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        SealPrefSwitch(SealKeys.PROXY, stringResource(R.string.seal_proxy), stringResource(R.string.seal_proxy_hint))
        if (SealPrefs.getBoolean(SealKeys.PROXY)) {
            SealField(SealPrefs.getString(SealKeys.PROXY_URL), { SealPrefs.putString(SealKeys.PROXY_URL, it.trim()) }, "https://host:port", Modifier.fillMaxWidth())
        }
        SealPrefSwitch(SealKeys.FORCE_IPV4, stringResource(R.string.seal_force_ipv4), stringResource(R.string.seal_force_ipv4_hint))
    }
}

// ---- sponsorblock

private val SponsorCategories = listOf("sponsor", "intro", "outro", "selfpromo", "preview", "filler", "interaction", "music_offtopic")

@Composable
private fun SealSponsorPage(onBack: () -> Unit) {
    val stored = SealPrefs.getString(SealKeys.SPONSORBLOCK_CATEGORIES)
    val selected = if (stored == "default" || stored.isBlank()) SponsorCategories else stored.split(',').filter { it in SponsorCategories }
    SealSettingsPage(stringResource(R.string.seal_sponsor_categories), onBack) {
        SealPrefSwitch(SealKeys.SPONSORBLOCK, stringResource(R.string.seal_skip_sponsors), stringResource(R.string.seal_skip_sponsors_hint))
        SponsorCategories.forEach { category ->
            val label = when (category) {
                "sponsor" -> R.string.seal_sb_sponsor
                "intro" -> R.string.seal_sb_intro
                "outro" -> R.string.seal_sb_outro
                "selfpromo" -> R.string.seal_sb_selfpromo
                "preview" -> R.string.seal_sb_preview
                "filler" -> R.string.seal_sb_filler
                "interaction" -> R.string.seal_sb_interaction
                else -> R.string.seal_sb_music
            }
            SealSwitchRow(stringResource(label), null, category in selected, { on ->
                val next = SponsorCategories.filter { if (it == category) on else it in selected }
                SealPrefs.putString(SealKeys.SPONSORBLOCK_CATEGORIES, if (next.isEmpty()) "default" else next.joinToString(","))
            })
        }
    }
}

// ---- cookies

@Composable
private fun SealCookiesPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val profiles by SealStore.cookieProfiles.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    SealSettingsPage(stringResource(R.string.seal_cookies), onBack) {
        Text(stringResource(R.string.seal_cookies_usage), color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium)
        SealPrefSwitch(SealKeys.COOKIES, stringResource(R.string.seal_use_cookies), null)
        SealPrefSwitch(SealKeys.USER_AGENT, stringResource(R.string.seal_user_agent), stringResource(R.string.seal_user_agent_hint))
        val active = SealPrefs.getInt(SealCookies.PROFILE_ID)
        profiles.forEach { profile ->
            SealCard(onClick = { SealRouter.push(SealPage.CookieEdit(profile.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(SealUrls.host(profile.url).ifBlank { profile.url }, color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(if (profile.id == active) R.string.seal_cookie_in_use else R.string.seal_cookie_saved),
                            color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }
        SealButton(stringResource(R.string.seal_add_profile), { SealRouter.push(SealPage.CookieEdit(0)) }, Modifier.fillMaxWidth())
        if (profiles.isNotEmpty() || SealEngine.hasCookies(context)) {
            SealButton(stringResource(R.string.seal_clear_cookies), { confirmClear = true }, Modifier.fillMaxWidth(), primary = false)
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false }, containerColor = sealPalette.card,
            title = { Text(stringResource(R.string.seal_clear_cookies), color = sealPalette.primary) },
            text = { Text(stringResource(R.string.seal_clear_cookies_msg), color = sealPalette.secondary) },
            confirmButton = {
                SealButton(stringResource(R.string.seal_confirm), {
                    profiles.forEach { SealStore.deleteProfile(it.id) }
                    SealCookies.clearAll(context)
                    confirmClear = false
                })
            },
            dismissButton = { SealButton(stringResource(R.string.seal_cancel), { confirmClear = false }, primary = false) },
        )
    }
}

@Composable
private fun SealCookieEditPage(id: Int, onBack: () -> Unit) {
    val context = LocalContext.current
    val existing = SealStore.cookieProfiles.value.firstOrNull { it.id == id }
    var url by remember { mutableStateOf(existing?.url ?: "https://") }
    val lines = existing?.content?.lines()?.count { it.isNotBlank() && !it.startsWith("#") } ?: 0
    SealSettingsPage(stringResource(R.string.seal_cookie_profile), onBack) {
        SealField(url, { url = it.trim() }, stringResource(R.string.seal_site_link), Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        // The cookies themselves are never shown, only how many there are.
        Text(stringResource(R.string.seal_cookies_count, lines), color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium)
        SealButton(stringResource(R.string.seal_sign_in), {
            if (SealUrls.isWebUrl(url)) {
                val saved = SealStore.upsertProfile((existing ?: CookieProfile(0, url, "")).copy(url = url))
                SealRouter.push(SealPage.WebLogin(saved))
            }
        }, Modifier.fillMaxWidth(), enabled = SealUrls.isWebUrl(url))
        if (existing != null) {
            SealButton(stringResource(R.string.seal_use_this_profile), {
                SealCookies.activate(context, existing)
                SealPrefs.putBoolean(SealKeys.COOKIES, true)
            }, Modifier.fillMaxWidth(), primary = false, enabled = existing.content.isNotBlank())
            SealButton(stringResource(R.string.seal_remove), { SealStore.deleteProfile(existing.id); onBack() }, Modifier.fillMaxWidth(), primary = false)
        }
    }
}

@Composable
private fun SealWebLoginPage(profile: CookieProfile, onBack: () -> Unit) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    val failed = stringResource(R.string.seal_cookies_failed)
    Column(
        Modifier.fillMaxSize().statusBarsPadding()
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom)),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            SealIconButton(R.drawable.arrow_back, stringResource(R.string.seal_back), onBack)
            Text(SealUrls.host(profile.url), color = sealPalette.primary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            SealButton(stringResource(R.string.seal_done), {
                SealCookies.readFromWebView(context).onSuccess { content ->
                    val saved = SealStore.upsertProfile(profile.copy(content = content))
                    SealCookies.activate(context, saved)
                    SealPrefs.putBoolean(SealKeys.COOKIES, true)
                    webView?.settings?.userAgentString?.let { SealPrefs.putString(SealKeys.USER_AGENT_STRING, it) }
                    onBack()
                }.onFailure { Toast.makeText(context, failed, Toast.LENGTH_LONG).show() }
            })
        }
        AndroidView(
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    CookieManager.getInstance().setAcceptCookie(true)
                    webViewClient = object : WebViewClient() {
                        // Only web pages: no intent:// or file:// jumps from a login page.
                        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean =
                            request.url.scheme !in setOf("http", "https")
                    }
                    if (SealUrls.isWebUrl(profile.url)) loadUrl(profile.url)
                    webView = this
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            onRelease = { it.destroy() },
        )
    }
}

// ---- command templates

@Composable
private fun SealTemplatesPage(onBack: () -> Unit) {
    val templates by SealStore.templates.collectAsState()
    val last by SealDownloader.lastRun.collectAsState()
    SealSettingsPage(stringResource(R.string.seal_commands), onBack) {
        Text(stringResource(R.string.seal_commands_usage), color = sealPalette.secondary, style = MaterialTheme.typography.bodyMedium)
        val selected = SealPrefs.getInt(SealKeys.TEMPLATE_ID)
        templates.forEach { template ->
            SealCard(onClick = { SealRouter.push(SealPage.TemplateEdit(template.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(template.name, color = sealPalette.primary, style = MaterialTheme.typography.titleMedium)
                        Text(template.template, color = sealPalette.secondary, style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace), maxLines = 2)
                    }
                    SealChip(stringResource(if (template.id == selected) R.string.seal_selected else R.string.seal_select), template.id == selected, { SealPrefs.putInt(SealKeys.TEMPLATE_ID, template.id) })
                }
            }
        }
        SealButton(stringResource(R.string.seal_new_template), { SealRouter.push(SealPage.TemplateEdit(0)) }, Modifier.fillMaxWidth())
        SealSectionTitle(stringResource(R.string.seal_last_run))
        last?.let {
            Text(stringResource(if (it.ok) R.string.seal_run_ok else R.string.seal_run_failed), color = sealPalette.primary, style = MaterialTheme.typography.titleSmall)
        }
        SealLogBox(last?.text.orEmpty())
        SealButton(stringResource(R.string.seal_show_log), { SealRouter.push(SealPage.Log(null)) }, Modifier.fillMaxWidth(), primary = false)
    }
}

@Composable
private fun SealTemplateEditPage(id: Int, onBack: () -> Unit) {
    val existing = SealStore.templates.value.firstOrNull { it.id == id }
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var text by remember { mutableStateOf(existing?.template ?: SEAL_TEMPLATE_EXAMPLE) }
    var confirm by remember { mutableStateOf(false) }
    SealSettingsPage(stringResource(if (existing == null) R.string.seal_new_template else R.string.seal_edit_template), onBack) {
        SealField(name, { name = it.take(60) }, stringResource(R.string.seal_template_name), Modifier.fillMaxWidth())
        SealField(text, { text = it }, SEAL_TEMPLATE_EXAMPLE, Modifier.fillMaxWidth(), singleLine = false, mono = true, minLines = 4)
        Text(stringResource(R.string.seal_template_hint), color = sealPalette.secondary, style = MaterialTheme.typography.bodySmall)
        SealButton(stringResource(R.string.seal_save), {
            SealStore.upsertTemplate(CommandTemplate(existing?.id ?: 0, name.trim(), text.trim()))
            onBack()
        }, Modifier.fillMaxWidth(), enabled = name.isNotBlank() && text.isNotBlank())
        if (existing != null) SealButton(stringResource(R.string.seal_remove), { confirm = true }, Modifier.fillMaxWidth(), primary = false)
    }
    if (confirm && existing != null) {
        AlertDialog(
            onDismissRequest = { confirm = false }, containerColor = sealPalette.card,
            title = { Text(stringResource(R.string.seal_remove), color = sealPalette.primary) },
            text = { Text(stringResource(R.string.seal_remove_template_msg, existing.name), color = sealPalette.secondary) },
            confirmButton = { SealButton(stringResource(R.string.seal_confirm), { SealStore.deleteTemplate(existing.id); confirm = false; onBack() }) },
            dismissButton = { SealButton(stringResource(R.string.seal_cancel), { confirm = false }, primary = false) },
        )
    }
}

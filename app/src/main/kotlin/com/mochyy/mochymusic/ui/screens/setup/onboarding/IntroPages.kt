// the first-run pages that come before the welcome: language, which face of the app, then background and colour

package com.mochyy.mochymusic.ui.screens.setup.onboarding

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppFace
import com.mochyy.mochymusic.constants.AppFaceKey
import com.mochyy.mochymusic.constants.DarkModeKey
import com.mochyy.mochymusic.constants.DynamicThemeKey
import com.mochyy.mochymusic.constants.FirmaDynamicThemeKey
import com.mochyy.mochymusic.constants.FirmaPaletteKey
import com.mochyy.mochymusic.constants.SelectedThemeColorKey
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.i18n.activityOrNull
import com.mochyy.mochymusic.i18n.resolveUiLocale
import com.mochyy.mochymusic.ui.screens.DarkMode
import com.mochyy.mochymusic.ui.screens.settings.appLanguageNativeName
import com.mochyy.mochymusic.ui.theme.CustomBackgroundStore
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import java.util.Locale

// ---- 1. language ----

private data class IntroLanguage(val tag: String, val native: String, val name: String)

/** every language of the app: English first, then the phone's, then the rest by their own name */
private fun introLanguages(context: Context, phone: String?): List<IntroLanguage> {
    val shownIn = context.resources.configuration.locales[0]
    return context.resources.getStringArray(R.array.app_language_tags).map { tag ->
        val locale = Locale.forLanguageTag(tag)
        IntroLanguage(
            tag,
            appLanguageNativeName(tag).replaceFirstChar { it.titlecase(locale) },
            locale.getDisplayName(shownIn).replaceFirstChar { it.titlecase(shownIn) },
        )
    }.sortedWith(compareBy({ it.tag != "en" }, { it.tag != phone }, { it.native.lowercase(Locale.ROOT) }))
}

/** the entry of the list for [locale]: the same language and country, or else the plain language */
private fun introTagFor(tags: List<String>, locale: Locale): String? {
    fun norm(tag: String) = Locale.forLanguageTag(tag)
    return tags.firstOrNull { norm(it).toLanguageTag() == locale.toLanguageTag() }
        ?: tags.firstOrNull { norm(it).language == locale.language && norm(it).country.isNotEmpty() && norm(it).country == locale.country }
        ?: tags.firstOrNull { norm(it).language == locale.language }
}

/** picking one switches the whole app at once; that recreates the activity, so the wizard comes back to this step through its saved stage */
@Composable
internal fun IntroLanguagePage(onContinue: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tags = remember { context.resources.getStringArray(R.array.app_language_tags).toList() }
    val system = remember { AppLanguage.systemLocale(context) }
    val phone = remember { introTagFor(tags, system) }
    val languages = remember { introLanguages(context, phone) }
    var picked by remember { mutableStateOf(introTagFor(tags, resolveUiLocale(AppLanguage.selection(context), system)) ?: "en") }
    // the app restarts its screen after a pick, so the list opens again where the chosen one is
    val list = rememberLazyListState(initialFirstVisibleItemIndex = languages.indexOfFirst { it.tag == picked }.let { if (it < 4) 0 else it - 1 })

    OnboardingPage(
        badge = { PageBadge(painterResource(R.drawable.language)) },
        title = stringResource(R.string.intro_lang_title),
        subtitle = stringResource(R.string.intro_lang_sub),
        scrollable = false,
        footer = {
            Text(stringResource(R.string.app_language_incomplete), color = Onb.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            OnbButton(stringResource(R.string.intro_continue), onClick = onContinue)
        },
    ) {
        LazyColumn(
            state = list,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(22.dp)),
        ) {
            items(languages, key = { it.tag }) { lang ->
                val on = picked == lang.tag
                OnbCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    onClick = {
                        if (picked != lang.tag) {
                            picked = lang.tag
                            context.activityOrNull()?.let { activity -> scope.launch { AppLanguage.select(activity, lang.tag) } }
                        }
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(66.dp).padding(horizontal = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(lang.native, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (lang.tag == phone) stringResource(R.string.intro_lang_phone) else lang.name,
                                color = Onb.Subtitle,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (on) CheckDot()
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckDot(size: Int = 26) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.check), contentDescription = null, tint = Color.Black, modifier = Modifier.size((size * 0.62f).dp))
    }
}

// ---- 2. which face ----

/** the two faces side by side; tapping one opens it full screen, where it can be kept. Both work with a picture background */
@Composable
internal fun IntroFacePage(onContinue: () -> Unit) {
    val (face, setFace) = rememberEnumPreference(AppFaceKey, defaultValue = AppFace.DEZZY)
    var fullPage by rememberSaveable { mutableIntStateOf(-1) }

    OnboardingPage(
        badge = { PageBadge(painterResource(R.drawable.palette)) },
        title = stringResource(R.string.intro_face_title),
        subtitle = stringResource(R.string.intro_face_sub),
        footer = {
            Text(stringResource(R.string.intro_face_full_hint), color = Onb.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            OnbButton(stringResource(R.string.intro_continue), onClick = onContinue)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(AppFace.DEZZY, AppFace.FIRMA).forEachIndexed { index, f ->
                val on = face == f
                OnbCard(modifier = Modifier.weight(1f), shape = RoundedCornerShape(28.dp), onClick = { fullPage = index }) {
                    Column(Modifier.padding(12.dp)) {
                        Box {
                            FacePreview(f, Modifier.fillMaxWidth().aspectRatio(0.62f).clip(RoundedCornerShape(18.dp)))
                            if (on) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp)) { CheckDot(28) }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(faceName(f), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(faceDesc(f), color = Onb.Subtitle, fontSize = 12.5.sp, lineHeight = 16.sp)
                    }
                }
            }
        }
    }

    if (fullPage >= 0) {
        FaceFullScreen(
            startPage = fullPage,
            onKeep = { f -> setFace(f); fullPage = -1 },
            onClose = { fullPage = -1 },
        )
    }
}

@Composable
private fun faceName(f: AppFace) = stringResource(if (f == AppFace.FIRMA) R.string.intro_face_dezzy else R.string.intro_face_mochy)

@Composable
private fun faceDesc(f: AppFace) = stringResource(if (f == AppFace.FIRMA) R.string.intro_face_dezzy_desc else R.string.intro_face_mochy_desc)

@Composable
private fun FaceFullScreen(startPage: Int, onKeep: (AppFace) -> Unit, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = startPage) { 2 }
    val current = if (pager.currentPage == 1) AppFace.FIRMA else AppFace.DEZZY
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                FacePreview(if (page == 1) AppFace.FIRMA else AppFace.DEZZY, Modifier.fillMaxSize())
            }
            Box(
                Modifier.align(Alignment.TopEnd).padding(16.dp).size(40.dp).clip(CircleShape)
                    .background(Color(0x99000000)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Text("✕", color = Color.White, fontSize = 16.sp) }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(14.dp).navigationBarsPadding()
                    .clip(RoundedCornerShape(32.dp)).background(Color(0xCC141416)).padding(18.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    repeat(2) { i ->
                        Box(
                            Modifier.padding(horizontal = 3.dp).size(width = if (i == pager.currentPage) 24.dp else 8.dp, height = 8.dp)
                                .clip(CircleShape).background(if (i == pager.currentPage) Color.White else Color(0x55FFFFFF)),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(faceName(current), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.intro_face_swipe), color = Color(0xFFD0D0D4), fontSize = 13.5.sp)
                Spacer(Modifier.height(14.dp))
                OnbButton(
                    stringResource(if (current == AppFace.FIRMA) R.string.intro_face_use_dezzy else R.string.intro_face_use_mochy),
                    onClick = { onKeep(current) },
                )
            }
        }
    }
}

private val TileColors = listOf(
    Color(0xFFB5523B) to Color(0xFF3A1A14), Color(0xFF3B6EA5) to Color(0xFF14233A), Color(0xFF8A5CB5) to Color(0xFF2A173A),
    Color(0xFF4F9A6A) to Color(0xFF123022), Color(0xFFC79A3B) to Color(0xFF3A2A10), Color(0xFFB53B6A) to Color(0xFF3A1424),
)

/**
 * a light copy of each face's home, drawn with simple shapes and sized from the width it gets so it fits a card or the whole screen.
 * Mochy's shows Speed dial. [light] and [image] only change the page behind, for the look step.
 */
@Composable
internal fun FacePreview(face: AppFace, modifier: Modifier = Modifier, light: Boolean = false, image: String? = null) {
    val mochy = face != AppFace.FIRMA
    BoxWithConstraints(modifier) {
        val u = maxWidth.value / 100f
        fun d(x: Float) = (x * u).dp
        fun s(x: Float) = (x * u).sp
        val ink = if (light) Color(0xFF17171A) else Color.White
        val soft = if (light) Color(0x2217171A) else Color(0x29FFFFFF)
        val page = when {
            mochy && light -> Brush.verticalGradient(listOf(Color(0xFFF4F1EE), Color(0xFFE7E3DF)))
            mochy -> Brush.verticalGradient(listOf(Color(0xFF1B1B1D), Color(0xFF0A0A0B)))
            light -> Brush.verticalGradient(listOf(Color(0xFFFFEFE6), Color(0xFFF2DCCF)))
            else -> Brush.verticalGradient(listOf(Color(0xFF4A2A1E), Color(0xFF1E120D)))
        }
        Box(Modifier.fillMaxSize().background(page))
        if (image != null) {
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x99000000)))
        }
        val tint = if (image != null) Color.White else ink
        Column(Modifier.fillMaxSize().padding(horizontal = d(7f)).padding(top = d(12f), bottom = d(20f))) {
            Text(stringResource(R.string.firma_theme_creator_greeting_sample), color = tint, fontSize = s(7.5f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(d(4f)))
            if (mochy) {
                Text(stringResource(R.string.firma_home_speed_dial), color = tint, fontSize = s(5.6f), fontWeight = FontWeight.SemiBold, maxLines = 1)
                Spacer(Modifier.height(d(3f)))
                repeat(2) { r ->
                    Row(Modifier.fillMaxWidth().padding(bottom = d(3f)), horizontalArrangement = Arrangement.spacedBy(d(3f))) {
                        repeat(3) { c ->
                            val (a, b) = TileColors[r * 3 + c]
                            Box(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(d(3.5f))).background(Brush.linearGradient(listOf(a, b))))
                        }
                    }
                }
                Spacer(Modifier.height(d(2f)))
                repeat(3) {
                    Box(Modifier.padding(bottom = d(3f)).fillMaxWidth(if (it == 2) 0.6f else 1f).height(d(5f)).clip(RoundedCornerShape(d(2.5f))).background(soft))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(d(2.5f))) {
                    Box(Modifier.size(width = d(14f), height = d(5f)).clip(CircleShape).background(tint))
                    Box(Modifier.size(width = d(12f), height = d(5f)).clip(CircleShape).background(soft))
                    Box(Modifier.size(width = d(12f), height = d(5f)).clip(CircleShape).background(soft))
                }
                Spacer(Modifier.height(d(4f)))
                repeat(3) { r ->
                    Row(Modifier.fillMaxWidth().padding(bottom = d(3f)), horizontalArrangement = Arrangement.spacedBy(d(3f))) {
                        repeat(2) { c ->
                            val (a, b) = TileColors[(r * 2 + c + 1) % TileColors.size]
                            Box(Modifier.weight(1f).height(d(13f)).clip(RoundedCornerShape(d(3f))).background(Brush.linearGradient(listOf(a, b))))
                        }
                    }
                }
            }
        }
        // the bar at the bottom: glass and floating on Mochy, a light pill on Dezzy
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = d(8f)).padding(bottom = d(6f)).height(d(9f))
                .clip(CircleShape).background(if (mochy) Color(0x40808080) else Color(0xFFF5F5F5)),
        )
    }
}

// ---- 3. background and colour ----

private data class IntroColor(val label: Int, val swatch: Color, val argb: Int, val palette: String)

private val IntroColors = listOf(
    IntroColor(R.string.intro_color_neutral, Color(0xFFBDBDBD), 0xFFBDBDBD.toInt(), "default"),
    IntroColor(R.string.intro_color_ocean, Color(0xFF9CCAFF), 0xFF9CCAFF.toInt(), "ocean_blue"),
    IntroColor(R.string.intro_color_forest, Color(0xFF7FD69A), 0xFF7FD69A.toInt(), "forest_green"),
    IntroColor(R.string.intro_color_sunset, Color(0xFFFFA05A), 0xFFFFA05A.toInt(), "sunset_orange"),
)

/** light, dark or a picture from the gallery, and an accent colour; each tap is saved with the app's real settings. All of it can be skipped */
@Composable
internal fun IntroLookPage(onContinue: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (face) = rememberEnumPreference(AppFaceKey, defaultValue = AppFace.DEZZY)
    val (darkMode, setDarkMode) = rememberEnumPreference(DarkModeKey, defaultValue = DarkMode.AUTO)
    val (dynamic, setDynamic) = rememberPreference(DynamicThemeKey, defaultValue = true)
    val (accent, setAccent) = rememberPreference(SelectedThemeColorKey, defaultValue = 0xFF8E8E8E.toInt())
    val (firmaDynamic, setFirmaDynamic) = rememberPreference(FirmaDynamicThemeKey, defaultValue = false)
    val (_, setPalette) = rememberPreference(FirmaPaletteKey, defaultValue = "default")
    val bg by CustomBackgroundStore.config.collectAsState()
    var failed by rememberSaveable { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()

    val imagePath = bg.localFilePath?.takeIf { it.isNotBlank() }
    val hasImage = bg.enabled && imagePath != null
    val isLight = !hasImage && (darkMode == DarkMode.OFF || (darkMode == DarkMode.AUTO && !systemDark))

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            failed = CustomBackgroundStore.importGalleryUri(context, uri).isFailure
        }
    }
    fun pickMode(mode: DarkMode) {
        setDarkMode(mode)
        if (bg.enabled) CustomBackgroundStore.update(context) { it.copy(enabled = false) }
    }

    val songOn = if (face == AppFace.FIRMA) firmaDynamic else dynamic

    OnboardingPage(
        badge = { PageBadge(painterResource(R.drawable.palette)) },
        title = stringResource(R.string.intro_look_title),
        subtitle = stringResource(R.string.intro_look_sub),
        footer = {
            OnbButton(stringResource(R.string.intro_continue), onClick = onContinue)
            OnbButton(stringResource(R.string.intro_skip), onClick = onContinue, style = OnbButtonStyle.Secondary)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth().height(250.dp).clip(RoundedCornerShape(28.dp)).background(Onb.Card), contentAlignment = Alignment.Center) {
                FacePreview(
                    face,
                    Modifier.fillMaxHeight().padding(top = 16.dp).aspectRatio(0.5f).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)),
                    light = isLight,
                    image = if (hasImage) imagePath else null,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeTile(stringResource(R.string.intro_look_light), Color(0xFFF4F1EE), Color(0xFF17171A), !hasImage && isLight, null, Modifier.weight(1f)) { pickMode(DarkMode.OFF) }
                ModeTile(stringResource(R.string.intro_look_dark), Color(0xFF0B0B0C), Color.White, !hasImage && !isLight, null, Modifier.weight(1f)) { pickMode(DarkMode.ON) }
                ModeTile(
                    stringResource(R.string.intro_look_image), Color(0xFF3A3A3E), Color.White, hasImage, imagePath, Modifier.weight(1f),
                ) {
                    failed = false
                    if (imagePath != null && !bg.enabled) CustomBackgroundStore.update(context) { it.copy(enabled = true) }
                    else picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            if (failed) Text(stringResource(R.string.intro_look_image_failed), color = OnbError, fontSize = 13.sp)
            Text(stringResource(R.string.intro_look_color), color = Onb.Subtitle, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                item {
                    Swatch(Brush.linearGradient(listOf(Color(0xFF5A2A1C), Color(0xFFFFB59C))), stringResource(R.string.intro_color_song), songOn) {
                        setDynamic(true); setFirmaDynamic(true)
                    }
                }
                items(IntroColors) { c ->
                    val on = !songOn && accent == c.argb
                    Swatch(Brush.linearGradient(listOf(c.swatch, c.swatch)), stringResource(c.label), on) {
                        setDynamic(false); setAccent(c.argb); setFirmaDynamic(false); setPalette(c.palette)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTile(label: String, fill: Color, ink: Color, selected: Boolean, image: String?, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(62.dp).clip(RoundedCornerShape(20.dp)).background(fill)
            .then(if (selected) Modifier.border(BorderStroke(3.dp, Color.White), RoundedCornerShape(20.dp)) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            AsyncImage(model = image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        }
        Text(label, color = ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp))
    }
}

@Composable
private fun Swatch(fill: Brush, label: String, selected: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(fill)
                .then(if (selected) Modifier.border(BorderStroke(3.dp, Color.White), CircleShape) else Modifier),
        )
        Spacer(Modifier.height(6.dp))
        Text(label, color = Onb.Subtitle, fontSize = 11.5.sp, maxLines = 1)
    }
}

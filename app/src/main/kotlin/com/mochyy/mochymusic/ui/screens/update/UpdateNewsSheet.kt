package com.mochyy.mochymusic.ui.screens.update

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.mochyy.mochymusic.BuildConfig
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.core.updater.AppUpdate
import com.mochyy.mochymusic.core.updater.GithubRelease
import com.mochyy.mochymusic.core.updater.NewsCard
import com.mochyy.mochymusic.core.updater.NewsKind
import com.mochyy.mochymusic.core.updater.ReleaseNews
import com.mochyy.mochymusic.core.updater.newsIconRes
import com.mochyy.mochymusic.core.updater.newsRoute
import com.mochyy.mochymusic.constants.UpdateWifiOnlyKey
import com.mochyy.mochymusic.i18n.AppLanguage
import com.mochyy.mochymusic.i18n.activityOrNull
import com.mochyy.mochymusic.ui.component.Bone
import com.mochyy.mochymusic.ui.component.BonesHost
import com.mochyy.mochymusic.ui.component.RemoteFocus
import com.mochyy.mochymusic.ui.component.rememberAppMarkPainter
import com.mochyy.mochymusic.ui.theme.AppThemeState
import com.mochyy.mochymusic.utils.rememberPreference
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/** What the update card was asked to show. */
sealed interface UpdateCardRequest {
    /** A newer version, with the buttons to update. */
    data class Offer(val release: GithubRelease) : UpdateCardRequest

    /** What this installed version brought, as a list, no buttons to update. */
    data object Installed : UpdateCardRequest

    /** What an earlier version brought. */
    data class Past(val release: GithubRelease) : UpdateCardRequest

    /** Shown once after updating: what is new and where to try it. */
    data object JustUpdated : UpdateCardRequest
}

private sealed interface NewsLoad {
    data object Loading : NewsLoad
    data class Done(val news: ReleaseNews?) : NewsLoad
}

/** "9.1.0" is called 9.1, "9.1.2" stays. */
internal fun marketingVersion(version: String): String = shortVersion(version).removeSuffix(".0")

internal fun sizeLabel(bytes: Long): String? = if (bytes > 0) "${(bytes / 1_000_000.0).roundToInt()} MB" else null

@Composable
internal fun Modifier.tap(onClick: () -> Unit, label: String? = null, role: Role = Role.Button): Modifier =
    clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = RemoteFocus,
        onClickLabel = label,
        role = role,
        onClick = onClick,
    )

/** The app's mark on its black tile, the one place a fixed white is allowed. */
@Composable
internal fun BrandTile(size: Dp, radius: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(radius)).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Icon(rememberAppMarkPainter(), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.52f))
    }
}

/** The pill button used across the update cards. */
@Composable
internal fun UpdateButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null, height: Dp = 52.dp) {
    val palette = AppThemeState.palette
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(palette.pillActiveBg)
            .tap(onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = palette.pillActiveText, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = palette.pillActiveText, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private val FooterRoom = 150.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateNewsSheet(
    request: UpdateCardRequest,
    onClose: (declined: Boolean) -> Unit,
    onOpenRoute: (String) -> Unit,
) {
    val palette = AppThemeState.palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val offer = request as? UpdateCardRequest.Offer
    val release = offer?.release ?: (request as? UpdateCardRequest.Past)?.release

    // the sheet opens at once, the previews arrive into it
    val load by produceState<NewsLoad>(NewsLoad.Loading, request) {
        value = NewsLoad.Done(
            when (request) {
                is UpdateCardRequest.Offer -> ReleaseNews.loadFor(context, request.release)
                is UpdateCardRequest.Past -> ReleaseNews.loadFor(context, request.release)
                else -> ReleaseNews.loadInstalled(context)
            },
        )
    }
    val news = (load as? NewsLoad.Done)?.news

    // follows the language picked in the app, even while this is open
    val languageTag by AppLanguage.current.collectAsState()
    val locale = remember(languageTag) { if (languageTag.isBlank()) Locale.getDefault() else Locale.forLanguageTag(languageTag) }
    val text: (Map<String, String>) -> String = { ReleaseNews.pickText(it, locale) }

    val canToggle = offer != null
    var expanded by rememberSaveable { mutableStateOf(!canToggle) }
    val scroll = rememberScrollState()
    LaunchedEffect(expanded) { scroll.scrollTo(0) }

    val close: (Boolean) -> Unit = { declined ->
        scope.launch { sheetState.hide() }.invokeOnCompletion { onClose(declined) }
    }

    val phase by AppUpdate.phase.collectAsState()
    val (wifiOnly) = rememberPreference(UpdateWifiOnlyKey, defaultValue = true)
    var askData by remember { mutableStateOf(false) }
    val sizeText = release?.apkSizeBytes?.let(::sizeLabel)

    val expandedNow by rememberUpdatedState(expanded)
    // dragging the card up grows it, dragging the list down at its top folds it back
    val toggleByDrag = remember(canToggle) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!canToggle || source != NestedScrollSource.UserInput) return Offset.Zero
                if (available.y < -2f && !expandedNow) {
                    expanded = true
                    return Offset(0f, available.y)
                }
                if (available.y > 2f && expandedNow && scroll.value == 0) {
                    expanded = false
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }
        }
    }

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val targetHeight = when {
        offer != null && !expanded -> minOf(560.dp, screenHeight * 0.85f)
        request is UpdateCardRequest.JustUpdated -> minOf(520.dp, screenHeight * 0.9f)
        else -> screenHeight * 0.9f
    }
    val height by animateDpAsState(targetHeight, tween(320), label = "updateSheetHeight")

    val expandLabel = stringResource(R.string.upc_expand)
    val collapseLabel = stringResource(R.string.upc_collapse)

    ModalBottomSheet(
        onDismissRequest = { onClose(true) },
        sheetState = sheetState,
        containerColor = palette.menuSurface,
        contentColor = palette.primary,
        dragHandle = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .then(if (canToggle) Modifier.tap({ expanded = !expanded }, label = if (expanded) collapseLabel else expandLabel) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(palette.faint))
            }
        },
    ) {
        Box(Modifier.fillMaxWidth().height(height).nestedScroll(toggleByDrag)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(bottom = FooterRoom),
            ) {
                when (request) {
                    UpdateCardRequest.JustUpdated -> JustUpdatedContent(news, text, onPick = { route ->
                        close(false)
                        onOpenRoute(route)
                    })
                    else -> Crossfade(expanded, label = "updateSheetMode") { list ->
                        if (list) {
                            ListContent(release, offer != null, load, news, text)
                        } else {
                            CardContent(release, load, news, text)
                        }
                    }
                }
            }
            val primaryLabel: String
            val primaryIcon: Int?
            val primaryAction: () -> Unit
            when {
                offer == null -> {
                    primaryLabel = stringResource(R.string.done)
                    primaryIcon = null
                    primaryAction = { close(false) }
                }
                phase is AppUpdate.Phase.Ready || phase is AppUpdate.Phase.NeedsPermission -> {
                    primaryLabel = stringResource(R.string.upc_install)
                    primaryIcon = null
                    primaryAction = {
                        context.activityOrNull()?.let(AppUpdate::install)
                        close(false)
                    }
                }
                else -> {
                    primaryLabel = when {
                        askData && sizeText != null -> stringResource(R.string.upc_use_data_size, sizeText)
                        sizeText != null -> stringResource(R.string.upc_update_size, sizeText)
                        else -> stringResource(R.string.upc_update)
                    }
                    primaryIcon = R.drawable.download
                    primaryAction = {
                        when {
                            phase is AppUpdate.Phase.Downloading -> close(false)
                            wifiOnly && !askData && AppUpdate.isMetered(context) -> askData = true
                            else -> {
                                AppUpdate.start(context, offer.release)
                                close(false)
                            }
                        }
                    }
                }
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(0f to palette.menuSurface.copy(alpha = 0f), 0.22f to palette.menuSurface, 1f to palette.menuSurface))
                    .padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 12.dp),
            ) {
                if (askData) {
                    Text(
                        stringResource(R.string.upc_metered_note),
                        color = palette.secondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                UpdateButton(primaryLabel, primaryAction, icon = primaryIcon)
                if (offer != null) {
                    Box(Modifier.fillMaxWidth().height(52.dp).tap({ close(true) }), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.upc_later), color = palette.secondary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHeader(label: String?, versionText: String, size: Dp = 62.dp, radius: Dp = 18.dp, titleSize: Int = 37, subtitle: String? = null) {
    val palette = AppThemeState.palette
    Row(Modifier.padding(horizontal = 20.dp).padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BrandTile(size, radius)
        Column(Modifier.weight(1f)) {
            if (label != null) Text(label, color = palette.secondary, fontSize = 14.5.sp)
            Text(
                versionText,
                fontSize = titleSize.sp,
                lineHeight = (titleSize * 0.95f).sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-titleSize * 0.04f).sp,
                modifier = Modifier.padding(top = if (label != null) 5.dp else 0.dp),
            )
            if (subtitle != null) Text(subtitle, color = palette.secondary, fontSize = 13.5.sp)
        }
    }
}

@Composable
private fun CardContent(release: GithubRelease?, load: NewsLoad, news: ReleaseNews?, text: (Map<String, String>) -> String) {
    val palette = AppThemeState.palette
    val version = release?.let { marketingVersion(it.version) } ?: marketingVersion(BuildConfig.VERSION_NAME)
    SheetHeader(stringResource(R.string.upc_new_version), "${stringResource(R.string.dezzy_app_label)} $version")
    Spacer(Modifier.height(22.dp))
    when {
        load is NewsLoad.Loading -> BonesHost(Modifier.fillMaxWidth().clipToBounds()) {
            Row(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Bone(266.dp, 262.dp, shape = RoundedCornerShape(26.dp))
                Bone(266.dp, 262.dp, shape = RoundedCornerShape(26.dp))
            }
        }
        news != null && news.cards.isNotEmpty() -> {
            val cards = news.cards
            val pager = rememberPagerState(pageCount = { cards.size })
            HorizontalPager(
                state = pager,
                contentPadding = PaddingValues(horizontal = 20.dp),
                pageSize = PageSize.Fixed(266.dp),
                pageSpacing = 12.dp,
                verticalAlignment = Alignment.Top,
            ) { page -> NewsCardView(news, cards[page], text) }
            if (cards.size > 1) {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    repeat(cards.size) { index ->
                        val active = pager.currentPage == index
                        val width by animateDpAsState(if (active) 20.dp else 6.dp, tween(220), label = "dotWidth")
                        val alpha by animateFloatAsState(if (active) 1f else 0.25f, tween(220), label = "dotAlpha")
                        Box(Modifier.size(width, 6.dp).clip(CircleShape).background(palette.primary.copy(alpha = alpha)))
                    }
                }
            }
        }
        else -> NotesFallback(release?.body.orEmpty())
    }
}

@Composable
private fun NewsCardView(news: ReleaseNews, card: NewsCard, text: (Map<String, String>) -> String) {
    val palette = AppThemeState.palette
    val context = LocalContext.current
    val image = card.imageFor(palette.isDark)
    Column(Modifier.width(266.dp).clip(RoundedCornerShape(26.dp)).background(palette.menuRowSurface)) {
        Box(Modifier.fillMaxWidth().height(166.dp).background(palette.tileHigh), contentAlignment = Alignment.Center) {
            if (image != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(news.imageModel(image)).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(painterResource(newsIconRes(card.icon)), contentDescription = null, tint = palette.secondary, modifier = Modifier.size(40.dp))
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
            Text(text(card.title), fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            val body = text(card.text)
            if (body.isNotEmpty()) {
                Text(body, color = palette.secondary, fontSize = 13.5.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun ListContent(release: GithubRelease?, offer: Boolean, load: NewsLoad, news: ReleaseNews?, text: (Map<String, String>) -> String) {
    val palette = AppThemeState.palette
    val version = release?.let { marketingVersion(it.version) } ?: marketingVersion(BuildConfig.VERSION_NAME)
    SheetHeader(
        label = null,
        versionText = "${stringResource(R.string.dezzy_app_label)} $version",
        size = 44.dp,
        radius = 14.dp,
        titleSize = 20,
        subtitle = if (offer) stringResource(R.string.upc_you_have, marketingVersion(BuildConfig.VERSION_NAME)) else null,
    )
    if (load is NewsLoad.Loading) {
        BonesHost(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                listOf(250.dp, 210.dp, 270.dp, 190.dp, 230.dp).forEach { Bone(it, 18.dp, shape = RoundedCornerShape(9.dp)) }
            }
        }
        return
    }
    if (news == null || news.sections.isEmpty()) {
        Spacer(Modifier.height(14.dp))
        NotesFallback(release?.body.orEmpty())
        return
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        news.sections.forEach { section ->
            Text(
                stringResource(
                    when (section.kind) {
                        NewsKind.New -> R.string.upc_section_new
                        NewsKind.Improved -> R.string.upc_section_improved
                        NewsKind.Fixed -> R.string.upc_section_fixed
                    },
                ),
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.7).sp,
                modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
            )
            section.items.forEach { item ->
                Row(Modifier.padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.Top) {
                    Icon(painterResource(newsIconRes(item.icon)), contentDescription = null, tint = palette.primary, modifier = Modifier.size(22.dp))
                    Text(text(item.text), fontSize = 15.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}

/** No pack came with the release, so the notes written on GitHub stand in for the previews. */
@Composable
private fun NotesFallback(body: String) {
    val palette = AppThemeState.palette
    Column(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.menuRowSurface)
            .padding(16.dp),
    ) {
        ChangelogMarkdown(markdown = body, color = palette.secondary, strongColor = palette.primary)
    }
}

@Composable
private fun JustUpdatedContent(news: ReleaseNews?, text: (Map<String, String>) -> String, onPick: (String) -> Unit) {
    val palette = AppThemeState.palette
    SheetHeader(stringResource(R.string.upc_you_now_have), "${stringResource(R.string.dezzy_app_label)} ${marketingVersion(BuildConfig.VERSION_NAME)}")
    val rows = news?.cards.orEmpty().filter { it.action != null }
    if (rows.isEmpty()) return
    Text(
        stringResource(R.string.upc_try_now),
        fontSize = 19.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.7).sp,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 6.dp),
    )
    rows.forEach { card ->
        val action = card.action ?: return@forEach
        val route = if (card.open != null) newsRoute(card.open) else null
        Row(
            Modifier
                .fillMaxWidth()
                .height(74.dp)
                .then(if (route != null) Modifier.tap({ onPick(route) }) else Modifier)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(palette.primary.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                Icon(painterResource(newsIconRes(card.icon)), contentDescription = null, tint = palette.primary, modifier = Modifier.size(25.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(text(action.title), fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = text(action.text)
                if (sub.isNotEmpty()) Text(sub, color = palette.secondary, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (route != null) Icon(painterResource(R.drawable.navigate_next), contentDescription = null, tint = palette.secondary, modifier = Modifier.size(22.dp))
        }
    }
}

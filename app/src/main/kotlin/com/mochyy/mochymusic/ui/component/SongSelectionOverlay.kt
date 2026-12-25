// what a carried pile of songs looks like over the whole app: the covers piled above the finger, the count, and the sheet the pile lands on

package com.mochyy.mochymusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.Playlist
import com.mochyy.mochymusic.models.MediaMetadata
import com.mochyy.mochymusic.models.toMediaMetadata
import com.mochyy.mochymusic.ui.menu.addToPlaylistKeepingSync
import com.mochyy.mochymusic.ui.utils.HighRefreshWhile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CoverShape = RoundedCornerShape(12.dp)
private val CoverBacking = Color(0xFF3A3A3D)
private val CoverShadow = 10.dp
private val BadgeRest = Color(0xFF3A3A3D)
private val BadgeAdding = Color(0xFF2FA866)
// the sheet's little pile shows this many covers
private const val SheetPile = 4

@Composable
internal fun SongSelectionOverlay(selection: SongSelection) {
    val context = LocalContext.current
    val db = LocalDatabase.current
    val sheets = LocalMenuState.current
    val view = LocalView.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val scene = remember(selection, density) { CarryScene(selection, density) }
    DisposableEffect(selection, scene) {
        selection.listener = scene
        onDispose { selection.listener = null }
    }

    // adds in the background so the sheet can close at once; the picks are forgotten either way, there's no pill left holding them
    fun add(playlist: Playlist) {
        val items = selection.tracks()
        selection.busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val current = db.playlist(playlist.id).first()
                    check(current != null && current.playlist.isEditable)
                    addToPlaylistKeepingSync(context, db, current, store(db, resolve(db, items)))
                }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                timber.log.Timber.w(error, "Adding the carried songs failed")
                TopToaster.error(context.getString(R.string.drag_add_failed))
            } finally {
                selection.busy = false
                selection.clear()
            }
        }
    }

    SideEffect {
        scene.haptic = { view.performHapticFeedback(it) }
        scene.onLanded = { playlist ->
            sheets.showSongDropSheet(
                pile = selection.pile(SheetPile),
                count = selection.count,
                playlist = playlist,
                onAdd = { add(playlist) },
                // closed without adding: nothing is saved
                onClosed = { if (!selection.busy) selection.clear() },
            )
        }
    }
    LaunchedEffect(scene) { scene.run() }
    HighRefreshWhile { scene.showing }
    if (!scene.showing) return

    Box(Modifier.fillMaxSize().onGloballyPositioned { scene.origin = it.positionInWindow() }) {
        for (cover in scene.covers) {
            key(cover.id) { CarryCoverImage(scene, cover) }
        }
        CarryBadge(scene)
    }
}

@Composable
private fun CarryCoverImage(scene: CarryScene, cover: CarryCover) {
    AsyncImage(
        model = cover.url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { cover.loaded = true },
        onError = { cover.loaded = true },
        modifier = Modifier
            .size(CarryCoverDp.dp)
            .graphicsLayer {
                scene.frame
                translationX = cover.x.value - scene.origin.x - size.width / 2f
                translationY = cover.y.value - scene.origin.y - size.height / 2f
                rotationZ = cover.rotation.value
                scaleX = cover.scale.value.coerceAtLeast(0f)
                scaleY = scaleX
                alpha = cover.alpha.value.coerceIn(0f, 1f)
                shadowElevation = CoverShadow.toPx() * alpha
                shape = CoverShape
                clip = true
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .background(CoverBacking),
    )
}

// how many songs the pile holds, turning into a green plus while it's over a playlist
@Composable
private fun CarryBadge(scene: CarryScene) {
    val count = scene.count
    val text = if (scene.adding) "+$count" else count.toString()
    Text(
        text,
        color = Color.White,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .graphicsLayer {
                scene.frame
                val top = scene.top
                if (top == null) {
                    alpha = 0f
                    return@graphicsLayer
                }
                val corner = CarryCoverDp.dp.toPx() / 2f * top.scale.value
                translationX = top.x.value - scene.origin.x + corner - size.width * 0.6f
                translationY = top.y.value - scene.origin.y - corner - size.height * 0.4f
                scaleX = scene.badgeScale.value.coerceAtLeast(0f)
                scaleY = scaleX
                alpha = top.alpha.value.coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawBehind {
                scene.frame
                val fill = lerp(BadgeRest, BadgeAdding, scene.plus.value.coerceIn(0f, 1f))
                drawRoundRect(fill, cornerRadius = CornerRadius(size.height / 2f))
            }
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

// what the database knows about a song wins over a row's short subtitle; keeps the pick order and stays under sqlite's bind limit
private suspend fun resolve(db: MusicDatabase, items: List<MediaMetadata>): List<MediaMetadata> = withContext(Dispatchers.IO) {
    val saved = items.chunked(500).flatMap { batch -> db.getSongsByIds(batch.map { it.id }) }.associateBy { it.id }
    items.map { saved[it.id]?.toMediaMetadata() ?: it }
}

private suspend fun store(db: MusicDatabase, items: List<MediaMetadata>): List<String> = withContext(Dispatchers.IO) {
    db.withTransaction { items.forEach { insert(it) } }
    items.map { it.id }
}

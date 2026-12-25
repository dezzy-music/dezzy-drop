package com.mochyy.mochymusic.ui.screens.extras

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.LocalDatabase
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.db.entities.Song
import com.mochyy.mochymusic.extras.Capsule
import com.mochyy.mochymusic.extras.Capsules
import com.mochyy.mochymusic.extras.PlayRecord
import com.mochyy.mochymusic.extras.storedStartMs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

private class CapsuleData(val capsule: Capsule, val songs: Map<String, Song>)

@Composable
fun CapsuleScreen(navController: NavController) {
    val database = LocalDatabase.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var day by remember { mutableStateOf(LocalDate.now()) }
    var data by remember { mutableStateOf<CapsuleData?>(null) }
    val pager = rememberPagerState { 2 }
    val layers = listOf(rememberGraphicsLayer(), rememberGraphicsLayer())

    LaunchedEffect(day) {
        data = withContext(Dispatchers.IO) {
            val from = day.storedStartMs()
            val records = database.recapEvents(from, day.plusDays(1).storedStartMs()).map { PlayRecord(it.songId, it.timestamp, it.playTime) }
            val ids = records.map { it.songId }.distinct()
            val before = if (ids.isEmpty()) emptySet() else database.songsPlayedBefore(ids, from).toSet()
            val capsule = Capsules.build(records, before)
            CapsuleData(capsule, if (ids.isEmpty()) emptyMap() else database.getSongsByIds(capsule.columns.map { it.songId } + listOfNotNull(capsule.topSongId)).associateBy { it.id })
        }
    }

    ExtrasPage(title = stringResource(R.string.exp_capsule_title), onBack = { navController.popBackStack() }) {
        val d = data
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { day = day.minusDays(1) }) { Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.diary_prev_day)) }
            Box(Modifier.weight(1f))
            IconButton(onClick = { day = day.plusDays(1) }, enabled = day < LocalDate.now()) {
                Icon(painterResource(R.drawable.arrow_back), stringResource(R.string.diary_next_day), Modifier.rotate(180f))
            }
        }
        if (d == null) return@ExtrasPage
        if (d.capsule.topSongId == null) {
            ExtrasHint(stringResource(R.string.capsule_empty))
            return@ExtrasPage
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 36.dp), pageSpacing = 12.dp) { page ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxHeight().aspectRatio(0.62f, matchHeightConstraintsFirst = true)
                        .drawWithContent {
                            layers[page].record { this@drawWithContent.drawContent() }
                            drawLayer(layers[page])
                        },
                ) {
                    if (page == 0) CapsuleTop(d, day) else CapsuleColumns(d)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            CircleAction(R.drawable.share, stringResource(R.string.capsule_share)) {
                scope.launch { exportCard(context, layers[pager.currentPage], save = false) }
            }
            Box(Modifier.width(32.dp))
            CircleAction(R.drawable.download, stringResource(R.string.capsule_save)) {
                scope.launch { exportCard(context, layers[pager.currentPage], save = true) }
            }
        }
    }
}

@Composable
private fun CircleAction(icon: Int, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onPrimary)
        }
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun CapsuleTop(d: CapsuleData, day: LocalDate) {
    val top = d.songs[d.capsule.topSongId]
    val dayName = day.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val minutes = (d.capsule.totalMs / 60_000L).toInt().coerceAtLeast(1)
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(Color(0xFF241410))) {
        AsyncImage(top?.song?.thumbnailUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent, Color(0xDD000000)))))
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text(stringResource(R.string.capsule_your_day, dayName), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                Text(top?.song?.title.orEmpty(), color = Color.White, fontSize = 38.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
            }
            Column {
                Text(pluralStringResource(R.plurals.capsule_minutes, minutes, minutes), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                if (d.capsule.newSongs > 0) {
                    Text(pluralStringResource(R.plurals.capsule_new_songs, d.capsule.newSongs, d.capsule.newSongs), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
                }
            }
        }
    }
}

/** the hour of the day as a part of the day: 5 to 11 morning, 12 to 18 afternoon, the rest night */
private fun partOfDay(hour: Float): Int = when (hour.toInt()) {
    in 5..11 -> 0
    in 12..18 -> 1
    else -> 2
}

@Composable
private fun CapsuleColumns(d: CapsuleData) {
    val scheme = MaterialTheme.colorScheme
    val cols = d.capsule.columns
    val names = listOf(stringResource(R.string.tod_morning), stringResource(R.string.tod_afternoon), stringResource(R.string.tod_night))
    val first = names[partOfDay(cols.first().hour)]
    val last = names[partOfDay(cols.last().hour)]
    val peak = cols.maxOf { it.listenedMs }.toFloat().coerceAtLeast(1f)
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)).background(scheme.surfaceContainerHigh).padding(22.dp),
    ) {
        if (partOfDay(cols.first().hour) == partOfDay(cols.last().hour)) {
            Text(stringResource(R.string.capsule_all_in, first), fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
        } else {
            Text(stringResource(R.string.capsule_from, first), fontSize = 14.sp, color = scheme.onSurfaceVariant)
            Text(stringResource(R.string.capsule_to, last), fontSize = 30.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
            cols.forEach { m ->
                val song = d.songs[m.songId]
                Box(
                    Modifier.width(26.dp).fillMaxHeight(0.25f + 0.65f * (m.listenedMs / peak)).clip(RoundedCornerShape(topStart = 13.dp, topEnd = 13.dp)).background(scheme.surfaceContainerHighest),
                ) {
                    AsyncImage(song?.song?.thumbnailUrl, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val hours = listOf(cols.first().hour, (cols.first().hour + cols.last().hour) / 2f, cols.last().hour)
            hours.forEach { Text("${it.toInt()} h", fontSize = 12.sp, color = scheme.onSurfaceVariant) }
        }
    }
}

/** draws the card into a picture and either shares it or puts it in the Pictures folder; nothing leaves the phone except what the person chooses */
private suspend fun exportCard(context: Context, layer: GraphicsLayer, save: Boolean) {
    val bitmap: Bitmap = runCatching { layer.toImageBitmap().asAndroidBitmap() }.getOrNull() ?: run {
        Toast.makeText(context, R.string.capsule_save_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val name = "dezzy-capsule-${System.currentTimeMillis()}.png"
    if (save && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Dezzy")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                context.contentResolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }.isSuccess
        }
        Toast.makeText(context, if (ok) R.string.capsule_saved else R.string.capsule_save_failed, Toast.LENGTH_SHORT).show()
        return
    }
    // sharing (and saving on old Androids, which have no folder to write to without a permission) goes through the share sheet
    val uri = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "images").apply { mkdirs() }
            val file = File(dir, name)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
        }.getOrNull()
    }
    if (uri == null) {
        Toast.makeText(context, R.string.capsule_save_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.capsule_share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

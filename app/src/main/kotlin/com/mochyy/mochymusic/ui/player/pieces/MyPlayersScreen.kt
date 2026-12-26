/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.player.pieces

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.DefaultDialog
import com.mochyy.mochymusic.ui.component.barsBottomPadding
import com.mochyy.mochymusic.ui.component.SkeletonMark
import com.mochyy.mochymusic.ui.component.TextFieldDialog
import com.mochyy.mochymusic.ui.player.share.item.FitScaled
import com.mochyy.mochymusic.ui.player.styles.PlayerDesignPreview
import com.mochyy.mochymusic.ui.screens.extras.ExtrasPage

/** the route of the page */
const val MyPlayersRoute = "my_players"

/** "My players": the designs a person saved or received, each drawn as it looks, still, with an example song */
@Composable
fun MyPlayersScreen(navController: NavController) {
    val mine = rememberMyPlayers()
    val incoming = PlayerDesignInbox.waiting
    var renaming by remember { mutableStateOf<Int?>(null) }
    var deleting by remember { mutableStateOf<Int?>(null) }
    // under the mini player and the navigation bar, whatever the phone has there
    val bottom = barsBottomPadding()

    ExtrasPage(title = stringResource(R.string.pe_my_players), onBack = { navController.navigateUp() }, listToEdge = true) {
        if (mine.designs.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 32.dp).padding(bottom = bottom), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.pe_my_players_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            // only the tiles on screen are drawn
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottom + 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(mine.designs) { index, design ->
                    DesignTile(
                        design,
                        onUse = { mine.use(design) },
                        onShare = { PlayerDesigns.share(design) },
                        onRename = { renaming = index },
                        onDelete = { deleting = index },
                    )
                }
            }
        }
    }

    renaming?.let { index ->
        val design = mine.designs.getOrNull(index)
        if (design == null) renaming = null else TextFieldDialog(
            title = { Text(stringResource(R.string.pe_rename)) },
            initialTextFieldValue = TextFieldValue(design.name),
            isInputValid = { PlayerDesigns.cleanName(it).isNotEmpty() },
            onDone = { mine.rename(index, it) },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { index ->
        val design = mine.designs.getOrNull(index)
        if (design == null) deleting = null else DefaultDialog(
            onDismiss = { deleting = null },
            title = { Text(stringResource(R.string.pe_delete)) },
            buttons = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = { mine.delete(index); deleting = null }) { Text(stringResource(R.string.pe_delete)) }
            },
        ) {
            Text(stringResource(R.string.pe_delete_ask, design.name), style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (incoming != null) ReceivedDesign(incoming, mine)
}

/** one saved design: its picture, its name and what can be done with it */
@Composable
private fun DesignTile(design: PlayerDesign, onUse: () -> Unit, onShare: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DesignPicture(design, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Text(
            design.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onUse) { Text(stringResource(R.string.pe_use), maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TileAction(R.drawable.share, stringResource(R.string.pe_share), onShare)
            TileAction(R.drawable.edit, stringResource(R.string.pe_rename), onRename)
            TileAction(R.drawable.delete, stringResource(R.string.pe_delete), onDelete)
        }
    }
}

@Composable
private fun TileAction(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(icon), label, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** the design as it looks, a phone's screen shrunk to [modifier]'s width, with a shimmer under it until it has drawn */
@Composable
private fun DesignPicture(design: PlayerDesign, modifier: Modifier) {
    Box(modifier.aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp))) {
        SkeletonMark(Modifier.fillMaxSize())
        FitScaled(360.dp, 640.dp, Modifier.fillMaxSize()) { PlayerDesignPreview(design.style, design.pieces, Modifier.fillMaxSize()) }
    }
}

/** a design that arrived in a link: shown first, and nothing changes until one of the buttons is tapped */
@Composable
private fun ReceivedDesign(design: PlayerDesign, mine: MyPlayers) {
    val origins = remember(design) { PlayerDesigns.originsOf(design.pieces) }
    val close = { PlayerDesignInbox.take(); Unit }
    DefaultDialog(
        onDismiss = close,
        title = { Text(stringResource(R.string.pe_received_title)) },
        buttons = {
            TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = { if (mine.save(design)) close() }) { Text(stringResource(R.string.pe_save_mine)) }
            TextButton(onClick = { mine.use(design); close() }) { Text(stringResource(R.string.pe_use)) }
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            DesignPicture(design, Modifier.width(110.dp))
            Column(Modifier.weight(1f)) {
                Text(design.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.pe_made_of), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(design.style.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                origins.forEach { (slot, source) ->
                    val where = stringResource(if (source == PieceSource.DEZZY) R.string.pe_tag_dezzy else R.string.pe_tag_mochy)
                    Text(stringResource(R.string.pe_origin_item, stringResource(slot.labelRes), where), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.pe_received_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

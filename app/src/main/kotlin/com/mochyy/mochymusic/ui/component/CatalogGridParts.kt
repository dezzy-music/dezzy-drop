/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.mochyy.mochymusic.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.radio.LocalRadioColors
import com.mochyy.mochymusic.radio.RadioPill
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

@Composable
internal fun CatalogGridAutoLoad(
    gridState: LazyGridState,
    hasMore: Boolean,
    loadingInitial: Boolean,
    loadingMore: Boolean,
    error: Boolean,
    threshold: Int = 6,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(gridState, hasMore, loadingInitial, loadingMore, error) {
        if (!hasMore || loadingInitial || loadingMore || error) return@LaunchedEffect
        snapshotFlow {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 1 - threshold
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }
}

@Composable
internal fun CatalogListAutoLoad(
    listState: LazyListState,
    hasMore: Boolean,
    loadingInitial: Boolean,
    loadingMore: Boolean,
    error: Boolean,
    threshold: Int = 5,
    onLoadMore: () -> Unit,
) {
    LaunchedEffect(listState, hasMore, loadingInitial, loadingMore, error) {
        if (!hasMore || loadingInitial || loadingMore || error) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 1 - threshold
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onLoadMore() }
    }
}

internal fun LazyGridScope.catalogSkeletonGrid(
    count: Int = 6,
    aspectRatio: Float = 1f,
) {
    items(count, key = { "skeleton_$it" }) {
        val fill = LocalRadioColors.current.pill
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .clip(RoundedCornerShape(14.dp))
                    .background(fill),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(fill),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.55f)
                    .height(10.dp)
                    .clip(CircleShape)
                    .background(fill),
            )
        }
    }
}

internal fun LazyGridScope.catalogFooter(
    loadingMore: Boolean,
    error: Boolean,
    hasItems: Boolean,
    errorText: String,
    onRetry: () -> Unit,
    noticeText: String? = null,
) {
    if (loadingMore) {
        item(key = "catalog_loading_more", span = { GridItemSpan(maxLineSpan) }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                SkeletonMark(modifier = Modifier.size(24.dp), color = LocalRadioColors.current.text)
            }
        }
    } else if (error && hasItems) {
        item(key = "catalog_retry_footer", span = { GridItemSpan(maxLineSpan) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = errorText,
                    color = LocalRadioColors.current.secondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                )
                RadioPill(stringResource(R.string.catalog_retry), onClick = onRetry)
            }
        }
    } else if (!noticeText.isNullOrBlank() && hasItems) {
        item(key = "catalog_notice_footer", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = noticeText,
                color = LocalRadioColors.current.secondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp),
            )
        }
    }
}

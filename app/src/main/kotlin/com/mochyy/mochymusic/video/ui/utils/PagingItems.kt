// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow). SPDX-License-Identifier: GPL-3.0-only
package com.mochyy.mochymusic.video.ui.utils

import androidx.paging.compose.LazyPagingItems

/**
 * [LazyPagingItems.peek], or null past the end. A lazy grid can ask for keys with the count it last
 * composed after the paged list has already shrunk (#2541).
 */
fun <T : Any> LazyPagingItems<T>.peekOrNull(index: Int): T? = if (index in 0 until itemCount) peek(index) else null

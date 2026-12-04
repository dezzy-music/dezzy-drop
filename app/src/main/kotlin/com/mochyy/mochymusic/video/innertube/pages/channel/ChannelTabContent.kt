// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.innertube.pages.channel

import com.mochyy.mochymusic.video.innertube.pages.renderer.FeedItem
import com.mochyy.mochymusic.video.innertube.pages.renderer.FeedItemOwner
import com.mochyy.mochymusic.video.innertube.pages.renderer.FeedShelf

/**
 * One page of one channel tab. Grid tabs fill [items], shelf tabs fill [sections].
 *
 * A sort chip's token is itself a continuation, so switching sort and loading a page are the same
 * request with a different token.
 */
data class ChannelTabContent(
    val kind: ChannelTabKind,
    val items: List<FeedItem> = emptyList(),
    val sections: List<FeedShelf> = emptyList(),
    val filters: List<ChannelFilterGroup> = emptyList(),
    val continuation: String? = null,
    val owner: FeedItemOwner = FeedItemOwner(),
)

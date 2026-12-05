// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.screens.categories

import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.innertube.pages.explore.ExploreDestination

/** One tab of the Explore screen, and everything the ViewModel needs to load it. */
data class CategoryTab(
    val destination: ExploreDestination,
    val labelRes: Int,
)

/**
 * The tabs Explore shows, in the order they ship.
 *
 * Trending, Podcasts, Movies and Shopping are all absent on purpose: each answers 400, 429 or an
 * empty page for an anonymous client. See [ExploreDestination].
 */
val CATEGORY_TABS: List<CategoryTab> =
    listOf(
        CategoryTab(ExploreDestination.LIVE, R.string.vid_category_live),
        CategoryTab(ExploreDestination.GAMING, R.string.vid_category_gaming),
        CategoryTab(ExploreDestination.MUSIC, R.string.vid_category_music),
        CategoryTab(ExploreDestination.NEWS, R.string.vid_category_news),
        CategoryTab(ExploreDestination.SPORTS, R.string.vid_category_sports),
        CategoryTab(ExploreDestination.LEARNING, R.string.vid_category_learning),
        CategoryTab(ExploreDestination.FASHION, R.string.vid_category_fashion),
    )

// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.comments

import com.mochyy.mochymusic.video.data.model.Comment
import com.mochyy.mochymusic.video.innertube.pages.VideoCommentSort

/**
 * One page of comments, the continuation that loads the next one, and the orders the section offers.
 *
 * [disabled] marks a video whose uploader turned comments off, as opposed to one nobody has
 * commented on yet.
 */
data class CommentsPageResult(
    val comments: List<Comment> = emptyList(),
    val continuation: String? = null,
    val sortOptions: List<VideoCommentSort> = emptyList(),
    val totalText: String? = null,
    val totalCount: Long? = null,
    val disabled: Boolean = false,
) {
    val hasMore: Boolean get() = continuation != null

    companion object {
        val EMPTY = CommentsPageResult()
        val DISABLED = CommentsPageResult(disabled = true)
    }
}

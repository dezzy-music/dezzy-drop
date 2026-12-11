// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.ui.components.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.utils.CardTextFormatter
import com.mochyy.mochymusic.video.utils.DateContext
import com.mochyy.mochymusic.video.utils.DateDisplayMode
import com.mochyy.mochymusic.video.utils.formatPremiereDate
import com.mochyy.mochymusic.video.utils.formatScheduledStart
import com.mochyy.mochymusic.video.utils.upcomingReleaseMs

@Composable
fun videoMetadataLine(
    video: Video,
    isUpcoming: Boolean,
    channelName: String = video.channelName,
    includeChannel: Boolean = false,
): String {
    val dateSettings = rememberDateDisplaySettings()
    if (isUpcoming) {
        val mode = dateSettings.resolve(DateContext.LISTS)
        val releaseMs = remember(video.timestamp, video.uploadDate) { upcomingReleaseMs(video.timestamp, video.uploadDate) }
        val scheduled =
            remember(releaseMs, video.uploadDate, mode) {
                releaseMs?.let { formatScheduledStart(it, mode) } ?: formatPremiereDate(video.uploadDate)
            }
        // "Scheduled for in 2 days" does not read, so a relative span for a stream says "Live in".
        val prefix =
            when {
                !video.isScheduledLive -> R.string.vid_premiere_date_prefix
                releaseMs == null || mode == DateDisplayMode.EXACT -> R.string.vid_scheduled_for_prefix
                else -> R.string.vid_live_in_prefix
            }
        return scheduled
            ?.let { stringResource(prefix, it) }
            ?: video.uploadDate.takeIf(String::isNotBlank)
            ?: stringResource(if (video.isScheduledLive) R.string.vid_upcoming_live_stream else R.string.vid_premiere_soon)
    }

    val labels = rememberDateLabels()
    val viewsTemplate = stringResource(R.string.vid_views_template)
    val byline =
        remember(video.uploadDate, video.timestamp, video.timestampIsExact, video.viewCount, dateSettings, labels, viewsTemplate) {
            CardTextFormatter.byline(
                uploadDate = video.uploadDate,
                timestamp = video.timestamp,
                timestampIsExact = video.timestampIsExact,
                viewCount = video.viewCount,
                settings = dateSettings,
                labels = labels,
                viewsTemplate = viewsTemplate,
            )
        }
    val uploadedAt = byline.date

    // A zero count means "not reported" — members-only uploads carry no view count at all — so the
    // row shows the date alone rather than a literal "0 views".
    if (video.viewCount <= 0L) {
        return when {
            !includeChannel -> uploadedAt
            uploadedAt.isBlank() -> channelName
            else -> stringResource(R.string.vid_video_metadata_short_template, channelName, uploadedAt)
        }
    }

    // A live stream has viewers but no date, and a row must not end in a dangling separator.
    val views = byline.views
    return when {
        uploadedAt.isBlank() && includeChannel -> stringResource(R.string.vid_video_metadata_short_template, channelName, views)
        uploadedAt.isBlank() -> views
        includeChannel -> stringResource(R.string.vid_video_metadata_template, channelName, views, uploadedAt)
        else -> stringResource(R.string.vid_video_metadata_short_template, views, uploadedAt)
    }
}

package com.mochyy.mochymusic.ui.player.video

import com.mochyy.mochymusic.utils.VideoTrack
import com.mochyy.mochymusic.utils.chunked
import java.util.Locale

// a dash manifest written from the sizes youtube handed us, so exoplayer can fetch small pieces and change size on its own
internal object VideoDash {
    fun manifest(family: List<VideoTrack>, durationMs: Long): String? {
        if (!family.chunked || durationMs <= 0L) return null
        // one codec per manifest, the player can only glide between sizes of the same kind
        val mimeType = family.first().mimeType
        val tracks = family.filter { it.mimeType == mimeType }
        val duration = seconds(durationMs)
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            append("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\"")
            append(" type=\"static\" minBufferTime=\"PT1.500S\" mediaPresentationDuration=\"").append(duration).append("\">")
            append("<Period start=\"PT0S\" duration=\"").append(duration).append("\">")
            append("<AdaptationSet id=\"0\" contentType=\"video\" mimeType=\"").append(escape(mimeType))
            append("\" subsegmentAlignment=\"true\" subsegmentStartsWithSAP=\"1\">")
            for (track in tracks) {
                val init = track.initRange ?: continue
                val index = track.indexRange ?: continue
                append("<Representation id=\"").append(track.itag)
                append("\" codecs=\"").append(escape(track.codecs))
                append("\" bandwidth=\"").append(track.bitrate)
                append("\" width=\"").append(track.width)
                append("\" height=\"").append(track.height)
                append("\" frameRate=\"").append(track.fps).append("\">")
                append("<BaseURL>").append(escape(track.url)).append("</BaseURL>")
                append("<SegmentBase indexRange=\"").append(index.first).append('-').append(index.last).append("\">")
                append("<Initialization range=\"").append(init.first).append('-').append(init.last).append("\"/>")
                append("</SegmentBase></Representation>")
            }
            append("</AdaptationSet></Period></MPD>")
        }
    }

    // the sound half of a two-file manifest: the tv gets the picture and the sound as separate files, which its player handles in dash but not in hls
    internal class Sound(
        val itag: Int,
        val codecs: String,
        val bitrate: Int,
        val initRange: LongRange,
        val indexRange: LongRange,
    )

    // one picture and one sound, each at its own address (the phone's bridge, not youtube's), each as its own adaptation set
    fun twoTrackManifest(video: VideoTrack, videoUrl: String, sound: Sound, soundUrl: String, durationMs: Long): String? {
        val videoInit = video.initRange ?: return null
        val videoIndex = video.indexRange ?: return null
        if (durationMs <= 0L) return null
        val duration = seconds(durationMs)
        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            append("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\"")
            append(" type=\"static\" minBufferTime=\"PT1.500S\" mediaPresentationDuration=\"").append(duration).append("\">")
            append("<Period start=\"PT0S\" duration=\"").append(duration).append("\">")
            append("<AdaptationSet id=\"0\" contentType=\"video\" mimeType=\"").append(escape(video.mimeType))
            append("\" subsegmentAlignment=\"true\" subsegmentStartsWithSAP=\"1\">")
            append("<Representation id=\"").append(video.itag)
            append("\" codecs=\"").append(escape(video.codecs))
            append("\" bandwidth=\"").append(video.bitrate)
            append("\" width=\"").append(video.width)
            append("\" height=\"").append(video.height)
            append("\" frameRate=\"").append(video.fps).append("\">")
            append("<BaseURL>").append(escape(videoUrl)).append("</BaseURL>")
            append("<SegmentBase indexRange=\"").append(videoIndex.first).append('-').append(videoIndex.last).append("\">")
            append("<Initialization range=\"").append(videoInit.first).append('-').append(videoInit.last).append("\"/>")
            append("</SegmentBase></Representation></AdaptationSet>")
            append("<AdaptationSet id=\"1\" contentType=\"audio\" mimeType=\"audio/mp4\" lang=\"und\"")
            append(" subsegmentAlignment=\"true\" subsegmentStartsWithSAP=\"1\">")
            append("<Representation id=\"").append(sound.itag)
            append("\" codecs=\"").append(escape(sound.codecs))
            append("\" bandwidth=\"").append(sound.bitrate).append("\">")
            append("<AudioChannelConfiguration schemeIdUri=\"urn:mpeg:dash:23003:3:audio_channel_configuration:2011\" value=\"2\"/>")
            append("<BaseURL>").append(escape(soundUrl)).append("</BaseURL>")
            append("<SegmentBase indexRange=\"").append(sound.indexRange.first).append('-').append(sound.indexRange.last).append("\">")
            append("<Initialization range=\"").append(sound.initRange.first).append('-').append(sound.initRange.last).append("\"/>")
            append("</SegmentBase></Representation></AdaptationSet></Period></MPD>")
        }
    }

    private fun seconds(ms: Long) = String.format(Locale.ROOT, "PT%.3fS", ms / 1000.0)

    private fun escape(text: String) = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}

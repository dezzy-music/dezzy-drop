package com.mochyy.mochymusic.video.data.engagement

import android.content.Context
import com.mochyy.mochymusic.db.MusicDatabase
import com.mochyy.mochymusic.db.entities.SongEntity
import com.mochyy.mochymusic.video.data.local.LikedVideoInfo
import com.mochyy.mochymusic.video.data.local.LikedVideosRepository
import com.mochyy.mochymusic.video.data.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps liked music videos in Videos and liked songs in Dezzy in sync without bouncing.
 * Each direction writes directly to the opposite store only if the target state differs.
 */
@Singleton
class SharedLikeBridge
    @Inject
    constructor(
        private val musicDatabase: MusicDatabase,
    ) {
        suspend fun onVideoLiked(video: Video) {
            val isMusicVideo = video.isMusic || video.category.equals("Music", ignoreCase = true)
            if (!isMusicVideo) return

            val existing = musicDatabase.song(video.id).first()?.song
            if (existing?.liked == true) return

            if (existing != null) {
                musicDatabase.query {
                    update(existing.toggleLike())
                }
            } else {
                val now = LocalDateTime.now()
                musicDatabase.query {
                    insert(
                        SongEntity(
                            id = video.id,
                            title = video.title,
                            duration = video.duration,
                            thumbnailUrl = video.thumbnailUrl,
                            liked = true,
                            likedDate = now,
                            inLibrary = now,
                            addedByLike = true,
                        ),
                    )
                }
            }
        }

        suspend fun onVideoUnliked(videoId: String) {
            val existing = musicDatabase.song(videoId).first()?.song ?: return
            if (!existing.liked) return

            musicDatabase.query {
                update(existing.copy(liked = false, likedDate = null))
            }
        }

        companion object {
            private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            fun syncFromMusic(
                context: Context,
                song: SongEntity,
                artistName: String = "",
            ) {
                val appContext = context.applicationContext
                bridgeScope.launch {
                    val repo = LikedVideosRepository.getInstance(appContext)
                    val currentState = repo.getLikeState(song.id).first()
                    if (song.liked) {
                        if (currentState == "LIKED") return@launch
                        repo.likeVideo(
                            LikedVideoInfo(
                                videoId = song.id,
                                title = song.title,
                                thumbnail = song.thumbnailUrl.orEmpty(),
                                channelName = artistName,
                                channelId = null,
                                durationSeconds = song.duration.coerceAtLeast(0),
                            ),
                        )
                    } else {
                        if (currentState != "LIKED") return@launch
                        repo.removeLikeState(song.id)
                    }
                }
            }
        }
    }

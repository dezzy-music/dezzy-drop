// Adapted from Flow by A-EDev (https://github.com/Flow-Tube/Flow), GPL-3.0
package com.mochyy.mochymusic.video.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.video.data.model.Channel
import com.mochyy.mochymusic.video.data.model.Playlist
import com.mochyy.mochymusic.video.data.model.Video
import com.mochyy.mochymusic.video.data.profile.StoreScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

val Context.dataStore: DataStore<Preferences> by safePreferencesDataStore(name = "flow_preferences", scope = StoreScope.PROFILE_SETTINGS)

class LocalDataManager
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        private val gson = Gson()

        companion object {
            private val THEME_MODE = stringPreferencesKey("theme_mode")
            private val ACCENT_COLOR = stringPreferencesKey("accent_color")
            private val SUBSCRIPTIONS = stringPreferencesKey("subscriptions")
            private val WATCH_HISTORY = stringPreferencesKey("watch_history")
            private val LIKED_VIDEOS = stringPreferencesKey("liked_videos")
            private val PLAYLISTS = stringPreferencesKey("playlists")
            private val SEARCH_HISTORY = stringSetPreferencesKey("search_history")
            private val VIDEO_QUALITY_WIFI = stringPreferencesKey("quality_wifi")
            private val VIDEO_QUALITY_CELLULAR = stringPreferencesKey("quality_cellular")
            private val BACKGROUND_PLAY = stringPreferencesKey("background_play")
            private val TRENDING_REGION = stringPreferencesKey("trending_region")
            private val LAST_UPDATE_CHECK = stringPreferencesKey("last_update_check")
            private val UPDATE_SKIPPED_VERSION = stringPreferencesKey("update_skipped_version")
            private val UPDATE_NOTIFIED_VERSION = stringPreferencesKey("update_notified_version")
            private val BEDTIME_REMINDER =
                androidx.datastore.preferences.core
                    .booleanPreferencesKey("bedtime_reminder")
            private val BEDTIME_START_HOUR =
                androidx.datastore.preferences.core
                    .intPreferencesKey("bedtime_start_hour")
            private val BEDTIME_START_MINUTE =
                androidx.datastore.preferences.core
                    .intPreferencesKey("bedtime_start_minute")
            private val BEDTIME_END_HOUR =
                androidx.datastore.preferences.core
                    .intPreferencesKey("bedtime_end_hour") // Optional, mostly for UI
            private val BEDTIME_END_MINUTE =
                androidx.datastore.preferences.core
                    .intPreferencesKey("bedtime_end_minute")

            private val BREAK_REMINDER =
                androidx.datastore.preferences.core
                    .booleanPreferencesKey("break_reminder")
            private val BREAK_FREQUENCY =
                androidx.datastore.preferences.core
                    .intPreferencesKey("break_frequency") // Minutes

            private val CUSTOM_THEME_COLORS = stringPreferencesKey("custom_theme_colors")
            private val CUSTOM_THEME_PALETTES = stringPreferencesKey("custom_theme_palettes_v2")
            private val CUSTOM_THEMES = stringPreferencesKey("custom_themes")
            private val ACTIVE_CUSTOM_THEME = stringPreferencesKey("custom_theme_id")
            private const val LEGACY_CUSTOM_THEME_ID = "custom-android-legacy"
            private val THEME_VARIANT = stringPreferencesKey("theme_variant")
            private val SYSTEM_LIGHT_THEME_MODE = stringPreferencesKey("system_light_theme_mode")
            private val SYSTEM_DARK_THEME_MODE = stringPreferencesKey("system_dark_theme_mode")
            private val SYSTEM_DARK_THEME_VARIANT = stringPreferencesKey("system_dark_theme_variant")
            private val SKELETON_GRADIENT = booleanPreferencesKey("skeleton_gradient")
            private val LOADING_ANIMATION = stringPreferencesKey("loading_animation")
            private val MARQUEE_ENABLED = booleanPreferencesKey("marquee_enabled")
            private val CLASSIC_LOADING_INDICATOR = booleanPreferencesKey("classic_loading_indicator")

            val AUTO_BACKUP_LAST_RUN =
                androidx.datastore.preferences.core
                    .longPreferencesKey("auto_backup_last_run")

            /** Keys kept in the device store and shared by every profile; see DevicePreferencesStore.kt. */
            internal val DEVICE_KEY_NAMES =
                setOf(
                    LAST_UPDATE_CHECK.name,
                    UPDATE_SKIPPED_VERSION.name,
                    UPDATE_NOTIFIED_VERSION.name,
                    AUTO_BACKUP_LAST_RUN.name,
                )

            /** Theme names restore rebuilds itself, normalising old theme modes and folding legacy palettes into one theme. */
            private val ThemeRestoreNames =
                setOf(
                    THEME_MODE.name,
                    THEME_VARIANT.name,
                    ACCENT_COLOR.name,
                    CUSTOM_THEME_COLORS.name,
                    CUSTOM_THEME_PALETTES.name,
                    CUSTOM_THEMES.name,
                    ACTIVE_CUSTOM_THEME.name,
                    SYSTEM_LIGHT_THEME_MODE.name,
                    SYSTEM_DARK_THEME_MODE.name,
                    SYSTEM_DARK_THEME_VARIANT.name,
                )

            /**
             * The settings this store carries in a backup and takes back on restore. Every key the
             * code declares is either here or in [NOT_BACKED_UP], and `SettingsBackupCoverageTest`
             * fails otherwise; a key an older version left in the file belongs to neither and stays.
             */
            internal val BACKED_UP_NAMES: Set<String> =
                ThemeRestoreNames +
                    setOf(
                        BEDTIME_REMINDER.name,
                        BEDTIME_START_HOUR.name,
                        BEDTIME_START_MINUTE.name,
                        BEDTIME_END_HOUR.name,
                        BEDTIME_END_MINUTE.name,
                        BREAK_REMINDER.name,
                        BREAK_FREQUENCY.name,
                        SKELETON_GRADIENT.name,
                        LOADING_ANIMATION.name,
                        MARQUEE_ENABLED.name,
                        CLASSIC_LOADING_INDICATOR.name,
                    )

            /** Keys in this store a backup leaves out, each with the reason. */
            internal val NOT_BACKED_UP: Map<String, String> =
                listOf(SUBSCRIPTIONS, WATCH_HISTORY, LIKED_VIDEOS, PLAYLISTS, SEARCH_HISTORY)
                    .associate { it.name to "legacy library copy; the backup carries the library itself" } +
                    listOf(VIDEO_QUALITY_WIFI, VIDEO_QUALITY_CELLULAR, BACKGROUND_PLAY, TRENDING_REGION)
                        .associate { it.name to "legacy; the player settings own these names now" } +
                    DEVICE_KEY_NAMES.associateWith { "device state, kept in the device store" }
        }

        enum class AutoBackupFrequency { NONE, DAILY, WEEKLY, MONTHLY }

        enum class AutoBackupType { APP_DATA, BRAIN, MASTER }

        // Update Settings
        val lastUpdateCheck: Flow<Long> =
            context.devicePreferencesDataStore.data.map { prefs ->
                prefs[LAST_UPDATE_CHECK]?.toLongOrNull() ?: 0L
            }

        suspend fun setLastUpdateCheck(timestamp: Long) {
            context.devicePreferencesDataStore.edit { prefs ->
                prefs[LAST_UPDATE_CHECK] = timestamp.toString()
            }
        }

        val skippedUpdateVersion: Flow<String?> = context.devicePreferencesDataStore.data.map { it[UPDATE_SKIPPED_VERSION] }

        suspend fun setSkippedUpdateVersion(version: String) {
            context.devicePreferencesDataStore.edit { it[UPDATE_SKIPPED_VERSION] = version }
        }

        val notifiedUpdateVersion: Flow<String?> = context.devicePreferencesDataStore.data.map { it[UPDATE_NOTIFIED_VERSION] }

        suspend fun setNotifiedUpdateVersion(version: String) {
            context.devicePreferencesDataStore.edit { it[UPDATE_NOTIFIED_VERSION] = version }
        }

        val skeletonGradient: Flow<Boolean> = context.dataStore.data.map { prefs -> prefs[SKELETON_GRADIENT] ?: false }

        val loadingAnimation: Flow<LoadingAnimation> =
            context.dataStore.data.map { prefs ->
                LoadingAnimation.entries.firstOrNull { it.name == prefs[LOADING_ANIMATION] } ?: LoadingAnimation.PULSE
            }

        suspend fun setLoadingAnimation(animation: LoadingAnimation) {
            context.dataStore.edit { prefs -> prefs[LOADING_ANIMATION] = animation.name }
        }

        val marqueeEnabled: Flow<Boolean> = context.dataStore.data.map { prefs -> prefs[MARQUEE_ENABLED] ?: true }

        suspend fun setMarqueeEnabled(enabled: Boolean) {
            context.dataStore.edit { prefs -> prefs[MARQUEE_ENABLED] = enabled }
        }

        suspend fun setSkeletonGradient(enabled: Boolean) {
            context.dataStore.edit { prefs -> prefs[SKELETON_GRADIENT] = enabled }
        }

        val classicLoadingIndicator: Flow<Boolean> = context.dataStore.data.map { prefs -> prefs[CLASSIC_LOADING_INDICATOR] ?: false }

        suspend fun setClassicLoadingIndicator(enabled: Boolean) {
            context.dataStore.edit { prefs -> prefs[CLASSIC_LOADING_INDICATOR] = enabled }
        }

        // Subscriptions
        val subscriptions: Flow<List<Channel>> =
            context.dataStore.data.map { prefs ->
                val json = prefs[SUBSCRIPTIONS] ?: "[]"
                gson.fromJson(json, object : TypeToken<List<Channel>>() {}.type)
            }

        suspend fun addSubscription(channel: Channel) {
            context.dataStore.edit { prefs ->
                val current: List<Channel> =
                    gson.fromJson(
                        prefs[SUBSCRIPTIONS] ?: "[]",
                        object : TypeToken<List<Channel>>() {}.type,
                    )
                val updated = current.toMutableList()
                if (updated.none { it.id == channel.id }) {
                    updated.add(channel)
                    prefs[SUBSCRIPTIONS] = gson.toJson(updated)
                }
            }
        }

        suspend fun removeSubscription(channelId: String) {
            context.dataStore.edit { prefs ->
                val current: List<Channel> =
                    gson.fromJson(
                        prefs[SUBSCRIPTIONS] ?: "[]",
                        object : TypeToken<List<Channel>>() {}.type,
                    )
                val updated = current.filter { it.id != channelId }
                prefs[SUBSCRIPTIONS] = gson.toJson(updated)
            }
        }

        // Watch History
        val watchHistory: Flow<List<Video>> =
            context.dataStore.data.map { prefs ->
                val json = prefs[WATCH_HISTORY] ?: "[]"
                gson.fromJson(json, object : TypeToken<List<Video>>() {}.type)
            }

        suspend fun addToWatchHistory(video: Video) {
            if (PlayerPreferences(context).isDeepFlowCurrentlyActive()) return

            context.dataStore.edit { prefs ->
                val current: List<Video> =
                    gson.fromJson(
                        prefs[WATCH_HISTORY] ?: "[]",
                        object : TypeToken<List<Video>>() {}.type,
                    )
                val updated = current.toMutableList()
                updated.removeAll { it.id == video.id }
                updated.add(0, video)
                if (updated.size > 500) {
                    updated.removeAt(updated.size - 1)
                }
                prefs[WATCH_HISTORY] = gson.toJson(updated)
            }
        }

        suspend fun clearWatchHistory() {
            context.dataStore.edit { prefs ->
                prefs[WATCH_HISTORY] = "[]"
            }
        }

        // Liked Videos
        val likedVideos: Flow<List<Video>> =
            context.dataStore.data.map { prefs ->
                val json = prefs[LIKED_VIDEOS] ?: "[]"
                gson.fromJson(json, object : TypeToken<List<Video>>() {}.type)
            }

        suspend fun toggleLike(video: Video) {
            context.dataStore.edit { prefs ->
                val current: List<Video> =
                    gson.fromJson(
                        prefs[LIKED_VIDEOS] ?: "[]",
                        object : TypeToken<List<Video>>() {}.type,
                    )
                val updated = current.toMutableList()
                if (updated.any { it.id == video.id }) {
                    updated.removeAll { it.id == video.id }
                } else {
                    updated.add(0, video)
                }
                prefs[LIKED_VIDEOS] = gson.toJson(updated)
            }
        }

        // Playlists
        val playlists: Flow<List<Playlist>> =
            context.dataStore.data.map { prefs ->
                val json = prefs[PLAYLISTS] ?: "[]"
                gson.fromJson(json, object : TypeToken<List<Playlist>>() {}.type)
            }

        suspend fun createPlaylist(name: String): Playlist {
            val newPlaylist =
                Playlist(
                    id = "local_${System.currentTimeMillis()}",
                    name = name,
                    thumbnailUrl = "",
                    videoCount = 0,
                    isLocal = true,
                )
            context.dataStore.edit { prefs ->
                val current: List<Playlist> =
                    gson.fromJson(
                        prefs[PLAYLISTS] ?: "[]",
                        object : TypeToken<List<Playlist>>() {}.type,
                    )
                val updated = current.toMutableList()
                updated.add(newPlaylist)
                prefs[PLAYLISTS] = gson.toJson(updated)
            }
            return newPlaylist
        }

        suspend fun addVideoToPlaylist(
            playlistId: String,
            video: Video,
        ) {
            context.dataStore.edit { prefs ->
                val current: List<Playlist> =
                    gson.fromJson(
                        prefs[PLAYLISTS] ?: "[]",
                        object : TypeToken<List<Playlist>>() {}.type,
                    )
                val updated =
                    current.map { playlist ->
                        if (playlist.id == playlistId) {
                            val videos = playlist.videos.toMutableList()
                            if (videos.none { it.id == video.id }) {
                                videos.add(video)
                            }
                            playlist.copy(
                                videos = videos,
                                videoCount = videos.size,
                                thumbnailUrl = videos.firstOrNull()?.thumbnailUrl ?: "",
                            )
                        } else {
                            playlist
                        }
                    }
                prefs[PLAYLISTS] = gson.toJson(updated)
            }
        }

        // Search History
        val searchHistory: Flow<List<String>> =
            context.dataStore.data.map { prefs ->
                prefs[SEARCH_HISTORY]?.toList() ?: emptyList()
            }

        suspend fun addSearchQuery(query: String) {
            context.dataStore.edit { prefs ->
                val current = prefs[SEARCH_HISTORY]?.toMutableSet() ?: mutableSetOf()
                current.add(query)
                if (current.size > 20) {
                    current.remove(current.first())
                }
                prefs[SEARCH_HISTORY] = current
            }
        }

        suspend fun clearSearchHistory() {
            context.dataStore.edit { prefs ->
                prefs[SEARCH_HISTORY] = emptySet()
            }
        }

        // Settings
        val trendingRegion: Flow<String> =
            context.dataStore.data.map { prefs ->
                prefs[TRENDING_REGION] ?: "US"
            }

        suspend fun setTrendingRegion(region: String) {
            context.dataStore.edit { prefs ->
                prefs[TRENDING_REGION] = region
            }
        }

        val bedtimeReminder: Flow<Boolean> =
            context.dataStore.data.map { prefs ->
                prefs[BEDTIME_REMINDER] ?: false
            }

        val breakReminder: Flow<Boolean> =
            context.dataStore.data.map { prefs ->
                prefs[BREAK_REMINDER] ?: false
            }

        suspend fun setBedtimeReminder(enabled: Boolean) {
            context.dataStore.edit { prefs ->
                prefs[BEDTIME_REMINDER] = enabled
            }
        }

        val bedtimeStartHour: Flow<Int> = context.dataStore.data.map { prefs -> prefs[BEDTIME_START_HOUR] ?: 23 } // Default 11 PM
        val bedtimeStartMinute: Flow<Int> = context.dataStore.data.map { prefs -> prefs[BEDTIME_START_MINUTE] ?: 0 }
        val bedtimeEndHour: Flow<Int> = context.dataStore.data.map { prefs -> prefs[BEDTIME_END_HOUR] ?: 7 } // Default 7 AM
        val bedtimeEndMinute: Flow<Int> = context.dataStore.data.map { prefs -> prefs[BEDTIME_END_MINUTE] ?: 0 }

        suspend fun setBedtimeSchedule(
            startHour: Int,
            startMinute: Int,
            endHour: Int,
            endMinute: Int,
        ) {
            context.dataStore.edit { prefs ->
                prefs[BEDTIME_START_HOUR] = startHour
                prefs[BEDTIME_START_MINUTE] = startMinute
                prefs[BEDTIME_END_HOUR] = endHour
                prefs[BEDTIME_END_MINUTE] = endMinute
            }
        }

        suspend fun setBreakReminder(enabled: Boolean) {
            context.dataStore.edit { prefs ->
                prefs[BREAK_REMINDER] = enabled
            }
        }

        val breakFrequency: Flow<Int> = context.dataStore.data.map { prefs -> prefs[BREAK_FREQUENCY] ?: 30 } // Default 30 min

        suspend fun setBreakFrequency(minutes: Int) {
            context.dataStore.edit { prefs ->
                prefs[BREAK_FREQUENCY] = minutes
            }
        }

        suspend fun getExportData(): SettingsBackup {
            val prefs = context.dataStore.data.first()
            return settingsBackupOf(
                prefs
                    .asMap()
                    .mapKeys { (key, _) -> key.name }
                    .filterKeys { it in BACKED_UP_NAMES },
            )
        }

        suspend fun restoreData(backup: SettingsBackup) {
            context.dataStore.edit { prefs ->
                prefs.putAll(backup.filterNames { it in BACKED_UP_NAMES && it !in ThemeRestoreNames })
            }
        }

        val autoBackupLastRun: Flow<Long> =
            context.devicePreferencesDataStore.data.map { prefs ->
                prefs[AUTO_BACKUP_LAST_RUN] ?: 0L
            }

        suspend fun setAutoBackupLastRun(timestamp: Long) {
            context.devicePreferencesDataStore.edit { prefs ->
                prefs[AUTO_BACKUP_LAST_RUN] = timestamp
            }
        }
    }

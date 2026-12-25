package com.mochyy.mochymusic.backup

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lagradost.cloudstream3.utils.BackupUtils
import kotlinx.serialization.json.Json
import com.mochyy.mochymusic.constants.AccountChannelHandleKey
import com.mochyy.mochymusic.constants.AccountEmailKey
import com.mochyy.mochymusic.constants.AccountNameKey
import com.mochyy.mochymusic.constants.AuthUserKey
import com.mochyy.mochymusic.constants.DataSyncIdKey
import com.mochyy.mochymusic.constants.InnerTubeCookieKey
import com.mochyy.mochymusic.constants.PageIdKey
import com.mochyy.mochymusic.constants.VisitorDataKey
import com.mochyy.mochymusic.constants.YtAccountIsPremiumKey
import com.mochyy.mochymusic.utils.SecretPreferences
import com.mochyy.mochymusic.utils.SecretVault
import com.mochyy.mochymusic.viewmodels.BackupRestoreViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossPackageRestoreTest {
    @After
    fun tearDown() {
        SecretVault.useTestKey(null)
    }

    @Test
    fun `unseal clears unreadable YouTube session from old package backup while keeping normal settings`() {
        val oldAppKey = ByteArray(32) { (it + 1).toByte() }
        val newAppKey = ByteArray(32) { (it + 99).toByte() }
        val themePrefKey = stringPreferencesKey("app_theme_mode")
        val videoToggleKey = booleanPreferencesKey("use_yt_in_videos")

        SecretVault.useTestKey(oldAppKey)
        val plainPrefs = mutablePreferencesOf(
            InnerTubeCookieKey to "SAPISID=old_package_cookie_value",
            VisitorDataKey to "OLD_VISITOR_DATA",
            DataSyncIdKey to "SYNC_123",
            AuthUserKey to "0",
            PageIdKey to "PAGE_99",
            AccountNameKey to "Old Account",
            AccountEmailKey to "old@example.com",
            AccountChannelHandleKey to "@oldhandle",
            YtAccountIsPremiumKey to true,
            themePrefKey to "dark",
            videoToggleKey to true,
        ).toPreferences()
        val storedFromOldBackup = SecretPreferences.seal(plainPrefs, mutablePreferencesOf().toPreferences())

        // Restored into com.dezzy.app which has a distinct keystore/vault key
        SecretVault.useTestKey(newAppKey)
        val restored = SecretPreferences.unseal(storedFromOldBackup)

        assertNull(restored[InnerTubeCookieKey])
        assertNull(restored[VisitorDataKey])
        assertNull(restored[DataSyncIdKey])
        assertNull(restored[AuthUserKey])
        assertNull(restored[PageIdKey])
        assertNull(restored[AccountNameKey])
        assertNull(restored[AccountEmailKey])
        assertNull(restored[AccountChannelHandleKey])
        assertNull(restored[YtAccountIsPremiumKey])
        assertEquals("dark", restored[themePrefKey])
        assertEquals(true, restored[videoToggleKey])
    }

    @Test
    fun `movies backup json preserves history, resume watching, favorites and repositories`() {
        val backup = BackupUtils.BackupFile(
            datastore = BackupUtils.BackupVars(
                bool = mapOf("pin_home" to true),
                int = mapOf("result_watch_state/101" to 1),
                string = mapOf(
                    "result_resume_watching_2/101" to "{\"episode\":3}",
                    "PLUGINS_REPOS" to "[{\"name\":\"Repo\",\"url\":\"https://example.com/repo.json\"}]",
                ),
                float = emptyMap(),
                long = mapOf("result_favorites_state_data/101" to 123456L),
                stringSet = emptyMap(),
            ),
            settings = BackupUtils.BackupVars(
                bool = mapOf("allow_torrents" to true),
                int = mapOf("video_enhance_mode" to 2),
                string = emptyMap(),
                float = emptyMap(),
                long = emptyMap(),
                stringSet = emptyMap(),
            ),
        )

        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        val serialized = json.encodeToString(BackupUtils.BackupFile.serializer(), backup)
        val parsed = json.decodeFromString(BackupUtils.BackupFile.serializer(), serialized)

        assertEquals(1, parsed.datastore.int?.get("result_watch_state/101"))
        assertEquals("{\"episode\":3}", parsed.datastore.string?.get("result_resume_watching_2/101"))
        assertEquals(123456L, parsed.datastore.long?.get("result_favorites_state_data/101"))
        assertTrue(parsed.datastore.string?.get("PLUGINS_REPOS")?.contains("Repo") == true)
        assertEquals(2, parsed.settings.int?.get("video_enhance_mode"))
        assertFalse(BackupRestoreViewModel.MOVIES_BACKUP_ENTRY == BackupRestoreViewModel.SETTINGS_FILENAME)
    }
}

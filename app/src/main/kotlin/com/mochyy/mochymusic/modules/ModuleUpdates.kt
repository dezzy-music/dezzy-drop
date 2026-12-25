// where each module was added from on the web, and whether a newer copy waits there; looked at now and then so github's limits are never hit

package com.mochyy.mochymusic.modules

import android.content.SharedPreferences
import androidx.core.content.edit
import com.mochyy.mochymusic.modules.security.ModuleNetworkAccess
import com.mochyy.mochymusic.modules.security.ModuleUrlGuard
import com.mochyy.mochymusic.modules.web.WebModuleManifest
import com.mochyy.mochymusic.modules.web.WebModule
import okhttp3.OkHttpClient
import org.json.JSONObject
import java.security.MessageDigest

/** where mochy can look for a newer copy of a module */
sealed interface ModuleSource {
    /** a github project's release zip, with the tag and file stamp it was added at */
    data class GitHub(val owner: String, val repo: String, val tag: String, val stamp: String) : ModuleSource

    /** a service's manifest.json, with a fingerprint of the one that was added; [file] is the exact json link when it wasn't called manifest.json */
    data class Link(val base: String, val fingerprint: String, val file: String? = null) : ModuleSource

    /** what to check again to get the newer copy */
    val link: String
        get() = when (this) {
            is GitHub -> "https://github.com/$owner/$repo"
            is Link -> file ?: base
        }

    /** where it comes from, the way the module's page shows it */
    val label: String
        get() = when (this) {
            is GitHub -> "github.com/$owner/$repo"
            is Link -> base.substringAfter("://")
        }
}

/** a newer copy waiting: its tag or version, null when the author changed it without saying which */
data class ModuleUpdate(val version: String?)

internal class ModuleUpdates(
    private val prefs: SharedPreferences,
    private val client: OkHttpClient,
    // the client allowed as far as a module reaches: the lan, tailscale or a server on this phone
    private val clientFor: (ModuleUrlGuard.Reach) -> OkHttpClient,
) {

    fun source(id: String): ModuleSource? {
        val o = prefs.getString(SourceKey + id, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        return when (o.optString("kind")) {
            "github" -> ModuleSource.GitHub(o.optString("owner"), o.optString("repo"), o.optString("tag"), o.optString("stamp"))
            "link" -> ModuleSource.Link(o.optString("base"), o.optString("fingerprint"), o.optString("file").ifBlank { null })
            else -> null
        }
    }

    fun update(id: String): ModuleUpdate? {
        val o = prefs.getString(UpdateKey + id, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return null
        return ModuleUpdate(o.optString("version").takeIf { it.isNotBlank() })
    }

    fun checkedAt(id: String): Long? = prefs.getLong(CheckedKey + id, 0L).takeIf { it > 0L }

    /** what a module was just added or updated from; a zip from the phone has no source and stops being checked */
    fun installed(id: String, source: ModuleSource?) {
        prefs.edit {
            if (source == null) remove(SourceKey + id) else putString(SourceKey + id, toJson(source).toString())
            remove(PermissionsKey + id)
            remove(UpdateKey + id)
            putLong(CheckedKey + id, System.currentTimeMillis())
        }
    }

    fun forget(id: String) {
        prefs.edit {
            remove(SourceKey + id)
            remove(UpdateKey + id)
            remove(CheckedKey + id)
            remove(PermissionsKey + id)
        }
    }

    /** asks the module's source whether it changed; [force] skips the wait between checks. blocking, so off the main thread */
    fun savedPermissions(id: String): ModulePermissions? = when (val flags = prefs.getInt(PermissionsKey + id, -1)) {
        -1 -> null
        else -> ModulePermissions(flags and 1 != 0, flags and 2 != 0)
    }

    fun check(id: String, installedVersion: String, force: Boolean, preferDebug: Boolean, web: WebModule?) {
        if (web?.canRequest() == false) return
        val source = source(id) ?: return
        if (web != null && !web.canRequest((source as? ModuleSource.Link)?.let { it.file ?: it.base } ?: web.base)) return
        val now = System.currentTimeMillis()
        if (!force && now - (checkedAt(id) ?: 0L) < CheckEveryMs) return
        // written first, so a source that's down or a rate limit isn't asked again on every visit
        prefs.edit { putLong(CheckedKey + id, now) }
        val found = when (source) {
            is ModuleSource.GitHub -> newerRelease(source, preferDebug) ?: return
            is ModuleSource.Link -> newerManifest(id, source, installedVersion, web) ?: return
        }
        prefs.edit {
            val update = found.getOrNull()
            if (update == null) remove(UpdateKey + id) else putString(UpdateKey + id, JSONObject().put("version", update.version.orEmpty()).toString())
        }
    }

    // a result of null means the source couldn't be read, so whatever was known before stays
    private fun newerRelease(source: ModuleSource.GitHub, preferDebug: Boolean): Result<ModuleUpdate?>? {
        val link = GitHubReleases.Link(source.owner, source.repo, tag = null)
        val release = (GitHubReleases.release(client, link, preferDebug) as? GitHubReleases.Found.Newest)?.release ?: return null
        val changed = release.tag != source.tag || release.stamp != source.stamp
        return Result.success(if (changed) ModuleUpdate(release.tag) else null)
    }

    private fun newerManifest(id: String, source: ModuleSource.Link, installedVersion: String, web: WebModule?): Result<ModuleUpdate?>? {
        // a module living on the home network, tailscale or this phone is checked through the client allowed to reach it
        val reach = ModuleNetworkAccess.reachOf(id)
        val through = clientFor(reach)
        val text = runCatching {
            ModuleUrlGuard.fetchCappedText(
                through, source.file ?: "${source.base}/manifest.json", 256 * 1024, reach,
                allow = { web?.canRequest(it) != false }, onResponse = { url, response -> web?.requests?.observe(url, response) },
            )
        }.getOrNull() ?: return null
        val manifest = WebModuleManifest.parse(text) ?: return null
        if (web != null) {
            if (WebModuleManifest.idFor(web.base, manifest) != id || this.source(id) != source) return null
            val permissions = ModulePermissions.from(manifest)
            val flags = (if (permissions.allowDownloads) 1 else 0) + (if (permissions.checkValidLossless) 2 else 0)
            prefs.edit { putInt(PermissionsKey + id, flags) }
            web.access.current = permissions
        }
        if (fingerprint(text) == source.fingerprint) return Result.success(null)
        return Result.success(ModuleUpdate(manifest.version.takeIf { it.isNotBlank() && it != installedVersion }))
    }

    private fun toJson(source: ModuleSource): JSONObject = when (source) {
        is ModuleSource.GitHub -> JSONObject().put("kind", "github").put("owner", source.owner).put("repo", source.repo)
            .put("tag", source.tag).put("stamp", source.stamp)
        is ModuleSource.Link -> JSONObject().put("kind", "link").put("base", source.base).put("fingerprint", source.fingerprint).apply { source.file?.let { put("file", it) } }
    }

    companion object {
        private const val SourceKey = "source_"
        private const val UpdateKey = "update_"
        private const val CheckedKey = "update_checked_"
        private const val PermissionsKey = "web_permissions_"
        // github lets an app without a key ask 60 times an hour, so each module is looked at a few times a day at most
        private const val CheckEveryMs = 6L * 60 * 60 * 1000

        /** a short hash of a manifest's text, so any change to it counts, even one that forgot to bump the version */
        fun fingerprint(text: String): String =
            MessageDigest.getInstance("SHA-1").digest(text.trim().toByteArray()).take(10).joinToString("") { "%02x".format(it) }
    }
}

package com.mochyy.mochymusic.video.vault

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mochyy.mochymusic.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** What asking to remove an original file led to. */
internal sealed interface OriginalRemoval {
    data object Done : OriginalRemoval

    /** The system asks the viewer first; the answer comes back to an activity result launcher. */
    data class NeedsConsent(val request: IntentSender) : OriginalRemoval

    data object Failed : OriginalRemoval
}

internal object VaultOriginals {
    /**
     * Removes the original of a video that is already safe in the vault. Files the app made itself go
     * without a prompt. Others need the system dialog: createDeleteRequest on Android 11+, the
     * RecoverableSecurityException prompt on Android 10, a plain delete before that.
     */
    suspend fun remove(context: Context, uri: Uri): OriginalRemoval = withContext(Dispatchers.IO) {
        if (uri.scheme == "file") {
            return@withContext if (File(requireNotNull(uri.path)).let { !it.exists() || it.delete() }) {
                OriginalRemoval.Done
            } else OriginalRemoval.Failed
        }
        val resolver = context.contentResolver
        try {
            if (resolver.delete(uri, null, null) > 0) OriginalRemoval.Done else OriginalRemoval.Failed
        } catch (error: SecurityException) {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    OriginalRemoval.NeedsConsent(MediaStore.createDeleteRequest(resolver, listOf(uri)).intentSender)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && error is RecoverableSecurityException ->
                    OriginalRemoval.NeedsConsent(error.userAction.actionIntent.intentSender)
                else -> OriginalRemoval.Failed
            }
        } catch (_: Exception) {
            OriginalRemoval.Failed
        }
    }
}

/**
 * Safe move into the vault: encrypt, check the encrypted copy reads back (importVideo does that
 * block by block), and only then remove the original. If anything fails the original stays.
 * Returns a function to call for each video; [onMessage] gets a short result text.
 */
@Composable
internal fun rememberVaultMove(onMessage: (String) -> Unit): (Uri, String, String, Long) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val message by rememberUpdatedState(onMessage)
    var waiting by remember { mutableStateOf<Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val uri = waiting
        waiting = null
        if (uri == null || result.resultCode != Activity.RESULT_OK) {
            message(context.getString(R.string.vault_moved_original_kept))
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            // Android 11+ deleted it inside the dialog; Android 10 only granted access, so delete again now.
            val done = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R || VaultOriginals.remove(context, uri) == OriginalRemoval.Done
            message(context.getString(if (done) R.string.vault_moved else R.string.vault_moved_original_kept))
        }
    }
    return { uri, title, mime, duration ->
        scope.launch {
            try {
                VideoVault.importVideo(context, uri, title, mime, duration)
                when (val removal = VaultOriginals.remove(context, uri)) {
                    OriginalRemoval.Done -> message(context.getString(R.string.vault_moved))
                    is OriginalRemoval.NeedsConsent -> {
                        waiting = uri
                        launcher.launch(IntentSenderRequest.Builder(removal.request).build())
                    }
                    OriginalRemoval.Failed -> message(context.getString(R.string.vault_moved_original_kept))
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message(context.getString(R.string.vault_move_failed))
            }
        }
    }
}

/** The Videos download setting "Guardar descargas directo en la bóveda" (off by default). */
@Composable
internal fun VaultSaveDownloadsToggle() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(VideoVault.savesDownloads(context)) }
    androidx.compose.material3.ListItem(
        headlineContent = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.vault_save_downloads_title)) },
        supportingContent = { androidx.compose.material3.Text(androidx.compose.ui.res.stringResource(R.string.vault_save_downloads_body)) },
        trailingContent = {
            androidx.compose.material3.Switch(checked = enabled, onCheckedChange = {
                enabled = it
                VideoVault.setSavesDownloads(context, it)
            })
        },
    )
}

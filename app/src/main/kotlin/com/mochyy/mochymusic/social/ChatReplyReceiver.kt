// ChatReplyReceiver.kt: the quick-reply box of a chat notification. Sends the typed text to that person.

package com.mochyy.mochymusic.social

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.mochyy.mochymusic.di.SocialEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class ChatReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!SocialFeatures.Enabled || intent.action != ChatNotifier.ActionReply) return
        val peer = intent.getStringExtra(ChatNotifier.ExtraPeer)?.takeIf { it.length == 64 } ?: return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ChatNotifier.KeyReply)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val app = context.applicationContext
        val pending = goAsync()
        val social = EntryPointAccessors.fromApplication(app, SocialEntryPoint::class.java).social()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                // a broadcast gets about ten seconds; if the network is slower the message stays "not sent" in the chat
                withTimeoutOrNull(8_000) {
                    social.sendChat(peer, text)
                    social.markChatRead(peer)
                }
            } finally {
                ChatNotifier.clear(app, peer)
                pending.finish()
            }
        }
    }
}

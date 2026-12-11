/*
 * Dezzy Project (C) 2026, brought into Mochy from OpenTune (Dezzy Music).
 * Licensed under GPL-3.0 | See git history for contributors
 */

// ChatSyncWorker.kt: checks the private inbox every ~15 minutes with the app closed, so new messages arrive as notices.
// With the app open the inbox is live; this only makes sure nothing was missed (repeated messages are dropped by id).

package com.mochyy.mochymusic.social

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mochyy.mochymusic.di.SocialEntryPoint
import dagger.hilt.android.EntryPointAccessors
import java.util.concurrent.TimeUnit

class ChatSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!SocialFeatures.Enabled) return Result.success()
        val social = EntryPointAccessors.fromApplication(applicationContext, SocialEntryPoint::class.java).social()
        social.syncInboxInBackground()
        // likes and comments on my posts ride on the same check (no second worker)
        runCatching { EntryPointAccessors.fromApplication(applicationContext, SocialEntryPoint::class.java).feed().syncInBackground() }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "social_chat_sync"

        fun schedule(context: Context) {
            if (!SocialFeatures.Enabled) return
            val request = PeriodicWorkRequestBuilder<ChatSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}

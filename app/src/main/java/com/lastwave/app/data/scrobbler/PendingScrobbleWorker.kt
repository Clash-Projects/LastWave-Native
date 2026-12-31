package com.lastwave.app.data.scrobbler

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/** Uploads waiting listens once the network or the service is back, even with the app closed. */
class PendingScrobbleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun extraScrobblers(): ExtraScrobblers
    }

    override suspend fun doWork(): Result {
        val scrobblers = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).extraScrobblers()
        return if (scrobblers.flushAll()) Result.success() else Result.retry()
    }

    companion object {
        /** KEEP leaves a running backoff alone. A new song or opening the app also uploads, without waiting for it. */
        fun schedule(context: Context) {
            val request = OneTimeWorkRequestBuilder<PendingScrobbleWorker>()
                .setInitialDelay(30, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("pending_scrobbles", ExistingWorkPolicy.KEEP, request)
        }
    }
}

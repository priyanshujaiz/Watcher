package com.priyanshu.trivio.core.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.priyanshu.trivio.data.repository.OpenSourceRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit

/**
 * Every 15 minutes (Android's minimum for background work) asks the server for new issues in the
 * followed organisations and posts a notification for each new one.
 */
class IssueCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Deps {
        fun openSource(): OpenSourceRepository
    }

    override suspend fun doWork(): Result {
        val repo = EntryPointAccessors.fromApplication(applicationContext, Deps::class.java).openSource()
        return repo.check().fold(
            onSuccess = { IssueNotifier.notify(applicationContext, it); Result.success() },
            onFailure = { Result.retry() },   // e.g. the laptop's backend isn't reachable right now
        )
    }

    companion object {
        private const val NAME = "open-source-issue-check"
        private const val SOON = "open-source-issue-check-soon"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every 15 minutes, plus one check shortly after the app opens (periodic work waits a full period first). */
        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            val periodic = PeriodicWorkRequestBuilder<IssueCheckWorker>(15, TimeUnit.MINUTES).setConstraints(online).build()
            wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, periodic)
            val soon = OneTimeWorkRequestBuilder<IssueCheckWorker>().setInitialDelay(20, TimeUnit.SECONDS)
                .setConstraints(online).build()
            wm.enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, soon)
        }
    }
}

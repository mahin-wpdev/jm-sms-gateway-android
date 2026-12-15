package com.jmbroadband.smsgateway

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object GitHubUpdateScheduler {
    fun start(context: Context) {
        val app = context.applicationContext
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val periodic = PeriodicWorkRequestBuilder<GitHubUpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            "jm-github-update-periodic", ExistingPeriodicWorkPolicy.KEEP, periodic
        )
        val now = OneTimeWorkRequestBuilder<GitHubUpdateWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(app).enqueueUniqueWork(
            "jm-github-update-check-now", ExistingWorkPolicy.KEEP, now
        )
    }
}

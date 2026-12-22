package com.jmbroadband.smsgateway

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object GitHubUpdateScheduler {
    fun start(context: Context) {
        val app = context.applicationContext
        if (!GatewayConfig.get(app).autoUpdatesEnabled) {
            WorkManager.getInstance(app).cancelUniqueWork("jm-github-update-periodic")
            return
        }
        val unmetered = Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()
        val periodic = PeriodicWorkRequestBuilder<GitHubUpdateWorker>(12, TimeUnit.HOURS)
            .setConstraints(unmetered).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(
            "jm-github-update-periodic", ExistingPeriodicWorkPolicy.KEEP, periodic
        )
    }

    fun checkNow(context: Context, allowMetered: Boolean) {
        val app = context.applicationContext
        val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        val request = OneTimeWorkRequestBuilder<GitHubUpdateWorker>()
            .setInputData(workDataOf("manual" to true, "allow_metered" to allowMetered))
            .setConstraints(connected).build()
        WorkManager.getInstance(app).enqueueUniqueWork(
            "jm-github-update-check-now", ExistingWorkPolicy.REPLACE, request
        )
    }
}

package com.jmbroadband.smsgateway

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object GatewaySyncScheduler {
    // Keep heartbeat work separate from event-triggered syncs. Replacing an immediate
    // sync must never cancel the delayed heartbeat that keeps the device online.
    private const val LEGACY_UNIQUE_SYNC_WORK = "jm-sms-sync"
    private const val UNIQUE_HEARTBEAT_WORK = "jm-sms-heartbeat"
    private const val UNIQUE_IMMEDIATE_WORK = "jm-sms-sync-now"

    fun start(context: Context) {
        val retention = PeriodicWorkRequestBuilder<IncomingRetentionWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            IncomingRetentionWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            retention
        )

        val workManager = WorkManager.getInstance(context)
        // Remove the old shared queue left by app versions where immediate sync
        // replaced the heartbeat chain.
        workManager.cancelUniqueWork(LEGACY_UNIQUE_SYNC_WORK)

        val request = heartbeatRequest(delayMinutes = 0)
        // BootReceiver and MainActivity can both call start(). KEEP prevents the
        // second caller from cancelling an in-flight heartbeat and repeating handshake.
        workManager.enqueueUniqueWork(
            UNIQUE_HEARTBEAT_WORK,
            ExistingWorkPolicy.KEEP,
            request
        )
        enqueueNow(context)
    }

    fun enqueue(context: Context, minutes: Int = GatewayConfig.get(context).heartbeatMinutes) {
        val request = heartbeatRequest(delayMinutes = minutes.coerceIn(1, 1440))
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_HEARTBEAT_WORK,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun enqueueNext(context: Context, minutes: Int = GatewayConfig.get(context).heartbeatMinutes) =
        enqueue(context, minutes)

    /** Queue an event-driven sync without touching the independent heartbeat chain. */
    fun enqueueNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<GatewaySyncWorker>()
            .setConstraints(networkConstraints())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    private fun heartbeatRequest(delayMinutes: Int): androidx.work.OneTimeWorkRequest {
        val data = Data.Builder().putBoolean("heartbeat", true).build()
        val builder = OneTimeWorkRequestBuilder<GatewaySyncWorker>()
            .setInputData(data)
            .setConstraints(networkConstraints())
        if (delayMinutes > 0) builder.setInitialDelay(delayMinutes.toLong(), TimeUnit.MINUTES)
        return builder.build()
    }

    private fun networkConstraints(): Constraints =
        Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
}

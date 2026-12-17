package com.jmbroadband.smsgateway

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class IncomingRetentionWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        GatewayStore(applicationContext).use {
            it.deleteUploadedIncomingOlderThan(System.currentTimeMillis() - RETENTION_MS)
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "jm-sms-incoming-retention"
        const val RETENTION_DAYS = 30L
        const val RETENTION_MS = RETENTION_DAYS * 24L * 60L * 60L * 1000L
    }
}

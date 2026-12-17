package com.jmbroadband.smsgateway

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class IncomingSmsWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val sender = inputData.getString(KEY_SENDER) ?: return Result.failure()
        val body = inputData.getString(KEY_BODY) ?: return Result.failure()
        val receivedAt = inputData.getLong(KEY_RECEIVED_AT, 0L)
        if (receivedAt <= 0L || !GatewayConfig.get(applicationContext).isSenderAllowed(sender)) {
            return Result.success()
        }
        GatewayStore(applicationContext).use { it.saveIncoming(sender, body, receivedAt) }
        GatewaySyncScheduler.enqueueNow(applicationContext)
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "jm-sms-incoming-save"
        const val KEY_SENDER = "sender"
        const val KEY_BODY = "body"
        const val KEY_RECEIVED_AT = "received_at"
    }
}

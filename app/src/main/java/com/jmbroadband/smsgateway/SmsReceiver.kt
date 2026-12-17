package com.jmbroadband.smsgateway

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isEmpty()) return

        val sender = parts.first().originatingAddress ?: return
        val config = GatewayConfig.get(context)
        if (!config.isSenderAllowed(sender)) return

        val body = parts.joinToString("") { it.messageBody ?: "" }
        val receivedAt = parts.minOf { it.timestampMillis }
        val data = Data.Builder()
            .putString(IncomingSmsWorker.KEY_SENDER, sender)
            .putString(IncomingSmsWorker.KEY_BODY, body)
            .putLong(IncomingSmsWorker.KEY_RECEIVED_AT, receivedAt)
            .build()
        val request = OneTimeWorkRequestBuilder<IncomingSmsWorker>().setInputData(data).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            IncomingSmsWorker.UNIQUE_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}

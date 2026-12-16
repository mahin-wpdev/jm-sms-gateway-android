package com.jmbroadband.smsgateway
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
class SmsReceiver: BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action!=Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts=Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if(parts.isNotEmpty()) {
            val sender=parts.first().originatingAddress ?: "unknown"
            val body=parts.joinToString("") { it.messageBody ?: "" }
            val received=parts.minOf { it.timestampMillis }
            GatewayStore(context).use { it.saveIncoming(sender,body,received) }
        }
        GatewaySyncScheduler.enqueueNow(context)
    }
}

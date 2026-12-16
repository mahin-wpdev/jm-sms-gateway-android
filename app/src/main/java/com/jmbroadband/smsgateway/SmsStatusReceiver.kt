package com.jmbroadband.smsgateway
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
class SmsStatusReceiver: BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        val id=intent.getStringExtra("message_id") ?: return
        val index=intent.getIntExtra("part_index",0)
        GatewayStore(context).use { it.recordPart(id,index,resultCode==Activity.RESULT_OK) }
        GatewaySyncScheduler.enqueueNow(context)
    }
}

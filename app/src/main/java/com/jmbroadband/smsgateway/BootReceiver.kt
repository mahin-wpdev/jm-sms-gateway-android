package com.jmbroadband.smsgateway
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
class BootReceiver: BroadcastReceiver() {
    override fun onReceive(context:Context,intent:Intent) {
        if(intent.action==Intent.ACTION_BOOT_COMPLETED || intent.action==Intent.ACTION_MY_PACKAGE_REPLACED) {
            GatewaySyncScheduler.start(context.applicationContext)
            GitHubUpdateScheduler.start(context.applicationContext)
        }
    }
}

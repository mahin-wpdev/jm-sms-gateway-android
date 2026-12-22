package com.jmbroadband.smsgateway

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("message_id") ?: return
        val index = intent.getIntExtra("part_index", -1)
        if (index < 0) return
        val data = Data.Builder()
            .putString(SmsStatusWorker.KEY_MESSAGE_ID, id)
            .putInt(SmsStatusWorker.KEY_PART_INDEX, index)
            .putBoolean(SmsStatusWorker.KEY_SUCCESS, resultCode == Activity.RESULT_OK)
            .putInt(SmsStatusWorker.KEY_RESULT_CODE, resultCode)
            .build()
        val request = OneTimeWorkRequestBuilder<SmsStatusWorker>().setInputData(data).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            SmsStatusWorker.UNIQUE_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }
}

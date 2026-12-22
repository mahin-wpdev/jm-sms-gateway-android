package com.jmbroadband.smsgateway

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

class SmsStatusWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val id = inputData.getString(KEY_MESSAGE_ID) ?: return Result.failure()
        val part = inputData.getInt(KEY_PART_INDEX, -1)
        if (part < 0) return Result.failure()
        val success = inputData.getBoolean(KEY_SUCCESS, false)
        val resultCode = inputData.getInt(KEY_RESULT_CODE, if (success) -1 else 1)
        GatewayStore(applicationContext).use { it.recordPart(id, part, success, resultCode) }
        GatewaySyncScheduler.enqueueNow(applicationContext)
        return Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "jm-sms-status-callbacks"
        const val KEY_MESSAGE_ID = "message_id"
        const val KEY_PART_INDEX = "part_index"
        const val KEY_SUCCESS = "success"
        const val KEY_RESULT_CODE = "result_code"
    }
}

package com.jmbroadband.smsgateway
import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit
object GatewaySyncScheduler {
 fun start(c:Context){enqueueNow(c);enqueue(c,GatewayConfig(c).heartbeatMinutes)}
 fun enqueue(c:Context,minutes:Int=GatewayConfig(c).heartbeatMinutes){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val data=Data.Builder().putBoolean("heartbeat",true).build()
  val req=OneTimeWorkRequestBuilder<GatewaySyncWorker>().setInputData(data).setConstraints(constraints).setInitialDelay(minutes.coerceIn(1,1440).toLong(),TimeUnit.MINUTES).build()
  WorkManager.getInstance(c).enqueueUniqueWork("jm-sms-heartbeat",ExistingWorkPolicy.REPLACE,req)
 }
 fun enqueueNext(c:Context,minutes:Int=GatewayConfig(c).heartbeatMinutes){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val data=Data.Builder().putBoolean("heartbeat",true).build()
  val req=OneTimeWorkRequestBuilder<GatewaySyncWorker>().setInputData(data).setConstraints(constraints).setInitialDelay(minutes.coerceIn(1,1440).toLong(),TimeUnit.MINUTES).build()
  // Append after the currently running heartbeat; REPLACE here cancels the worker that schedules itself.
  WorkManager.getInstance(c).enqueueUniqueWork("jm-sms-heartbeat",ExistingWorkPolicy.APPEND_OR_REPLACE,req)
 }
 fun enqueueNow(c:Context){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val req=OneTimeWorkRequestBuilder<GatewaySyncWorker>().setConstraints(constraints).build()
  WorkManager.getInstance(c).enqueueUniqueWork("jm-sms-sync-now",ExistingWorkPolicy.KEEP,req)
 }
}

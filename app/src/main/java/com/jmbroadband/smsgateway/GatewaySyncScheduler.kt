package com.jmbroadband.smsgateway
import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit
object GatewaySyncScheduler {
 private const val UNIQUE_SYNC_WORK = "jm-sms-sync"
 fun start(c:Context){
  val retention=PeriodicWorkRequestBuilder<IncomingRetentionWorker>(1,TimeUnit.DAYS).build()
  WorkManager.getInstance(c).enqueueUniquePeriodicWork(IncomingRetentionWorker.UNIQUE_NAME,ExistingPeriodicWorkPolicy.KEEP,retention)
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val data=Data.Builder().putBoolean("heartbeat",true).build()
  val req=OneTimeWorkRequestBuilder<GatewaySyncWorker>().setInputData(data).setConstraints(constraints).build()
  WorkManager.getInstance(c).enqueueUniqueWork(UNIQUE_SYNC_WORK,ExistingWorkPolicy.APPEND_OR_REPLACE,req)
 }
 fun enqueue(c:Context,minutes:Int=GatewayConfig.get(c).heartbeatMinutes){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val data=Data.Builder().putBoolean("heartbeat",true).build()
  val req=OneTimeWorkRequestBuilder<GatewaySyncWorker>().setInputData(data).setConstraints(constraints).setInitialDelay(minutes.coerceIn(1,1440).toLong(),TimeUnit.MINUTES).build()
  WorkManager.getInstance(c).enqueueUniqueWork(UNIQUE_SYNC_WORK,ExistingWorkPolicy.APPEND_OR_REPLACE,req)
 }
 fun enqueueNext(c:Context,minutes:Int=GatewayConfig.get(c).heartbeatMinutes)=enqueue(c,minutes)
 fun enqueueNow(c:Context){
  val constraints=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
  val req=OneTimeWorkRequestBuilder<GatewaySyncWorker>().setConstraints(constraints).build()
  WorkManager.getInstance(c).enqueueUniqueWork(UNIQUE_SYNC_WORK,ExistingWorkPolicy.APPEND_OR_REPLACE,req)
 }
}

package com.jmbroadband.smsgateway
import android.content.Context
import android.telephony.SmsManager
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.HostnameVerifier
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.cert.CertificateException
class GatewaySyncWorker(c:Context,p:WorkerParameters):Worker(c,p){
 private val cfg=GatewayConfig.get(c);private val db=GatewayStore(c)
 override fun doWork():Result = synchronized(SYNC_LOCK) { runSync() }
 private fun runSync():Result {
  cfg.lastSyncAttempt=System.currentTimeMillis()
  var scheduleNextHeartbeat=false
  return try{
   if(cfg.baseUrl.isBlank()||cfg.token.isBlank()||cfg.deviceId.isBlank()){
    scheduleNextHeartbeat=true
    Result.success()
   }else{
    Log.i("JMGateway","handshake starting")
    val hs=JSONObject(call("/handshake?device_id="+cfg.deviceId))
    if(!hs.optBoolean("success"))error("Handshake rejected")
    cfg.deviceOwnerLabel = hs.optString("device_owner_label", "Not assigned")
    hs.optJSONArray("allowed_senders")?.let { senders ->
     cfg.mergeServerSenders((0 until senders.length()).mapNotNull { senders.optString(it).takeIf(String::isNotBlank) })
    }
    val interval=(hs.optInt("heartbeat_interval_seconds",600)/60).coerceIn(1,1440)
    cfg.heartbeatMinutes=interval
    cfg.lastHeartbeat=hs.optString("server_time",java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",java.util.Locale.US).format(java.util.Date()))
    Log.i("JMGateway","handshake ok interval=$interval pending="+hs.optInt("pending_outgoing"))
    uploadIncoming();fetchAndSend();uploadFinalStatuses()
    cfg.lastSyncSuccessAt=System.currentTimeMillis()
    cfg.lastError=""
    scheduleNextHeartbeat=true
    Result.success()
   }
  }catch(e:Exception){
   val detail=e.message.orEmpty()
   cfg.lastError=when {
    detail.contains("DEVICE_MISMATCH") -> "This installation is not bound to this gateway device. Ask Admin to reset the device binding."
    detail.contains("INSTALLATION_ID_REQUIRED") -> "Server requires an installation ID. Update the app and sync again."
    detail.contains("DEVICE_OWNER_INVALID") -> "This gateway device has an invalid Admin/Reseller assignment. Ask Admin to review Settings → App."
    detail.contains("HTTP 401") -> "Device token or Device ID was rejected. Check the Admin device registration."
    else -> ("Sync failed: "+e.javaClass.simpleName+": "+detail).take(220)
   }
   Log.e("JMGateway","sync failed: "+e.javaClass.simpleName, e);Result.retry()
  }
  finally{
   try{
    // WorkManager already retries a failed request. Append the next heartbeat only
    // after success, otherwise every retry would append another delayed heartbeat.
    if(scheduleNextHeartbeat && inputData.getBoolean("heartbeat",false)) {
     GatewaySyncScheduler.enqueueNext(applicationContext,cfg.heartbeatMinutes)
    }
   }finally{db.close()}
  }
 }
 private fun pinnedFactory():SSLSocketFactory{
  val factory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply{init(null as KeyStore?)}
  val systemTrust=factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull() ?: error("System trust manager unavailable")
  val pins=CertificatePins.configuredPins()
  if(pins.isEmpty()) error("No TLS SPKI pins configured")
  val trust=object:X509TrustManager{
   override fun getAcceptedIssuers():Array<X509Certificate> = systemTrust.acceptedIssuers
   override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw CertificateException("Client certificate not expected")}
   override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
    systemTrust.checkServerTrusted(chain,authType)
    val cert=chain.firstOrNull()?:throw CertificateException("Missing server certificate")
    if(!CertificatePins.matches(cert,pins))throw CertificateException("VPS SPKI pin mismatch")
   }
  }
  return SSLContext.getInstance("TLS").apply{init(null,arrayOf(trust),SecureRandom())}.socketFactory
 }
 private fun call(path:String,method:String="GET",body:JSONObject?=null):String{
  val c=URL(cfg.baseUrl.trimEnd('/')+path.let{if(it.startsWith("/"))it else "/$it"}).openConnection() as HttpURLConnection
  if(c is HttpsURLConnection){c.sslSocketFactory=pinnedFactory();val platformVerifier=HttpsURLConnection.getDefaultHostnameVerifier();c.hostnameVerifier=HostnameVerifier{host,session->platformVerifier.verify(host,session)}}
  try{c.requestMethod=method;c.connectTimeout=15000;c.readTimeout=20000;c.setRequestProperty("Authorization","Bearer "+cfg.token);c.setRequestProperty("X-Installation-ID",cfg.installationId);c.setRequestProperty("X-App-Version",BuildConfig.VERSION_NAME);c.setRequestProperty("X-App-Version-Code",BuildConfig.VERSION_CODE.toString());c.setRequestProperty("Accept","application/json")
   if(body!=null){c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(body.toString().toByteArray())}}
   val code=c.responseCode;val stream=if(code in 200..299)c.inputStream else c.errorStream;val text=stream?.bufferedReader()?.use{it.readText()}?:"";if(code !in 200..299)error("HTTP "+code+" "+text);return text
  }finally{c.disconnect()}
 }
 private fun uploadIncoming(){
  val rows=db.pendingIncoming();if(rows.isEmpty())return
  val a=JSONArray();rows.forEach{a.put(JSONObject().put("local_id",it.id).put("from",it.sender).put("message",it.body).put("received_at",it.receivedAt))}
  val r=JSONObject(call("/incoming","POST",JSONObject().put("device_id",cfg.deviceId).put("messages",a)))
  val accepted=r.optJSONArray("accepted_local_ids")?:JSONArray();db.markUploaded((0 until accepted.length()).map{accepted.getLong(it)})
 }
 private fun uploadFinalStatuses(){db.pendingStatuses().forEach{(id,status)->call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status",status));db.markStatusReported(id)};db.requeueConfirmedFailures()}
 private fun fetchAndSend(){
  db.expireStaleSubmissions()
  val r=JSONObject(call("/outbox?device_id="+cfg.deviceId+"&limit=20"));val a=r.optJSONArray("messages")?:JSONArray()
  for(i in 0 until a.length()){
   val m=try{a.getJSONObject(i)}catch(e:Exception){Log.w("JMGateway","skipping malformed outbox item");continue}
   val id=try{m.getString("id")}catch(e:Exception){Log.w("JMGateway","skipping outbox item without id");continue}
   val phone=try{m.getString("to")}catch(e:Exception){Log.w("JMGateway","skipping outbox item without recipient id=$id");continue}
   val body=try{m.getString("message")}catch(e:Exception){Log.w("JMGateway","skipping outbox item without body id=$id");continue}
   val insertedNew=db.saveOutgoingIfNew(id,phone,body)
   var current=db.getOutgoingStatus(id)
   if(current=="failed" && m.optString("status")=="queued") db.requeueManualReviewFromServer(id)
   current=db.getOutgoingStatus(id)
   if(insertedNew || (current=="queued" && db.canRetry(id))){
    try {
     if(!db.beginSending(id)) continue
     Log.i("JMGateway","sending outbox id=$id")
     val mgr = if (cfg.subscriptionId >= 0) {
      if (android.os.Build.VERSION.SDK_INT >= 31) {
       applicationContext.getSystemService(SmsManager::class.java).createForSubscriptionId(cfg.subscriptionId)
      } else {
       @Suppress("DEPRECATION")
       SmsManager.getSmsManagerForSubscriptionId(cfg.subscriptionId)
      }
     } else {
      applicationContext.getSystemService(SmsManager::class.java)
     }
     val parts=mgr.divideMessage(body)
     if(parts.isEmpty()) throw IllegalArgumentException("Empty SMS body")
     db.prepareParts(id,parts.size)
     val sent=ArrayList<android.app.PendingIntent>()
     parts.forEachIndexed { part, _ ->
      val requestCode = db.getPartRequestCode(id, part) ?: error("Missing persisted PendingIntent request code")
      val callbackIntent = android.content.Intent(applicationContext, SmsStatusReceiver::class.java)
       .putExtra("message_id", id)
       .putExtra("part_index", part)
      val pending = android.app.PendingIntent.getBroadcast(
       applicationContext, requestCode, callbackIntent,
       android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
      )
      db.markPendingIntentRegistered(id)
      sent.add(pending)
     }
     mgr.sendMultipartTextMessage(phone,null,parts,sent,null)
    } catch(e:Exception) {
     val failedStatus=db.recordSendFailure(id)
     Log.e("JMGateway","outbox send failed id=$id status=$failedStatus reason="+e.javaClass.simpleName)
     if(failedStatus=="failed") try { call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status","failed")) } catch(reportError:Exception) { Log.w("JMGateway","failed to report permanent send failure") }
     continue
    }
    db.markSubmitted(id)
    val reportedStatus=db.getOutgoingStatus(id) ?: "submitted_to_sim"
    try { call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status",reportedStatus)) }
    catch(reportError:Exception) { Log.w("JMGateway","submitted status will be retried id=$id") }
   }else if(current=="submitted_to_sim"||current=="sent"||current=="failed"){
    try { call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status",current)) }
    catch(reportError:Exception) { Log.w("JMGateway","status report will be retried id=$id") }
   }
  }
 }
 companion object { private val SYNC_LOCK = Any() }
}

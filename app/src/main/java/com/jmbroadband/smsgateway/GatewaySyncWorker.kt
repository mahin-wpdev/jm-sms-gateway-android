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
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.cert.CertificateException
class GatewaySyncWorker(c:Context,p:WorkerParameters):Worker(c,p){
 private val cfg=GatewayConfig(c);private val db=GatewayStore(c)
 override fun doWork():Result{
  return try{
   if(cfg.baseUrl.isBlank()||cfg.token.isBlank()||cfg.deviceId.isBlank())return Result.success()
   Log.i("JMGateway","10-minute handshake starting")
   val hs=JSONObject(call("/handshake?device_id="+cfg.deviceId))
   if(!hs.optBoolean("success"))error("Handshake rejected")
   val interval=(hs.optInt("heartbeat_interval_seconds",600)/60).coerceIn(1,1440)
   cfg.heartbeatMinutes=interval
   cfg.lastHeartbeat=hs.optString("server_time",java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",java.util.Locale.US).format(java.util.Date()))
   Log.i("JMGateway","handshake ok interval=$interval pending="+hs.optInt("pending_outgoing"))
   uploadIncoming();fetchAndSend();uploadFinalStatuses()
   Result.success()
  }catch(e:Exception){Log.e("JMGateway","sync failed: "+e.javaClass.simpleName+": "+e.message,e);Result.retry()}
  finally{
   try{if(inputData.getBoolean("heartbeat",false))GatewaySyncScheduler.enqueueNext(applicationContext,cfg.heartbeatMinutes)}
   finally{db.close()}
  }
 }
 private fun pinnedFactory():SSLSocketFactory{
  val expected="56118D6E76DB26C0CE4BEAFC8B946368169C950FD5686A9319432AE249215638"
  val trust=object:X509TrustManager{
   override fun getAcceptedIssuers():Array<X509Certificate> = emptyArray()
   override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw CertificateException("Client certificate not expected")}
   override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){val cert=chain.firstOrNull()?:throw CertificateException("Missing server certificate");cert.checkValidity();val actual=MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(""){"%02X".format(it)};if(actual!=expected)throw CertificateException("VPS certificate pin mismatch")}
  }
  return SSLContext.getInstance("TLS").apply{init(null,arrayOf(trust),SecureRandom())}.socketFactory
 }
 private fun call(path:String,method:String="GET",body:JSONObject?=null):String{
  val c=URL(cfg.baseUrl.trimEnd('/')+path.let{if(it.startsWith("/"))it else "/$it"}).openConnection() as HttpURLConnection
  if(c is HttpsURLConnection){c.sslSocketFactory=pinnedFactory();c.hostnameVerifier=HttpsURLConnection.getDefaultHostnameVerifier()}
  try{c.requestMethod=method;c.connectTimeout=15000;c.readTimeout=20000;c.setRequestProperty("Authorization","Bearer "+cfg.token);c.setRequestProperty("Accept","application/json")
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
 private fun uploadFinalStatuses(){db.pendingStatuses().forEach{(id,status)->call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status",status));db.markStatusReported(id)}}
 private fun fetchAndSend(){
  val r=JSONObject(call("/outbox?device_id="+cfg.deviceId+"&limit=20"));val a=r.optJSONArray("messages")?:JSONArray()
  for(i in 0 until a.length()){
   val m=a.getJSONObject(i);val id=m.getString("id");val phone=m.getString("to");val body=m.getString("message")
   val existed=db.saveOutgoingIfNew(id,phone,body);val current=db.getOutgoingStatus(id)
   if(existed||current=="queued"||current=="failed"){
    Log.i("JMGateway","sending outbox id=$id subscription="+cfg.subscriptionId+" to=$phone")
    val mgr=if(android.os.Build.VERSION.SDK_INT>=22&&cfg.subscriptionId>=0)SmsManager.getSmsManagerForSubscriptionId(cfg.subscriptionId) else @Suppress("DEPRECATION") SmsManager.getDefault()
    val parts=mgr.divideMessage(body);db.prepareParts(id,parts.size);val sent=ArrayList<android.app.PendingIntent>()
    parts.forEachIndexed{part,_->val pi=android.content.Intent(applicationContext,SmsStatusReceiver::class.java).putExtra("message_id",id).putExtra("part_index",part);sent.add(android.app.PendingIntent.getBroadcast(applicationContext,id.hashCode()*31+part,pi,android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE))}
    try{mgr.sendMultipartTextMessage(phone,null,parts,sent,null)}catch(e:Exception){db.status(id,"queued");throw e}
    call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status","submitted_to_sim"))
   }else if(current=="submitted_to_sim"||current=="sent"||current=="failed"){
    call("/outbox/"+id+"/status","POST",JSONObject().put("device_id",cfg.deviceId).put("status",current))
   }
  }
 }
}

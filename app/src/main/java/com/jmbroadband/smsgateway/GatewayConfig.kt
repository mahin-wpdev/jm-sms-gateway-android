package com.jmbroadband.smsgateway
import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
class GatewayConfig(context: Context) {
 private val p = run {
  val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
  val encrypted = EncryptedSharedPreferences.create(context,"gateway_config_secure",masterKey,EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
  val legacy = context.getSharedPreferences("gateway_config",Context.MODE_PRIVATE)
  if (legacy.all.isNotEmpty()) {
   val edit=encrypted.edit()
   legacy.all.forEach { (key,value) -> when(value){ is String->edit.putString(key,value); is Int->edit.putInt(key,value); is Boolean->edit.putBoolean(key,value); is Long->edit.putLong(key,value); is Float->edit.putFloat(key,value) } }
   if (edit.commit()) legacy.edit().clear().commit()
  }
  encrypted
 }
 var baseUrl:String
  get(){ val s=(p.getString("base_url","")?: "").trim().trimEnd('/');if(s.isBlank())return "";return if(s.endsWith("/api/sms-gateway/v1"))s else "$s/api/sms-gateway/v1" }
  set(v){val r=v.trim().trimEnd('/');val h=when{r.isBlank()->"";r.startsWith("https://",true)->r;r.startsWith("http://",true)->"https://"+r.removePrefix("http://");else->"https://"+r};val e=if(h.isBlank()||h.endsWith("/api/sms-gateway/v1"))h else "$h/api/sms-gateway/v1";p.edit().putString("base_url",e).apply()}
 var token:String
  get()=p.getString("token","")?:""
  set(v){p.edit().putString("token",v.trim()).apply()}
 var deviceId:String
  get()=p.getString("device_id","")?:""
  set(v){p.edit().putString("device_id",v.trim()).apply()}
 var subscriptionId:Int
  get()=p.getInt("subscription_id",-1)
  set(v){p.edit().putInt("subscription_id",v).apply()}
 var darkTheme:Boolean
  get()=p.getBoolean("dark_theme",true)
  set(v){p.edit().putBoolean("dark_theme",v).apply()}
 var heartbeatMinutes:Int
  get()=p.getInt("heartbeat_minutes",10)
  set(v){p.edit().putInt("heartbeat_minutes",v.coerceIn(1,1440)).apply()}
 var lastHeartbeat:String
  get()=p.getString("last_heartbeat","")?:""
  set(v){p.edit().putString("last_heartbeat",v).apply()}
}

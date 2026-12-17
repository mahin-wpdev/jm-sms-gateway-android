package com.jmbroadband.smsgateway
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.ConnectivityManager
import android.app.AlertDialog
import android.os.Bundle
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.view.Gravity
import android.view.View
import android.widget.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
class MainActivity:Activity(){
 private lateinit var cfg:GatewayConfig;private lateinit var root:LinearLayout;private lateinit var content:LinearLayout
 private var page="Home";private var messageTab="Incoming";private var inPage=1;private var outPage=1;private var dark=true
 private var subIds=listOf<Int>();private var carriers=listOf<String>()
 private val bg get()=if(dark)Color.rgb(12,19,34) else Color.rgb(245,247,251)
 private val surface get()=if(dark)Color.rgb(24,34,53) else Color.WHITE
 private val fg get()=if(dark)Color.rgb(239,244,255) else Color.rgb(25,38,58)
 private val muted get()=if(dark)Color.rgb(157,173,197) else Color.rgb(105,119,140)
 private val accent=Color.rgb(55,133,245);private val green=Color.rgb(39,190,137)
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);cfg=GatewayConfig(this);dark=cfg.darkTheme;askPermissions();loadSims();GatewaySyncScheduler.start(this);GitHubUpdateScheduler.start(this);render()}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun shape(c:Int,r:Int=16)=GradientDrawable().apply{setColor(c);cornerRadius=dp(r).toFloat()}
 private fun label(s:String,size:Float=14f,color:Int=fg,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size;setTextColor(color);if(bold)typeface=Typeface.DEFAULT_BOLD}
 private fun gap(p:LinearLayout,h:Int=10){p.addView(View(this),LinearLayout.LayoutParams(1,dp(h)))}
 private fun card(p:LinearLayout)=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(14),dp(16),dp(14));background=shape(surface);p.addView(this,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(12)})}
 private fun button(p:LinearLayout,s:String,primary:Boolean=false,click:()->Unit){p.addView(Button(this).apply{text=s;isAllCaps=false;textSize=13f;setTextColor(if(primary)Color.WHITE else fg);background=shape(if(primary)accent else surface,12);setOnClickListener{click()}},LinearLayout.LayoutParams(-1,dp(46)).apply{topMargin=dp(5)})}
 private fun field(p:LinearLayout,h:String,v:String,secret:Boolean=false):EditText{val e=EditText(this).apply{hint=h;setText(v);textSize=13f;setTextColor(fg);setHintTextColor(muted);setPadding(dp(12),0,dp(12),0);background=shape(bg,10);if(secret)inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD};p.addView(e,LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(5);bottomMargin=dp(7)});return e}
 private fun title(p:LinearLayout,s:String){p.addView(label(s,17f,fg,true))}
 private fun formatBangladeshTime(value:String):String{
  return try{Instant.parse(value).atZone(ZoneId.of("Asia/Dhaka")).format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm:ss a",Locale.getDefault()))+" (BDT, UTC+06:00)"}catch(_:Exception){value}
 }
 private fun render(){
  root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg)}
  val head=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(18),dp(16),dp(18),dp(10))}
  val brand=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  brand.addView(ImageView(this).apply{setImageResource(R.drawable.ic_jm_logo);scaleType=ImageView.ScaleType.FIT_CENTER},LinearLayout.LayoutParams(dp(42),dp(42)).apply{marginEnd=dp(10)})
  brand.addView(label("JM SMS GATEWAY",11f,accent,true));head.addView(brand)
  val top=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  top.addView(label(when(page){"Home"->"⌂  Dashboard";"Messages"->"✉  Messages";else->"⚙  Settings"},24f,fg,true),LinearLayout.LayoutParams(0,-2,1f))
  if(page=="Messages"){val menu=TextView(this).apply{text="☰  Menu";textSize=12f;setTextColor(accent);setPadding(dp(10),dp(9),dp(10),dp(9));setOnClickListener{val pop=PopupMenu(this@MainActivity,this);pop.menu.add("✉  Incoming");pop.menu.add("➤  Outgoing");pop.setOnMenuItemClickListener{item->messageTab=if(item.title.toString().contains("Incoming"))"Incoming" else "Outgoing";inPage=1;outPage=1;render();true};pop.show()}};top.addView(menu)}
  head.addView(top);head.addView(label("Secure connection  •  PHPNuxBill",11f,muted));root.addView(head)
  val scroll=ScrollView(this);content=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(15),dp(5),dp(15),dp(12))};scroll.addView(content);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
  when(page){"Home"->home();"Messages"->messages();else->settings()}
  val nav=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER;background=shape(surface,0);setPadding(dp(8),dp(7),dp(8),dp(7))}
  listOf("Home" to "⌂","Messages" to "✉","Settings" to "⚙").forEach{(name,ico)->nav.addView(TextView(this).apply{text="$ico  $name";textSize=12f;gravity=Gravity.CENTER;setTextColor(if(page==name)accent else muted);setPadding(dp(5),dp(12),dp(5),dp(12));setOnClickListener{page=name;render()}},LinearLayout.LayoutParams(0,-2,1f))}
  root.addView(nav);setContentView(root)
 }
 private fun home(){
  val counts=GatewayStore(this).counts();val c=card(content);title(c,"Gateway overview");gap(c,5)
  c.addView(label(if(cfg.baseUrl.isNotBlank()&&cfg.token.isNotBlank())"●  API configured" else "●  Setup required",13f,if(cfg.baseUrl.isNotBlank()&&cfg.token.isNotBlank())green else Color.rgb(245,166,55),true));gap(c,12)
  val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  listOf("Incoming pending" to counts.first,"Outgoing queued" to counts.second).forEach{(t,n)->val col=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(10),dp(12),dp(5),dp(12));background=shape(bg,12);addView(label(n.toString(),24f,accent,true));addView(label(t,10f,muted))};row.addView(col,LinearLayout.LayoutParams(0,-2,1f).apply{marginEnd=dp(7)})};c.addView(row)
  val hb=card(content);title(hb,"Server handshake");hb.addView(label("Heartbeat interval: every ${cfg.heartbeatMinutes} minute(s)",12f,muted))
  hb.addView(label(if(cfg.lastHeartbeat.isBlank())"Last successful handshake: Not yet recorded" else "Last successful handshake: ${formatBangladeshTime(cfg.lastHeartbeat)}",12f,green,true));button(hb,"⟳  Sync now",true){GatewaySyncScheduler.enqueueNow(this);Toast.makeText(this,"Sync requested",Toast.LENGTH_SHORT).show()}
  button(content,"✉  Open messages"){page="Messages";messageTab="Incoming";render()}
 }
 private fun messages(){
  val switch=card(content);val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  listOf("Incoming" to "✉","Outgoing" to "➤").forEach{(tab,ico)->row.addView(TextView(this).apply{text="$ico  $tab";gravity=Gravity.CENTER;textSize=13f;setTextColor(if(messageTab==tab)Color.WHITE else fg);background=shape(if(messageTab==tab)accent else bg,10);setPadding(dp(10),dp(12),dp(10),dp(12));setOnClickListener{messageTab=tab;inPage=1;outPage=1;render()}},LinearLayout.LayoutParams(0,dp(44),1f).apply{marginEnd=dp(6)})};switch.addView(row)
  val db=GatewayStore(this);val size=10
  if(messageTab=="Incoming"){val rows=db.incomingPage(inPage,size);val total=db.incomingCount();val c=card(content);title(c,"Incoming SMS");c.addView(label("$total messages stored",11f,muted));if(rows.isEmpty())c.addView(label("No incoming messages on this page.",13f,muted));rows.forEach{m->gap(c,9);c.addView(label(m.sender,13f,accent,true));c.addView(label(m.body,14f,fg));c.addView(label(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(m.receivedAt)),10f,muted))};pager(c,inPage,total,size){inPage=it;render()}}
  else{val rows=db.outgoingPage(outPage,size);val total=db.outgoingCount();val c=card(content);title(c,"Outgoing SMS");c.addView(label("$total messages stored",11f,muted));if(rows.isEmpty())c.addView(label("No outgoing messages on this page.",13f,muted));rows.forEach{m->gap(c,9);c.addView(label("${m.phone}  •  ${m.status.uppercase()}",13f,if(m.status=="sent")green else accent,true));c.addView(label(m.body,14f,fg));c.addView(label(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(m.createdAt)),10f,muted))};pager(c,outPage,total,size){outPage=it;render()}}
  button(content,"⟳  Sync now"){GatewaySyncScheduler.enqueueNow(this);Toast.makeText(this,"Sync queued",Toast.LENGTH_SHORT).show()}
 }
 private fun pager(p:LinearLayout,current:Int,total:Int,size:Int,onPage:(Int)->Unit){val pages=((total+size-1)/size).coerceAtLeast(1);val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
  fun small(s:String,enabled:Boolean,click:()->Unit){row.addView(TextView(this).apply{text=s;textSize=12f;gravity=Gravity.CENTER;setTextColor(if(enabled)accent else muted);setPadding(dp(8),dp(12),dp(8),dp(12));setOnClickListener{if(enabled)click()}},LinearLayout.LayoutParams(0,dp(42),1f))}
  small("‹ Previous",current>1){onPage(current-1)};row.addView(label("Page $current / $pages",11f,muted),LinearLayout.LayoutParams(0,-2,1f).apply{gravity=Gravity.CENTER});small("Next ›",current<pages){onPage(current+1)};p.addView(row)
 }
 private fun settings(){
  val sim=card(content);title(sim,"▣  SIM Management");if(carriers.isEmpty())sim.addView(label("No active SIM detected. Grant Phone permission and check SIM cards.",12f,muted))
  carriers.forEachIndexed{i,n->sim.addView(label("SIM ${i+1}  •  $n  (ID ${subIds[i]})",13f,fg))}
  val spinner=Spinner(this);spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,carriers.mapIndexed{i,n->"SIM ${i+1} — $n"}.ifEmpty{listOf("No SIM detected")});val ix=subIds.indexOf(cfg.subscriptionId);if(ix>=0)spinner.setSelection(ix);sim.addView(spinner)
  button(sim,"Save outgoing SIM",true){cfg.subscriptionId=subIds.getOrNull(spinner.selectedItemPosition)?:-1;Toast.makeText(this,"Outgoing SIM saved",Toast.LENGTH_SHORT).show()}
  sim.addView(label("No automatic SIM fallback. The selected subscription is used for queued outgoing SMS.",11f,muted))
  val appearance=card(content);title(appearance,"Appearance");appearance.addView(Switch(this).apply{text="Dark theme";textSize=13f;setTextColor(fg);isChecked=dark;setOnCheckedChangeListener{_,v->dark=v;cfg.darkTheme=v;render()}})
  val privacy=card(content);title(privacy,"Incoming SMS sender allowlist")
  privacy.addView(label("Only messages from these senders are saved locally and uploaded. PHPNuxBill may add configured senders during handshake.",11f,muted))
  val allowlist=field(privacy,"bKash, NAGAD, ROCKET",cfg.senderAllowlist)
  button(privacy,"Save sender allowlist",true){cfg.senderAllowlist=allowlist.text.toString();Toast.makeText(this,"Sender allowlist saved",Toast.LENGTH_SHORT).show()}
  val api=card(content);title(api,"PHPNuxBill API connection");api.addView(label("API URL (VPS)",11f,muted));val url=field(api,"https://server/api/sms-gateway/v1",cfg.baseUrl);api.addView(label("Device token",11f,muted));val token=field(api,"Device token",cfg.token,true);api.addView(label("Device ID",11f,muted));val device=field(api,"Device ID",cfg.deviceId)
  button(api,"Save API settings",true){cfg.baseUrl=url.text.toString();cfg.token=token.text.toString();cfg.deviceId=device.text.toString();GatewaySyncScheduler.start(this);Toast.makeText(this,"API settings saved",Toast.LENGTH_SHORT).show();render()}
  val sys=card(content);title(sys,"Background & sync");sys.addView(label("Heartbeat interval is controlled by PHPNuxBill Admin → Settings → App. Current server interval: ${cfg.heartbeatMinutes} minute(s).",12f,muted));button(sys,"⟳  Sync / handshake now"){GatewaySyncScheduler.enqueueNow(this);Toast.makeText(this,"Sync requested",Toast.LENGTH_SHORT).show()};button(sys,"Allow background operation"){try{startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:$packageName")))}catch(_:Exception){startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$packageName")))}}
  sys.addView(label("Xiaomi/MIUI: enable Autostart and set Battery saver to No restrictions. Android may defer background work under power-saving policies.",11f,muted))
  val updates=card(content);title(updates,"App updates");updates.addView(label("Installed version: ${(packageManager.getPackageInfo(packageName,0).versionName ?: "unknown")}",12f,muted));updates.addView(label("GitHub checks automatically on app start and approximately every 12 hours.",11f,muted));button(updates,"Check for updates now",true){
   val connectivity=getSystemService(ConnectivityManager::class.java)
   if(connectivity.isActiveNetworkMetered){
    AlertDialog.Builder(this).setTitle("Use mobile data?")
     .setMessage("Downloading an app update may use mobile data. Continue?")
     .setNegativeButton("Cancel",null)
     .setPositiveButton("Download"){_,_->GitHubUpdateScheduler.checkNow(this,true);Toast.makeText(this,"Update check queued",Toast.LENGTH_SHORT).show()}
     .show()
   }else{
    GitHubUpdateScheduler.checkNow(this,false)
    Toast.makeText(this,"Update check queued",Toast.LENGTH_SHORT).show()
   }
  }
  val about=card(content);about.addView(label("JM SMS Gateway  •  v${(packageManager.getPackageInfo(packageName,0).versionName ?: "unknown")}",13f,fg,true));about.addView(label("Independent PHPNuxBill SIM gateway.",11f,muted))
 }
 private fun askPermissions(){val p=mutableListOf(Manifest.permission.RECEIVE_SMS,Manifest.permission.SEND_SMS,Manifest.permission.READ_PHONE_STATE);if(android.os.Build.VERSION.SDK_INT>=33)p+=Manifest.permission.POST_NOTIFICATIONS;val missing=p.filter{checkSelfPermission(it)!=PackageManager.PERMISSION_GRANTED};if(missing.isNotEmpty())requestPermissions(missing.toTypedArray(),10)}
 private fun loadSims(){if(checkSelfPermission(Manifest.permission.READ_PHONE_STATE)!=PackageManager.PERMISSION_GRANTED)return;val info=try{getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList?: emptyList()}catch(_:SecurityException){emptyList()};subIds=info.map{it.subscriptionId};carriers=info.map{it.carrierName?.toString()?.takeIf{n->n.isNotBlank()}?:"Mobile network"}}
 override fun onResume(){super.onResume();if(::cfg.isInitialized){loadSims();if(::root.isInitialized)render()}}
}

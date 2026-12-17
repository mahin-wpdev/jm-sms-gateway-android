package com.jmbroadband.smsgateway
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
data class IncomingSms(val id:Long,val sender:String,val body:String,val receivedAt:Long)
data class OutgoingSms(val id:String,val phone:String,val body:String)
data class OutgoingSummary(val id:String,val phone:String,val body:String,val status:String,val createdAt:Long)
class GatewayStore(c:Context):SQLiteOpenHelper(c,"jm_sms_gateway.db",null,5) {
 override fun onCreate(db:SQLiteDatabase) {
  db.execSQL("CREATE TABLE incoming(id INTEGER PRIMARY KEY AUTOINCREMENT,sender TEXT NOT NULL,body TEXT NOT NULL,received_at INTEGER NOT NULL,uploaded INTEGER NOT NULL DEFAULT 0,UNIQUE(sender,body,received_at))")
  db.execSQL("CREATE TABLE outgoing(id TEXT PRIMARY KEY,phone TEXT NOT NULL,body TEXT NOT NULL,status TEXT NOT NULL DEFAULT 'queued',created_at INTEGER NOT NULL,status_reported INTEGER NOT NULL DEFAULT 0,part_count INTEGER NOT NULL DEFAULT 0,send_attempts INTEGER NOT NULL DEFAULT 0,status_updated_at INTEGER NOT NULL DEFAULT 0,pi_registered INTEGER NOT NULL DEFAULT 0)")
  db.execSQL("CREATE TABLE outgoing_parts(message_id TEXT NOT NULL,part_index INTEGER NOT NULL,success INTEGER NOT NULL,PRIMARY KEY(message_id,part_index))")
 }
 override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
  if(oldVersion<2){try{db.execSQL("ALTER TABLE outgoing ADD COLUMN part_count INTEGER NOT NULL DEFAULT 0")}catch(_:Exception){};db.execSQL("CREATE TABLE IF NOT EXISTS outgoing_parts(message_id TEXT NOT NULL,part_index INTEGER NOT NULL,success INTEGER NOT NULL,PRIMARY KEY(message_id,part_index))")}
  if(oldVersion<3){try{db.execSQL("ALTER TABLE outgoing ADD COLUMN part_count INTEGER NOT NULL DEFAULT 0")}catch(_:Exception){};db.execSQL("CREATE TABLE IF NOT EXISTS outgoing_parts(message_id TEXT NOT NULL,part_index INTEGER NOT NULL,success INTEGER NOT NULL,PRIMARY KEY(message_id,part_index))")}
  if(oldVersion<4){db.execSQL("ALTER TABLE outgoing ADD COLUMN send_attempts INTEGER NOT NULL DEFAULT 0");db.execSQL("ALTER TABLE outgoing ADD COLUMN status_updated_at INTEGER NOT NULL DEFAULT 0");db.execSQL("UPDATE outgoing SET status_updated_at=created_at WHERE status_updated_at=0")}
  if(oldVersion<5){db.execSQL("ALTER TABLE outgoing ADD COLUMN pi_registered INTEGER NOT NULL DEFAULT 0")}
 }
 @Synchronized fun saveIncoming(sender:String,body:String,at:Long){val v=ContentValues().apply{put("sender",sender);put("body",body);put("received_at",at)};writableDatabase.insertWithOnConflict("incoming",null,v,SQLiteDatabase.CONFLICT_IGNORE)}
 @Synchronized fun pendingIncoming():List<IncomingSms> = incomingQuery("WHERE uploaded=0 ORDER BY id LIMIT 50")
 @Synchronized fun incomingPage(page:Int,size:Int):List<IncomingSms> = incomingQuery("ORDER BY received_at DESC LIMIT $size OFFSET ${(page-1)*size}")
 private fun incomingQuery(suffix:String):List<IncomingSms>{val out=mutableListOf<IncomingSms>();readableDatabase.rawQuery("SELECT id,sender,body,received_at FROM incoming $suffix",null).use{c->while(c.moveToNext())out+=IncomingSms(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3))};return out}
 @Synchronized fun incomingFilteredPage(page:Int,size:Int,query:String,dateStart:Long?,dateEnd:Long?):List<IncomingSms>{
  val where=mutableListOf<String>();val args=mutableListOf<String>()
  if(query.isNotBlank()){where+="sender LIKE ?";args+="%$query%"}
  if(dateStart!=null){where+="received_at>=?";args+=dateStart.toString()}
  if(dateEnd!=null){where+="received_at<?";args+=dateEnd.toString()}
  val clause=if(where.isEmpty())"" else "WHERE "+where.joinToString(" AND ")
  args+=size.toString();args+=((page-1)*size).toString()
  val out=mutableListOf<IncomingSms>()
  readableDatabase.rawQuery("SELECT id,sender,body,received_at FROM incoming $clause ORDER BY received_at DESC LIMIT ? OFFSET ?",args.toTypedArray()).use{c->while(c.moveToNext())out+=IncomingSms(c.getLong(0),c.getString(1),c.getString(2),c.getLong(3))}
  return out
 }
 @Synchronized fun incomingFilteredCount(query:String,dateStart:Long?,dateEnd:Long?):Int{
  val where=mutableListOf<String>();val args=mutableListOf<String>()
  if(query.isNotBlank()){where+="sender LIKE ?";args+="%$query%"}
  if(dateStart!=null){where+="received_at>=?";args+=dateStart.toString()}
  if(dateEnd!=null){where+="received_at<?";args+=dateEnd.toString()}
  val clause=if(where.isEmpty())"" else "WHERE "+where.joinToString(" AND ")
  return readableDatabase.rawQuery("SELECT COUNT(*) FROM incoming $clause",args.toTypedArray()).use{if(it.moveToFirst())it.getInt(0) else 0}
 }
 @Synchronized fun incomingCount():Int=count("SELECT COUNT(*) FROM incoming")
 @Synchronized fun outgoingPage(page:Int,size:Int):List<OutgoingSummary>{val out=mutableListOf<OutgoingSummary>();readableDatabase.rawQuery("SELECT id,phone,body,status,created_at FROM outgoing ORDER BY created_at DESC LIMIT $size OFFSET ${(page-1)*size}",null).use{c->while(c.moveToNext())out+=OutgoingSummary(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4))};return out}
 @Synchronized fun outgoingFilteredPage(page:Int,size:Int,query:String,dateStart:Long?,dateEnd:Long?):List<OutgoingSummary>{
  val where=mutableListOf<String>();val args=mutableListOf<String>()
  if(query.isNotBlank()){where+="(phone LIKE ? OR status LIKE ?)";args+="%$query%";args+="%$query%"}
  if(dateStart!=null){where+="created_at>=?";args+=dateStart.toString()}
  if(dateEnd!=null){where+="created_at<?";args+=dateEnd.toString()}
  val clause=if(where.isEmpty())"" else "WHERE "+where.joinToString(" AND ")
  args+=size.toString();args+=((page-1)*size).toString()
  val out=mutableListOf<OutgoingSummary>()
  readableDatabase.rawQuery("SELECT id,phone,body,status,created_at FROM outgoing $clause ORDER BY created_at DESC LIMIT ? OFFSET ?",args.toTypedArray()).use{c->while(c.moveToNext())out+=OutgoingSummary(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4))}
  return out
 }
 @Synchronized fun outgoingFilteredCount(query:String,dateStart:Long?,dateEnd:Long?):Int{
  val where=mutableListOf<String>();val args=mutableListOf<String>()
  if(query.isNotBlank()){where+="(phone LIKE ? OR status LIKE ?)";args+="%$query%";args+="%$query%"}
  if(dateStart!=null){where+="created_at>=?";args+=dateStart.toString()}
  if(dateEnd!=null){where+="created_at<?";args+=dateEnd.toString()}
  val clause=if(where.isEmpty())"" else "WHERE "+where.joinToString(" AND ")
  return readableDatabase.rawQuery("SELECT COUNT(*) FROM outgoing $clause",args.toTypedArray()).use{if(it.moveToFirst())it.getInt(0) else 0}
 }
 @Synchronized fun outgoingCount():Int=count("SELECT COUNT(*) FROM outgoing")
 private fun count(sql:String):Int=readableDatabase.rawQuery(sql,null).use{if(it.moveToFirst())it.getInt(0) else 0}
 @Synchronized fun markUploaded(ids:List<Long>){if(ids.isNotEmpty())writableDatabase.execSQL("UPDATE incoming SET uploaded=1 WHERE id IN ("+ids.joinToString(",")+")")}
 @Synchronized fun deleteUploadedIncomingOlderThan(cutoff:Long):Int = writableDatabase.delete("incoming","uploaded=1 AND received_at<?",arrayOf(cutoff.toString()))
 @Synchronized fun saveOutgoingIfNew(id:String,phone:String,body:String):Boolean{val v=ContentValues().apply{put("id",id);put("phone",phone);put("body",body);put("created_at",System.currentTimeMillis())};return writableDatabase.insertWithOnConflict("outgoing",null,v,SQLiteDatabase.CONFLICT_IGNORE)!=-1L}
 @Synchronized fun getOutgoingStatus(id:String):String?{readableDatabase.rawQuery("SELECT status FROM outgoing WHERE id=?",arrayOf(id)).use{if(it.moveToFirst())return it.getString(0)};return null}
 @Synchronized fun canRetry(id:String,maxAttempts:Int=3):Boolean{readableDatabase.rawQuery("SELECT send_attempts FROM outgoing WHERE id=? AND status='queued'",arrayOf(id)).use{if(it.moveToFirst())return it.getInt(0)<maxAttempts};return false}
 @Synchronized fun beginSending(id:String):Boolean{val db=writableDatabase;db.beginTransaction();return try{val st=db.compileStatement("UPDATE outgoing SET status='sending',send_attempts=send_attempts+1,status_reported=0,status_updated_at=? WHERE id=? AND status='queued'");val changed=try{st.bindLong(1,System.currentTimeMillis());st.bindString(2,id);st.executeUpdateDelete()}finally{st.close()};db.setTransactionSuccessful();changed==1}finally{db.endTransaction()}}
 @Synchronized fun prepareParts(id:String,count:Int){val db=writableDatabase;db.beginTransaction();try{db.delete("outgoing_parts","message_id=?",arrayOf(id));db.execSQL("UPDATE outgoing SET part_count=?,pi_registered=0,status_updated_at=? WHERE id=? AND status='sending'",arrayOf<Any>(count,System.currentTimeMillis(),id));db.setTransactionSuccessful()}finally{db.endTransaction()}}
 @Synchronized fun markPendingIntentRegistered(id:String){writableDatabase.execSQL("UPDATE outgoing SET pi_registered=1,status_updated_at=? WHERE id=? AND status='sending'",arrayOf<Any>(System.currentTimeMillis(),id))}
 @Synchronized fun markSubmitted(id:String){writableDatabase.execSQL("UPDATE outgoing SET status='submitted_to_sim',status_updated_at=? WHERE id=? AND status='sending'",arrayOf<Any>(System.currentTimeMillis(),id))}
 @Synchronized fun recordSendFailure(id:String,maxAttempts:Int=3):String{writableDatabase.execSQL("UPDATE outgoing SET status=CASE WHEN pi_registered=1 OR send_attempts>=? THEN 'failed' ELSE 'queued' END,status_reported=0,status_updated_at=? WHERE id=? AND status='sending'",arrayOf<Any>(maxAttempts,System.currentTimeMillis(),id));return getOutgoingStatus(id)?:"failed"}
 @Synchronized fun expireStaleSubmissions(timeoutMs:Long=600000L){writableDatabase.execSQL("UPDATE outgoing SET status='queued',status_reported=0,status_updated_at=? WHERE status='sending' AND pi_registered=0 AND status_updated_at<?",arrayOf<Any>(System.currentTimeMillis(),System.currentTimeMillis()-timeoutMs))}
 @Synchronized fun status(id:String,s:String){writableDatabase.execSQL("UPDATE outgoing SET status=?,status_reported=0,status_updated_at=? WHERE id=?",arrayOf<Any>(s,System.currentTimeMillis(),id))}
 @Synchronized fun recordPart(id:String,index:Int,success:Boolean){val db=writableDatabase;db.beginTransaction();try{val v=ContentValues().apply{put("message_id",id);put("part_index",index);put("success",if(success)1 else 0)};db.insertWithOnConflict("outgoing_parts",null,v,SQLiteDatabase.CONFLICT_IGNORE);val row=db.rawQuery("SELECT part_count,(SELECT COUNT(*) FROM outgoing_parts WHERE message_id=?) FROM outgoing WHERE id=?",arrayOf(id,id)).use{if(it.moveToFirst())it.getInt(0) to it.getInt(1) else 0 to 0};if(row.first>0&&row.second>=row.first){val failed=db.rawQuery("SELECT COUNT(*) FROM outgoing_parts WHERE message_id=? AND success=0",arrayOf(id)).use{it.moveToFirst()&&it.getInt(0)>0};db.execSQL("UPDATE outgoing SET status=?,status_reported=0,status_updated_at=? WHERE id=? AND status IN ('sending','submitted_to_sim')",arrayOf<Any>(if(failed)"failed" else "sent",System.currentTimeMillis(),id))};db.setTransactionSuccessful()}finally{db.endTransaction()}}
 @Synchronized fun pendingStatuses():List<Pair<String,String>>{val out=mutableListOf<Pair<String,String>>();readableDatabase.rawQuery("SELECT id,status FROM outgoing WHERE status IN ('sent','failed') AND status_reported=0",null).use{c->while(c.moveToNext())out+=c.getString(0) to c.getString(1)};return out}
 @Synchronized fun markStatusReported(id:String){writableDatabase.execSQL("UPDATE outgoing SET status_reported=1 WHERE id=?",arrayOf(id))}
 fun counts():Pair<Int,Int> = count("SELECT COUNT(*) FROM incoming WHERE uploaded=0") to count("SELECT COUNT(*) FROM outgoing WHERE status='queued'")
}

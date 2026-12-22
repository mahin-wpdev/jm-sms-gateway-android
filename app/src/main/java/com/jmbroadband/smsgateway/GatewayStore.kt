package com.jmbroadband.smsgateway

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

data class IncomingSms(val id: Long, val sender: String, val body: String, val receivedAt: Long)
data class OutgoingSms(val id: String, val phone: String, val body: String)
data class OutgoingSummary(val id: String, val phone: String, val body: String, val status: String, val createdAt: Long)

class GatewayStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "jm_sms_gateway.db", null, DATABASE_VERSION) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE incoming(id INTEGER PRIMARY KEY AUTOINCREMENT,sender TEXT NOT NULL,body TEXT NOT NULL,received_at INTEGER NOT NULL,uploaded INTEGER NOT NULL DEFAULT 0,UNIQUE(sender,body,received_at))")
        db.execSQL("CREATE TABLE outgoing(id TEXT PRIMARY KEY,phone TEXT NOT NULL,body TEXT NOT NULL,status TEXT NOT NULL DEFAULT 'queued',created_at INTEGER NOT NULL,status_reported INTEGER NOT NULL DEFAULT 0,part_count INTEGER NOT NULL DEFAULT 0,send_attempts INTEGER NOT NULL DEFAULT 0,status_updated_at INTEGER NOT NULL DEFAULT 0,pi_registered INTEGER NOT NULL DEFAULT 0,retryable INTEGER NOT NULL DEFAULT 0,retry_after INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE outgoing_parts(message_id TEXT NOT NULL,part_index INTEGER NOT NULL,success INTEGER NOT NULL,request_code INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(message_id,part_index))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE outgoing ADD COLUMN part_count INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            db.execSQL("CREATE TABLE IF NOT EXISTS outgoing_parts(message_id TEXT NOT NULL,part_index INTEGER NOT NULL,success INTEGER NOT NULL,PRIMARY KEY(message_id,part_index))")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE outgoing ADD COLUMN send_attempts INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE outgoing ADD COLUMN status_updated_at INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE outgoing SET status_updated_at=created_at WHERE status_updated_at=0")
        }
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE outgoing ADD COLUMN pi_registered INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE outgoing_parts ADD COLUMN request_code INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE outgoing ADD COLUMN retryable INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 8) {
            db.execSQL("ALTER TABLE outgoing ADD COLUMN retry_after INTEGER NOT NULL DEFAULT 0")
        }
    }

    @Synchronized
    fun saveIncoming(sender: String, body: String, at: Long) {
        val values = ContentValues().apply {
            put("sender", sender)
            put("body", body)
            put("received_at", at)
        }
        writableDatabase.insertWithOnConflict("incoming", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    }

    @Synchronized fun pendingIncoming(): List<IncomingSms> = incomingQuery("WHERE uploaded=0 ORDER BY id LIMIT 50")

    @Synchronized
    fun incomingPage(page: Int, size: Int): List<IncomingSms> =
        incomingQuery("ORDER BY received_at DESC LIMIT " + size + " OFFSET " + ((page - 1) * size))

    @Synchronized
    fun incomingFilteredPage(page: Int, size: Int, query: String, dateStart: Long?, dateEnd: Long?): List<IncomingSms> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.isNotBlank()) { where += "sender LIKE ?"; args += "%$query%" }
        if (dateStart != null) { where += "received_at>=?"; args += dateStart.toString() }
        if (dateEnd != null) { where += "received_at<?"; args += dateEnd.toString() }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        args += size.toString()
        args += ((page - 1) * size).toString()
        val result = mutableListOf<IncomingSms>()
        readableDatabase.rawQuery("SELECT id,sender,body,received_at FROM incoming $clause ORDER BY received_at DESC LIMIT ? OFFSET ?", args.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) result += IncomingSms(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3))
        }
        return result
    }

    @Synchronized
    fun incomingFilteredCount(query: String, dateStart: Long?, dateEnd: Long?): Int {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.isNotBlank()) { where += "sender LIKE ?"; args += "%$query%" }
        if (dateStart != null) { where += "received_at>=?"; args += dateStart.toString() }
        if (dateEnd != null) { where += "received_at<?"; args += dateEnd.toString() }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM incoming $clause", args.toTypedArray()).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    private fun incomingQuery(suffix: String): List<IncomingSms> {
        val result = mutableListOf<IncomingSms>()
        readableDatabase.rawQuery("SELECT id,sender,body,received_at FROM incoming $suffix", null).use { cursor ->
            while (cursor.moveToNext()) result += IncomingSms(cursor.getLong(0), cursor.getString(1), cursor.getString(2), cursor.getLong(3))
        }
        return result
    }

    @Synchronized fun incomingCount(): Int = count("SELECT COUNT(*) FROM incoming")

    @Synchronized
    fun outgoingPage(page: Int, size: Int): List<OutgoingSummary> {
        val result = mutableListOf<OutgoingSummary>()
        readableDatabase.rawQuery("SELECT id,phone,body,status,created_at FROM outgoing ORDER BY created_at DESC LIMIT " + size + " OFFSET " + ((page - 1) * size), null).use { cursor ->
            while (cursor.moveToNext()) result += OutgoingSummary(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getLong(4))
        }
        return result
    }

    @Synchronized
    fun outgoingFilteredPage(page: Int, size: Int, query: String, dateStart: Long?, dateEnd: Long?): List<OutgoingSummary> {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.isNotBlank()) { where += "(phone LIKE ? OR status LIKE ?)"; args += "%$query%"; args += "%$query%" }
        if (dateStart != null) { where += "created_at>=?"; args += dateStart.toString() }
        if (dateEnd != null) { where += "created_at<?"; args += dateEnd.toString() }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        args += size.toString()
        args += ((page - 1) * size).toString()
        val result = mutableListOf<OutgoingSummary>()
        readableDatabase.rawQuery("SELECT id,phone,body,status,created_at FROM outgoing $clause ORDER BY created_at DESC LIMIT ? OFFSET ?", args.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) result += OutgoingSummary(cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getString(3), cursor.getLong(4))
        }
        return result
    }

    @Synchronized
    fun outgoingFilteredCount(query: String, dateStart: Long?, dateEnd: Long?): Int {
        val where = mutableListOf<String>()
        val args = mutableListOf<String>()
        if (query.isNotBlank()) { where += "(phone LIKE ? OR status LIKE ?)"; args += "%$query%"; args += "%$query%" }
        if (dateStart != null) { where += "created_at>=?"; args += dateStart.toString() }
        if (dateEnd != null) { where += "created_at<?"; args += dateEnd.toString() }
        val clause = if (where.isEmpty()) "" else "WHERE " + where.joinToString(" AND ")
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM outgoing $clause", args.toTypedArray()).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    @Synchronized fun outgoingCount(): Int = count("SELECT COUNT(*) FROM outgoing")
    private fun count(sql: String): Int = readableDatabase.rawQuery(sql, null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    @Synchronized
    fun markUploaded(ids: List<Long>) {
        if (ids.isNotEmpty()) writableDatabase.execSQL("UPDATE incoming SET uploaded=1 WHERE id IN (" + ids.joinToString(",") + ")")
    }

    @Synchronized
    fun deleteUploadedIncomingOlderThan(cutoff: Long): Int =
        writableDatabase.delete("incoming", "uploaded=1 AND received_at<?", arrayOf(cutoff.toString()))

    @Synchronized
    fun saveOutgoingIfNew(id: String, phone: String, body: String): Boolean {
        val values = ContentValues().apply {
            put("id", id); put("phone", phone); put("body", body); put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insertWithOnConflict("outgoing", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    @Synchronized
    fun getOutgoingStatus(id: String): String? {
        readableDatabase.rawQuery("SELECT status FROM outgoing WHERE id=?", arrayOf(id)).use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    @Synchronized
    fun canRetry(id: String, maxAttempts: Int = Int.MAX_VALUE): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM outgoing WHERE id=? AND status='queued'", arrayOf(id)).use { return it.moveToFirst() }
    }

    @Synchronized
    fun beginSending(id: String): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        return try {
            val statement = db.compileStatement("UPDATE outgoing SET status='sending',send_attempts=send_attempts+1,status_reported=0,status_updated_at=? WHERE id=? AND status='queued'")
            val changed = try {
                statement.bindLong(1, System.currentTimeMillis())
                statement.bindString(2, id)
                statement.executeUpdateDelete()
            } finally { statement.close() }
            db.setTransactionSuccessful()
            changed == 1
        } finally { db.endTransaction() }
    }

    @Synchronized
    fun prepareParts(id: String, count: Int) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("outgoing_parts", "message_id=?", arrayOf(id))
            db.execSQL("UPDATE outgoing SET part_count=?,pi_registered=0,status_updated_at=? WHERE id=? AND status='sending'", arrayOf<Any>(count, System.currentTimeMillis(), id))
            repeat(count) { part ->
                val values = ContentValues().apply {
                    put("message_id", id); put("part_index", part); put("success", -1); put("request_code", stableRequestCode(id, part))
                }
                db.insertOrThrow("outgoing_parts", null, values)
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    @Synchronized
    fun getPartRequestCode(id: String, part: Int): Int? {
        readableDatabase.rawQuery("SELECT request_code FROM outgoing_parts WHERE message_id=? AND part_index=?", arrayOf(id, part.toString())).use {
            if (it.moveToFirst()) return it.getInt(0)
        }
        return null
    }

    private fun stableRequestCode(id: String, part: Int): Int {
        val bytes = MessageDigest.getInstance("SHA-256").digest((id + ":" + part).toByteArray(Charsets.UTF_8))
        return ((bytes[0].toInt() and 0x7f) shl 24) or ((bytes[1].toInt() and 0xff) shl 16) or
            ((bytes[2].toInt() and 0xff) shl 8) or (bytes[3].toInt() and 0xff)
    }

    @Synchronized
    fun markPendingIntentRegistered(id: String) {
        writableDatabase.execSQL("UPDATE outgoing SET pi_registered=1,status_updated_at=? WHERE id=? AND status='sending'", arrayOf<Any>(System.currentTimeMillis(), id))
    }

    @Synchronized
    fun markSubmitted(id: String) {
        writableDatabase.execSQL("UPDATE outgoing SET status='submitted_to_sim',status_updated_at=? WHERE id=? AND status='sending'", arrayOf<Any>(System.currentTimeMillis(), id))
    }

    @Synchronized
    fun recordSendFailure(id: String, maxAttempts: Int = 3): String {
        writableDatabase.execSQL("UPDATE outgoing SET status=CASE WHEN pi_registered=1 THEN 'failed' ELSE 'queued' END,retryable=0,status_reported=0,status_updated_at=? WHERE id=? AND status='sending'", arrayOf<Any>(System.currentTimeMillis(), id))
        return getOutgoingStatus(id) ?: "failed"
    }

    @Synchronized
    fun expireStaleSubmissions(timeoutMs: Long = 600000L) {
        val now = System.currentTimeMillis()
        writableDatabase.execSQL("UPDATE outgoing SET status='queued',retryable=0,status_reported=0,status_updated_at=? WHERE status='sending' AND pi_registered=0 AND status_updated_at<?", arrayOf<Any>(now, now - timeoutMs))
        writableDatabase.execSQL("UPDATE outgoing SET status='failed',retryable=0,status_reported=0,status_updated_at=? WHERE status='sending' AND pi_registered=1 AND status_updated_at<?", arrayOf<Any>(now, now - timeoutMs))
    }

    @Synchronized
    fun status(id: String, value: String) {
        writableDatabase.execSQL("UPDATE outgoing SET status=?,status_reported=0,status_updated_at=? WHERE id=?", arrayOf<Any>(value, System.currentTimeMillis(), id))
    }

    @Synchronized
    fun recordPart(id: String, index: Int, success: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE outgoing_parts SET success=? WHERE message_id=? AND part_index=? AND success=-1", arrayOf<Any>(if (success) 1 else 0, id, index))
            val counts = db.rawQuery("SELECT part_count,(SELECT COUNT(*) FROM outgoing_parts WHERE message_id=? AND success IN (0,1)) FROM outgoing WHERE id=?", arrayOf(id, id))
                .use { if (it.moveToFirst()) it.getInt(0) to it.getInt(1) else 0 to 0 }
            if (counts.first > 0 && counts.second >= counts.first) {
                val partResults = db.rawQuery(
                    "SELECT SUM(CASE WHEN success=0 THEN 1 ELSE 0 END),SUM(CASE WHEN success=1 THEN 1 ELSE 0 END) FROM outgoing_parts WHERE message_id=?",
                    arrayOf(id)
                ).use { if (it.moveToFirst()) it.getInt(0) to it.getInt(1) else 0 to 0 }
                val hasFailure = partResults.first > 0
                val hasSuccessfulPart = partResults.second > 0
                // Retrying the whole body after any part succeeded can duplicate those
                // segments. Automatic/manual retry is safe only when every part failed.
                val safelyRetryable = hasFailure && !hasSuccessfulPart
                val now = System.currentTimeMillis()
                val attempts = db.rawQuery("SELECT send_attempts FROM outgoing WHERE id=?", arrayOf(id)).use { if (it.moveToFirst()) it.getInt(0) else 1 }
                val retryDelay = when (attempts) { 1 -> 60_000L; 2 -> 300_000L; else -> 900_000L }
                db.execSQL(
                    "UPDATE outgoing SET status=?,retryable=?,retry_after=?,status_reported=0,status_updated_at=? WHERE id=? AND status IN ('sending','submitted_to_sim')",
                    arrayOf<Any>(if (hasFailure) "failed" else "sent", if (safelyRetryable) 1 else 0, if (safelyRetryable) now + retryDelay else 0L, now, id)
                )
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    @Synchronized
    fun pendingStatuses(): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        readableDatabase.rawQuery("SELECT id,status,retryable FROM outgoing WHERE status IN ('sent','failed') AND status_reported=0", null).use { cursor ->
            while (cursor.moveToNext()) {
                val status = cursor.getString(1)
                val retryable = cursor.getInt(2) == 1
                result += cursor.getString(0) to if (status == "failed" && !retryable) "manual_review" else status
            }
        }
        return result
    }

    @Synchronized
    fun markStatusReported(id: String) {
        writableDatabase.execSQL("UPDATE outgoing SET status_reported=1 WHERE id=?", arrayOf(id))
    }

    @Synchronized
    fun requeueManualReviewFromServer(id: String): Boolean {
        val statement = writableDatabase.compileStatement("UPDATE outgoing SET status='queued',retryable=0,status_reported=0,status_updated_at=? WHERE id=? AND status='failed' AND status_reported=1 AND retryable=0")
        return try { statement.bindLong(1, System.currentTimeMillis()); statement.bindString(2,id); statement.executeUpdateDelete() == 1 } finally { statement.close() }
    }

    @Synchronized
    fun requeueConfirmedFailures(now: Long = System.currentTimeMillis()): Int {
        val statement = writableDatabase.compileStatement("UPDATE outgoing SET status='queued',retryable=0,status_reported=0,status_updated_at=?,retry_after=0 WHERE status='failed' AND retryable=1 AND status_reported=1 AND send_attempts<3 AND retry_after<=?")
        return try { statement.bindLong(1, now); statement.bindLong(2, now); statement.executeUpdateDelete() } finally { statement.close() }
    }

    /** Manually retry only a definitive modem failure; uncertain submissions stay blocked. */
    @Synchronized
    fun manuallyRetryFailed(id: String): Boolean {
        val now = System.currentTimeMillis()
        val statement = writableDatabase.compileStatement("UPDATE outgoing SET status='failed',retryable=1,status_reported=0,status_updated_at=?,retry_after=0,send_attempts=0 WHERE id=? AND status='failed' AND retryable=1")
        return try { statement.bindLong(1, now); statement.bindString(2, id); statement.executeUpdateDelete() == 1 } finally { statement.close() }
    }

    @Synchronized
    fun isManuallyRetryable(id: String): Boolean {
        readableDatabase.rawQuery("SELECT 1 FROM outgoing WHERE id=? AND status='failed' AND retryable=1", arrayOf(id)).use { return it.moveToFirst() }
    }

    fun counts(): Pair<Int, Int> =
        count("SELECT COUNT(*) FROM incoming WHERE uploaded=0") to count("SELECT COUNT(*) FROM outgoing WHERE status IN ('queued','sending','submitted_to_sim','failed')")

    companion object {
        private const val DATABASE_VERSION = 8
    }
}

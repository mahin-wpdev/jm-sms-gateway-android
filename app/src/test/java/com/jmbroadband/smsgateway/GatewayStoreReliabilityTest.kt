package com.jmbroadband.smsgateway

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.robolectric.RuntimeEnvironment
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GatewayStoreReliabilityTest {
    private lateinit var context: Context
    private lateinit var store: GatewayStore

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.deleteDatabase("jm_sms_gateway.db")
        store = GatewayStore(context)
    }

    @After fun tearDown() {
        store.close()
        context.deleteDatabase("jm_sms_gateway.db")
    }

    private fun queued(id: String = "sms-1") {
        assertTrue(store.saveOutgoingIfNew(id, "+8801700000000", "test body"))
    }

    @Test fun submittedToSimIsNeverExpiredOrRetried() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 1)
        store.markPendingIntentRegistered("sms-1")
        store.markSubmitted("sms-1")
        store.expireStaleSubmissions(0)
        assertEquals("submitted_to_sim", store.getOutgoingStatus("sms-1"))
        assertFalse(store.canRetry("sms-1"))
        assertFalse(store.beginSending("sms-1"))
    }

    @Test fun partialMultipartFailureIsNotReportedOrRetriedUntilEveryPartReturns() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 2)
        store.markPendingIntentRegistered("sms-1")
        store.markSubmitted("sms-1")
        store.recordPart("sms-1", 0, false)
        assertEquals("submitted_to_sim", store.getOutgoingStatus("sms-1"))
        assertTrue(store.pendingStatuses().isEmpty())
        assertFalse(store.beginSending("sms-1"))
        store.recordPart("sms-1", 1, true)
        assertEquals("failed", store.getOutgoingStatus("sms-1"))
        assertEquals(listOf("sms-1" to "manual_review"), store.pendingStatuses())
        assertFalse(store.isManuallyRetryable("sms-1"))
        assertFalse(store.manuallyRetryFailed("sms-1"))
        assertEquals(0, store.requeueConfirmedFailures(Long.MAX_VALUE))
        assertFalse(store.beginSending("sms-1"))
    }


    @Test fun multipartMessageCanRetryOnlyWhenEveryPartFailed() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 2)
        store.markPendingIntentRegistered("sms-1")
        store.markSubmitted("sms-1")
        store.recordPart("sms-1", 0, false)
        store.recordPart("sms-1", 1, false)
        assertEquals("failed", store.getOutgoingStatus("sms-1"))
        assertTrue(store.isManuallyRetryable("sms-1"))
        assertEquals(listOf("sms-1" to "failed"), store.pendingStatuses())
    }

    @Test fun adminServerRequeueCanRetryManualReviewOnlyAfterServerApproval() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 1)
        store.markPendingIntentRegistered("sms-1")
        store.recordSendFailure("sms-1")
        store.markStatusReported("sms-1")
        assertTrue(store.requeueManualReviewFromServer("sms-1"))
        assertEquals("queued", store.getOutgoingStatus("sms-1"))
        assertTrue(store.canRetry("sms-1"))
    }

    @Test fun uncertainSendFailureIsHeldForAdminReviewAndNeverBlindlyRetried() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 1)
        store.markPendingIntentRegistered("sms-1")
        assertEquals("failed", store.recordSendFailure("sms-1"))
        assertEquals(listOf("sms-1" to "manual_review"), store.pendingStatuses())
        store.markStatusReported("sms-1")
        assertEquals(0, store.requeueConfirmedFailures())
        assertEquals("failed", store.getOutgoingStatus("sms-1"))
    }

    @Test fun confirmedFailureWaitsForBackoffAndStopsAfterThreeAttempts() {
        queued()
        repeat(3) { attempt ->
            assertTrue(store.beginSending("sms-1"))
            store.prepareParts("sms-1", 1)
            store.markPendingIntentRegistered("sms-1")
            store.markSubmitted("sms-1")
            store.recordPart("sms-1", 0, false)
            store.markStatusReported("sms-1")
            if (attempt < 2) {
                assertEquals(0, store.requeueConfirmedFailures())
                assertEquals(1, store.requeueConfirmedFailures(Long.MAX_VALUE))
            } else {
                assertEquals(0, store.requeueConfirmedFailures(Long.MAX_VALUE))
                assertEquals("failed", store.getOutgoingStatus("sms-1"))
            }
        }
        assertTrue(store.isManuallyRetryable("sms-1"))
        assertTrue(store.manuallyRetryFailed("sms-1"))
        assertEquals("failed", store.getOutgoingStatus("sms-1"))
        assertTrue(store.isManuallyRetryable("sms-1"))
        assertEquals(listOf("sms-1" to "failed"), store.pendingStatuses())
        store.markStatusReported("sms-1")
        assertEquals(1, store.requeueConfirmedFailures())
        assertEquals("queued", store.getOutgoingStatus("sms-1"))
    }

    @Test fun pendingIntentRequestCodesAreStableAndStored() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 2)
        val firstPartCode = store.getPartRequestCode("sms-1", 0)
        val secondPartCode = store.getPartRequestCode("sms-1", 1)
        assertNotNull(firstPartCode)
        assertNotNull(secondPartCode)
        assertNotEquals(firstPartCode, secondPartCode)
        store.prepareParts("sms-1", 2)
        assertEquals(firstPartCode, store.getPartRequestCode("sms-1", 0))
        assertEquals(secondPartCode, store.getPartRequestCode("sms-1", 1))
    }

    @Test fun beginSendingCompareAndSetAllowsOnlyOneSender() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        assertFalse(store.beginSending("sms-1"))
        assertEquals("sending", store.getOutgoingStatus("sms-1"))
    }

    @Test fun staleSendingWithoutPendingIntentCanReturnToQueue() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.expireStaleSubmissions(-1)
        assertEquals("queued", store.getOutgoingStatus("sms-1"))
        assertTrue(store.canRetry("sms-1"))
    }

    @Test fun migrationFromVersionFourPreservesOutgoingRows() {
        store.close()
        context.deleteDatabase("jm_sms_gateway.db")
        val file: File = context.getDatabasePath("jm_sms_gateway.db")
        file.parentFile?.mkdirs()
        val legacy = SQLiteDatabase.openOrCreateDatabase(file, null)
        legacy.execSQL("CREATE TABLE outgoing(id TEXT PRIMARY KEY,phone TEXT NOT NULL,body TEXT NOT NULL,status TEXT NOT NULL DEFAULT 'queued',created_at INTEGER NOT NULL,status_reported INTEGER NOT NULL DEFAULT 0,part_count INTEGER NOT NULL DEFAULT 0,send_attempts INTEGER NOT NULL DEFAULT 0,status_updated_at INTEGER NOT NULL DEFAULT 0)")
        legacy.execSQL("CREATE TABLE outgoing_parts(message_id TEXT NOT NULL,part_index INTEGER NOT NULL,success INTEGER NOT NULL,PRIMARY KEY(message_id,part_index))")
        legacy.execSQL("INSERT INTO outgoing(id,phone,body,status,created_at,part_count,send_attempts,status_updated_at) VALUES('legacy-1','+8801700000000','legacy body','submitted_to_sim',100,2,1,200)")
        legacy.version = 4
        legacy.close()

        store = GatewayStore(context)
        val upgraded = store.writableDatabase
        upgraded.rawQuery("SELECT phone,body,status,part_count,send_attempts,status_updated_at,pi_registered FROM outgoing WHERE id='legacy-1'", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("+8801700000000", cursor.getString(0))
            assertEquals("legacy body", cursor.getString(1))
            assertEquals("submitted_to_sim", cursor.getString(2))
            assertEquals(2, cursor.getInt(3))
            assertEquals(1, cursor.getInt(4))
            assertEquals(200L, cursor.getLong(5))
            assertEquals(0, cursor.getInt(6))
        }
        upgraded.rawQuery("SELECT retryable FROM outgoing WHERE id='legacy-1'", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(0, cursor.getInt(0))
        }
        upgraded.rawQuery("SELECT request_code FROM outgoing_parts LIMIT 0", null).use { cursor ->
            assertEquals(1, cursor.columnCount)
        }
        assertEquals(10, upgraded.version)
        upgraded.rawQuery("SELECT result_code FROM outgoing_parts LIMIT 0", null).use { assertEquals(1, it.columnCount) }
    }
    @Test fun incomingSyncStateIsVisibleAndLocalDeleteIsScopedToOneRow() {
        store.saveIncoming("bKash", "payment message", 1000L)
        val before = store.incomingFilteredPage(1, 10, "", null, null).single()
        assertFalse(before.uploaded)
        store.markUploaded(listOf(before.id))
        val after = store.incomingFilteredPage(1, 10, "", null, null).single()
        assertTrue(after.uploaded)
        assertTrue(store.deleteIncomingLocalCopy(after.id))
        assertEquals(0, store.incomingCount())
    }

    @Test fun retryHistoryRecordsSubmissionAndMultipartOutcomeWithoutSmsBody() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 2)
        store.markPendingIntentRegistered("sms-1")
        store.markSubmitted("sms-1")
        store.recordPart("sms-1", 0, false, 1)
        store.recordPart("sms-1", 1, true, -1)
        assertTrue(store.partFailureReasons("sms-1").single().contains("insufficient balance is possible but not confirmed"))
        val history = store.attemptHistory("sms-1")
        assertTrue(history.any { it.event == "send_started" })
        assertTrue(history.any { it.event == "submitted_to_sim" })
        assertTrue(history.any { it.event == "part_callback" })
        assertTrue(history.any { it.event == "partial_delivery_review" })
        assertTrue(history.all { !it.detail.contains("test body") })
        assertFalse(store.isManuallyRetryable("sms-1"))
    }

    @Test fun duplicatePartCallbackDoesNotDuplicateFinalDeliveryEvent() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 1)
        store.markPendingIntentRegistered("sms-1")
        store.markSubmitted("sms-1")
        store.recordPart("sms-1", 0, true)
        store.recordPart("sms-1", 0, true)
        val history = store.attemptHistory("sms-1", 100)
        assertEquals(1, history.count { it.event == "delivery_success" })
        assertEquals(1, history.count { it.event == "part_callback" })
    }

    @Test fun modemFailureCodesAreReportedWithoutGuessingBalance() {
        queued()
        assertTrue(store.beginSending("sms-1"))
        store.prepareParts("sms-1", 2)
        store.markPendingIntentRegistered("sms-1")
        store.markSubmitted("sms-1")
        store.recordPart("sms-1", 0, false, 4)
        store.recordPart("sms-1", 1, false, 5)
        val reasons = store.partFailureReasons("sms-1")
        assertTrue(reasons.contains("No mobile service"))
        assertTrue(reasons.contains("SMS sending limit exceeded"))
    }

}

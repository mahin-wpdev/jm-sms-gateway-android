package com.jmbroadband.smsgateway

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateSignatureVerifierTest {
    @Test fun verifiesSignedChecksumAndRejectsTampering() {
        val loader = javaClass.classLoader!!
        val checksum = loader.getResourceAsStream("certs/update-checksum.txt")!!.use { it.readBytes() }
        val signature = loader.getResourceAsStream("certs/update-checksum.sig")!!.use { it.readBytes() }
        assertTrue(UpdateSignatureVerifier.verify(checksum, signature))
        assertFalse(UpdateSignatureVerifier.verify(checksum + byteArrayOf(0x20), signature))
    }
}

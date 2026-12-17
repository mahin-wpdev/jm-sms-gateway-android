package com.jmbroadband.smsgateway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

class CertificatePinsTest {
    private fun generatedSelfSignedCertificate(): X509Certificate {
        val stream = javaClass.classLoader!!.getResourceAsStream("certs/test-self-signed.pem")
            ?: error("Missing generated self-signed test certificate")
        return stream.use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
    }

    @Test fun currentVpsSpkiPinIsConfigured() {
        assertTrue(CertificatePins.configuredPins().contains(
            "BD5D08CCABDDBEE999768F4212C10A940C9BFCDED1ECB1D907A02562B1863069"
        ))
    }

    @Test fun matchesGeneratedSelfSignedCertificateBySpkiPin() {
        val certificate = generatedSelfSignedCertificate()
        val pin = CertificatePins.spkiSha256(certificate)
        assertEquals("5C4681C65B5BC637C0E430A64A20B3B1BB994E125E00E403A2F42313D15ACF07", pin)
        assertTrue(CertificatePins.matches(certificate, setOf(pin)))
        assertFalse(CertificatePins.matches(certificate, setOf("00".repeat(32))))
    }
}

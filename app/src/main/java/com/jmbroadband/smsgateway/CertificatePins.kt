package com.jmbroadband.smsgateway

import java.security.MessageDigest
import java.security.cert.X509Certificate

object CertificatePins {
    // Retained only as a migration bridge for already-installed builds using the leaf pin.
    private const val LEGACY_LEAF_SHA256 = "56118D6E76DB26C0CE4BEAFC8B946368169C950FD5686A9319432AE249215638"

    fun configuredPins(): Set<String> = setOf(
        BuildConfig.CERT_PIN_CURRENT,
        BuildConfig.CERT_PIN_BACKUP
    ).map(String::trim)
        .filter { it.matches(Regex("(?i)[0-9a-f]{64}")) }
        .map(String::uppercase)
        .toSet()

    fun spkiSha256(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256")
            .digest(certificate.publicKey.encoded)
            .joinToString("") { "%02X".format(it) }

    fun leafSha256(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256")
            .digest(certificate.encoded)
            .joinToString("") { "%02X".format(it) }

    fun matches(certificate: X509Certificate, pins: Set<String>): Boolean {
        val accepted = pins.map(String::uppercase).toSet()
        return spkiSha256(certificate) in accepted || leafSha256(certificate) == LEGACY_LEAF_SHA256
    }
}

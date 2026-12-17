package com.jmbroadband.smsgateway

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

object UpdateSignatureVerifier {
    private const val PUBLIC_KEY_BASE64 = """
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAmfHCmOX5xV2K+KkoQgIO
HqN5ChSwSwuebaFR2kFVle924XbWrJtne6L9dtW7m6XaSr+VMMwntHPRvBls99qg
cWK509BU6nlPioAWBwEpaD1ck4vPwENa9Ib9GYNxXVE06qoGsSw6UnBrr2NXm2Dd
cL/oJL2ebGgzsSj2qRQZQgZsQbCSCXbHWhbei7xcs6npy+r83j7E6fJJHNXlAfUJ
fkVdHiMg6P1gK0oNKLOPZYp47PRJ9jLQ0D7OAv2d4uawZCDtdiba0c3k3+rNlCDE
6zPPQ7XtMSNkjmjcAJQD5dXIVBRJiN83IXdg/mk2bGF1O8D1o6Zms4eFQaht/lsd
jQIDAQAB
"""

    fun verify(checksumFile: ByteArray, signatureBytes: ByteArray): Boolean {
        val encoded = PUBLIC_KEY_BASE64.filterNot(Char::isWhitespace)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(
            X509EncodedKeySpec(Base64.getDecoder().decode(encoded))
        )
        return Signature.getInstance("SHA256withRSA").run {
            initVerify(publicKey)
            update(checksumFile)
            verify(signatureBytes)
        }
    }
}

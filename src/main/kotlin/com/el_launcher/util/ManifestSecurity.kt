package com.el_launcher.util

import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

object ManifestSecurity {
    // Public Ed25519 key (safe to embed; private key never leaves the publisher machine)
    private const val PUBLIC_KEY_SPKI_BASE64 =
        "MCowBQYDK2VwAyEAk6sLlY0M6xYBYBSyunAdf4DgdiR7ixckMzrUixr5dUE="

    fun canonicalPayload(
        version: String,
        downloadUrl: String,
        coreSha256: String,
        libsSha256: String,
        libsWindowsSha256: String,
        changelog: String
    ): ByteArray {
        return listOf(
            version.trim(),
            downloadUrl.trim(),
            coreSha256.trim().lowercase(),
            libsSha256.trim().lowercase(),
            libsWindowsSha256.trim().lowercase(),
            changelog.replace("\r\n", "\n")
        ).joinToString("\n").toByteArray(Charsets.UTF_8)
    }

    fun verifySignature(
        version: String,
        downloadUrl: String,
        coreSha256: String,
        libsSha256: String,
        libsWindowsSha256: String,
        changelog: String,
        signatureBase64: String
    ): Boolean {
        if (signatureBase64.isBlank()) return false
        return try {
            val keyBytes = Base64.getDecoder().decode(PUBLIC_KEY_SPKI_BASE64)
            val pubKey = KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(keyBytes))
            val sigBytes = Base64.getDecoder().decode(signatureBase64.trim())
            val sig = Signature.getInstance("Ed25519")
            sig.initVerify(pubKey)
            sig.update(canonicalPayload(version, downloadUrl, coreSha256, libsSha256, libsWindowsSha256, changelog))
            sig.verify(sigBytes)
        } catch (_: Exception) {
            false
        }
    }
}

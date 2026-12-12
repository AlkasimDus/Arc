package com.nova.gms.assistant.diagnostics

import java.security.MessageDigest

/**
 * Signature helpers.
 *
 * We deliberately capture signatures (not the signer certificate's public
 * key, since that is only fully meaningful to an APK integrity verifier).
 * The values are displayed to the user so they can compare them against the
 * documented expected values in docs/verified-components.md.
 */
object SignatureHelper {
    fun sha256OfByteArray(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256HexOfSignature(sig: android.content.pm.Signature): String {
        return sha256OfByteArray(sig.toByteArray())
    }
}

/**
 * Optional on-device signature verification for a downloadable APK file.
 *
 * The app never silently downloads or installs anything; the file passed in
 * here comes from an explicit user-driven file picker.
 */
object SignatureVerifier {

    data class FileSignatureResult(
        val fileSizeBytes: Long,
        val sha256Hex: String,
        val expectedSha256Hex: String,
        val matches: Boolean,
    )

    fun sha256HexOfFile(bytes: ByteArray): String = SignatureHelper.sha256OfByteArray(bytes)

    fun verifyFileDigest(bytes: ByteArray, expectedSha256Hex: String): FileSignatureResult {
        val actual = sha256HexOfFile(bytes)
        return FileSignatureResult(bytes.size.toLong(), actual, expectedSha256Hex, actual.equals(expectedSha256Hex, ignoreCase = true))
    }
}

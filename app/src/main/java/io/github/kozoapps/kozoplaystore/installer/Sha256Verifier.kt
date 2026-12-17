package io.github.kozoapps.kozoplaystore.installer

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

sealed interface Sha256VerificationResult {
    data class Verified(val actualSha256: String) : Sha256VerificationResult
    data class Mismatch(val expectedSha256: String, val actualSha256: String) : Sha256VerificationResult
}

object Sha256Verifier {
    fun computeHex(file: File): String = file.inputStream().use { computeHex(it) }

    fun computeHex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString(separator = "") { byte ->
            "%02x".format(byte.toInt() and 0xFF)
        }
    }

    fun verify(file: File, expectedSha256: String): Sha256VerificationResult {
        val normalizedExpected = expectedSha256.trim().lowercase()
        val actual = computeHex(file)
        return if (actual == normalizedExpected) {
            Sha256VerificationResult.Verified(actual)
        } else {
            Sha256VerificationResult.Mismatch(
                expectedSha256 = normalizedExpected,
                actualSha256 = actual,
            )
        }
    }
}

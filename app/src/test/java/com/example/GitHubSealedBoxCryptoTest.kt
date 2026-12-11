package com.example

import com.example.core.security.GitHubSealedBoxCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom

class GitHubSealedBoxCryptoTest {

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.replace(" ", "").lowercase()
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    @Test
    fun `blake2b matches RFC 7693 test vector for abc`() {
        // RFC 7693 Appendix A: BLAKE2b-512("abc")
        val digest = GitHubSealedBoxCrypto.blake2b("abc".toByteArray(Charsets.US_ASCII), outLen = 64)
        val expectedHex = "ba80a53f981c4d0d6a2797b69f12f6e9" +
            "4c212f14685ac4b74b12bb6fdbffa2d1" +
            "7d87c5392aab792dc252d5de4533cc95" +
            "18d38aa8dbf1925ab92386edd4009923"
        assertEquals(expectedHex, bytesToHex(digest))
    }

    @Test
    fun `x25519 matches RFC 7748 section 6_1 Alice public key and shared secret`() {
        val aliceSk = hexToBytes("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val alicePkExpected = hexToBytes("8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a")
        val bobPk = hexToBytes("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        val sharedExpected = hexToBytes("4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742")

        val alicePkActual = GitHubSealedBoxCrypto.x25519PublicKeyFromSecret(aliceSk)
        assertArrayEquals(alicePkExpected, alicePkActual)

        val sharedActual = GitHubSealedBoxCrypto.x25519(aliceSk, bobPk)
        assertArrayEquals(sharedExpected, sharedActual)
    }

    @Test
    fun `sealToBase64 and unseal roundtrip recovers plaintext and rejects tampered ciphertext`() {
        val rng = SecureRandom()
        val recipientSk = ByteArray(32).also { rng.nextBytes(it) }
        val recipientPk = GitHubSealedBoxCrypto.x25519PublicKeyFromSecret(recipientSk)
        val recipientPkB64 = GitHubSealedBoxCrypto.encodeBase64(recipientPk)

        val secret = "sk-or-v1-test-encrypted-payload-9942"
        val sealedB64 = GitHubSealedBoxCrypto.sealToBase64(secret, recipientPkB64)
        val sealedBytes = GitHubSealedBoxCrypto.decodeBase64(sealedB64)

        // crypto_box_seal overhead = 32-byte ephemeral pk + 16-byte Poly1305 tag = 48 bytes
        assertEquals(secret.toByteArray(Charsets.UTF_8).size + 48, sealedBytes.size)

        val opened = GitHubSealedBoxCrypto.unseal(sealedBytes, recipientPk, recipientSk)
        assertEquals(secret, opened?.toString(Charsets.UTF_8))

        // Different seals produce different ciphertexts due to ephemeral key
        val secondSealed = GitHubSealedBoxCrypto.sealToBase64(secret, recipientPkB64)
        assertNotEquals(sealedB64, secondSealed)

        // Tampering with ciphertext fails Poly1305 verification
        val tampered = sealedBytes.copyOf()
        tampered[tampered.lastIndex] = (tampered.last().toInt() xor 0xFF).toByte()
        assertNull(GitHubSealedBoxCrypto.unseal(tampered, recipientPk, recipientSk))

        // Wrong recipient key fails
        val wrongSk = ByteArray(32).also { rng.nextBytes(it) }
        val wrongPk = GitHubSealedBoxCrypto.x25519PublicKeyFromSecret(wrongSk)
        assertTrue(GitHubSealedBoxCrypto.unseal(sealedBytes, wrongPk, wrongSk) == null)
    }
}

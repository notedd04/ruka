package com.example.core.security

import java.security.SecureRandom

/**
 * Pure-Kotlin LibSodium `crypto_box_seal` (X25519 + BLAKE2b-192 + HSalsa20 + XSalsa20-Poly1305)
 * for encrypting secrets against GitHub's Codespaces & Actions public-key endpoints on Android API 24+.
 */
object GitHubSealedBoxCrypto {

    private val SIGMA = byteArrayOf(
        'e'.code.toByte(), 'x'.code.toByte(), 'p'.code.toByte(), 'a'.code.toByte(),
        'n'.code.toByte(), 'd'.code.toByte(), ' '.code.toByte(), '3'.code.toByte(),
        '2'.code.toByte(), '-'.code.toByte(), 'b'.code.toByte(), 'y'.code.toByte(),
        't'.code.toByte(), 'e'.code.toByte(), ' '.code.toByte(), 'k'.code.toByte()
    )

    private val BASEPOINT_9 = ByteArray(32).apply { this[0] = 9 }
    private val ZERO_16 = ByteArray(16)

    fun sealToBase64(plaintext: String, recipientPublicKeyBase64: String): String {
        val pk = decodeBase64(recipientPublicKeyBase64.trim())
        require(pk.size == 32) { "GitHub public key must decode to 32 bytes (was ${pk.size})." }
        val sealed = seal(plaintext.toByteArray(Charsets.UTF_8), pk)
        return encodeBase64(sealed)
    }

    fun seal(
        message: ByteArray,
        recipientPublicKey: ByteArray,
        ephemeralSecretKeyOverride: ByteArray? = null
    ): ByteArray {
        require(recipientPublicKey.size == 32) { "Recipient public key must be 32 bytes." }
        val epkSk = if (ephemeralSecretKeyOverride != null) {
            require(ephemeralSecretKeyOverride.size == 32) { "Ephemeral secret key must be 32 bytes." }
            ephemeralSecretKeyOverride.copyOf()
        } else {
            ByteArray(32).also { SecureRandom().nextBytes(it) }
        }
        val epkPk = x25519(epkSk, BASEPOINT_9)
        val nonceInput = ByteArray(64)
        System.arraycopy(epkPk, 0, nonceInput, 0, 32)
        System.arraycopy(recipientPublicKey, 0, nonceInput, 32, 32)
        val nonce = blake2b(nonceInput, outLen = 24)

        val sharedKey = boxBeforeNm(recipientPublicKey, epkSk)
        val boxed = secretBoxEasy(message, nonce, sharedKey)

        epkSk.fill(0)
        sharedKey.fill(0)

        return ByteArray(32 + boxed.size).apply {
            System.arraycopy(epkPk, 0, this, 0, 32)
            System.arraycopy(boxed, 0, this, 32, boxed.size)
        }
    }

    fun unseal(
        sealed: ByteArray,
        recipientPublicKey: ByteArray,
        recipientSecretKey: ByteArray
    ): ByteArray? {
        if (sealed.size < 48 || recipientPublicKey.size != 32 || recipientSecretKey.size != 32) return null
        val epkPk = sealed.copyOfRange(0, 32)
        val boxed = sealed.copyOfRange(32, sealed.size)
        val nonceInput = ByteArray(64)
        System.arraycopy(epkPk, 0, nonceInput, 0, 32)
        System.arraycopy(recipientPublicKey, 0, nonceInput, 32, 32)
        val nonce = blake2b(nonceInput, outLen = 24)
        val sharedKey = boxBeforeNm(epkPk, recipientSecretKey)
        return try {
            secretBoxOpenEasy(boxed, nonce, sharedKey)
        } finally {
            sharedKey.fill(0)
        }
    }

    // ---- Key exchange & SecretBox (TweetNaCl compatible) ----

    internal fun x25519PublicKeyFromSecret(secretKey: ByteArray): ByteArray {
        require(secretKey.size == 32)
        return x25519(secretKey, BASEPOINT_9)
    }

    internal fun x25519(scalar: ByteArray, point: ByteArray): ByteArray {
        require(scalar.size == 32 && point.size == 32)
        val z = ByteArray(32)
        System.arraycopy(scalar, 0, z, 0, 32)
        z[0] = (z[0].toInt() and 248).toByte()
        z[31] = ((z[31].toInt() and 127) or 64).toByte()

        val x = LongArray(80)
        val a = LongArray(16)
        val b = LongArray(16)
        val c = LongArray(16)
        val d = LongArray(16)
        val e = LongArray(16)
        val f = LongArray(16)

        unpack25519(x, point)
        for (i in 0 until 16) {
            b[i] = x[i]
            d[i] = 0
            a[i] = 0
            c[i] = 0
        }
        a[0] = 1
        d[0] = 1

        for (i in 254 downTo 0) {
            val r = (z[i ushr 3].toInt() ushr (i and 7)) and 1
            sel25519(a, b, r)
            sel25519(c, d, r)
            add25519(e, a, c)
            sub25519(a, a, c)
            add25519(c, b, d)
            sub25519(b, b, d)
            mul25519(d, e, e)
            mul25519(f, a, a)
            mul25519(a, c, a)
            mul25519(c, b, e)
            add25519(e, a, c)
            sub25519(a, a, c)
            mul25519(b, a, a)
            sub25519(c, d, f)
            mul25519(a, c, _121665)
            add25519(a, a, d)
            mul25519(c, c, a)
            mul25519(a, d, f)
            mul25519(d, b, x)
            mul25519(b, e, e)
            sel25519(a, b, r)
            sel25519(c, d, r)
        }
        for (i in 0 until 16) {
            x[i + 16] = a[i]
            x[i + 32] = c[i]
            x[i + 48] = b[i]
            x[i + 64] = d[i]
        }
        val invC = LongArray(16)
        inv25519(invC, c)
        val outLimbs = LongArray(16)
        mul25519(outLimbs, a, invC)
        val out = ByteArray(32)
        pack25519(out, outLimbs)
        return out
    }

    private fun boxBeforeNm(pk: ByteArray, sk: ByteArray): ByteArray {
        val shared = x25519(sk, pk)
        return hsalsa20(ZERO_16, shared, SIGMA).also { shared.fill(0) }
    }

    private fun secretBoxEasy(message: ByteArray, nonce24: ByteArray, key32: ByteArray): ByteArray {
        val paddedLen = 32 + message.size
        val plain = ByteArray(paddedLen)
        System.arraycopy(message, 0, plain, 32, message.size)
        val boxed = ByteArray(paddedLen)
        xsalsa20Xor(boxed, plain, nonce24, key32)
        val tag = poly1305(
            data = boxed,
            offset = 32,
            length = message.size,
            key32 = boxed // first 32 bytes of Block 0 are the Poly1305 one-time key
        )
        return ByteArray(16 + message.size).apply {
            System.arraycopy(tag, 0, this, 0, 16)
            System.arraycopy(boxed, 32, this, 16, message.size)
        }
    }

    private fun secretBoxOpenEasy(boxed: ByteArray, nonce24: ByteArray, key32: ByteArray): ByteArray? {
        if (boxed.size < 16) return null
        val cLen = boxed.size - 16
        val streamBuf = ByteArray(32 + cLen)
        val zeroPlain = ByteArray(32 + cLen)
        xsalsa20Xor(streamBuf, zeroPlain, nonce24, key32)
        val otk = streamBuf.copyOfRange(0, 32)
        val expectedTag = poly1305(boxed, 16, cLen, otk)
        var diff = 0
        for (i in 0 until 16) {
            diff = diff or ((expectedTag[i].toInt() and 0xFF) xor (boxed[i].toInt() and 0xFF))
        }
        if (diff != 0) return null
        val out = ByteArray(cLen)
        for (i in 0 until cLen) {
            out[i] = ((boxed[16 + i].toInt() and 0xFF) xor (streamBuf[32 + i].toInt() and 0xFF)).toByte()
        }
        return out
    }

    private fun xsalsa20Xor(out: ByteArray, input: ByteArray, nonce24: ByteArray, key32: ByteArray) {
        val subkey = hsalsa20(nonce24.copyOfRange(0, 16), key32, SIGMA)
        val salsaNonce = ByteArray(16)
        System.arraycopy(nonce24, 16, salsaNonce, 0, 8) // bytes 8..15 start at 0 counter
        var remaining = input.size
        var offset = 0
        val block = ByteArray(64)
        while (remaining > 0) {
            salsa20Core(block, salsaNonce, subkey, SIGMA)
            val take = minOf(64, remaining)
            for (i in 0 until take) {
                out[offset + i] = ((input[offset + i].toInt() and 0xFF) xor (block[i].toInt() and 0xFF)).toByte()
            }
            var u = 1
            for (i in 8 until 16) {
                u += salsaNonce[i].toInt() and 0xFF
                salsaNonce[i] = u.toByte()
                u = u ushr 8
            }
            offset += take
            remaining -= take
        }
        subkey.fill(0)
    }

    private fun hsalsa20(in16: ByteArray, key32: ByteArray, sigma16: ByteArray): ByteArray {
        val x = IntArray(16)
        x[0] = le32(sigma16, 0)
        x[1] = le32(key32, 0)
        x[2] = le32(key32, 4)
        x[3] = le32(key32, 8)
        x[4] = le32(key32, 12)
        x[5] = le32(sigma16, 4)
        x[6] = le32(in16, 0)
        x[7] = le32(in16, 4)
        x[8] = le32(in16, 8)
        x[9] = le32(in16, 12)
        x[10] = le32(sigma16, 8)
        x[11] = le32(key32, 16)
        x[12] = le32(key32, 20)
        x[13] = le32(key32, 24)
        x[14] = le32(key32, 28)
        x[15] = le32(sigma16, 12)

        for (round in 0 until 10) {
            salsaQuarterRounds(x)
        }
        val out = ByteArray(32)
        storeLe32(out, 0, x[0])
        storeLe32(out, 4, x[5])
        storeLe32(out, 8, x[10])
        storeLe32(out, 12, x[15])
        storeLe32(out, 16, x[6])
        storeLe32(out, 20, x[7])
        storeLe32(out, 24, x[8])
        storeLe32(out, 28, x[9])
        return out
    }

    private fun salsa20Core(out64: ByteArray, in16: ByteArray, key32: ByteArray, sigma16: ByteArray) {
        val x = IntArray(16)
        val orig = IntArray(16)
        x[0] = le32(sigma16, 0)
        x[1] = le32(key32, 0)
        x[2] = le32(key32, 4)
        x[3] = le32(key32, 8)
        x[4] = le32(key32, 12)
        x[5] = le32(sigma16, 4)
        x[6] = le32(in16, 0)
        x[7] = le32(in16, 4)
        x[8] = le32(in16, 8)
        x[9] = le32(in16, 12)
        x[10] = le32(sigma16, 8)
        x[11] = le32(key32, 16)
        x[12] = le32(key32, 20)
        x[13] = le32(key32, 24)
        x[14] = le32(key32, 28)
        x[15] = le32(sigma16, 12)
        System.arraycopy(x, 0, orig, 0, 16)

        for (round in 0 until 10) {
            salsaQuarterRounds(x)
        }
        for (i in 0 until 16) {
            storeLe32(out64, i * 4, x[i] + orig[i])
        }
    }

    private fun salsaQuarterRounds(x: IntArray) {
        x[4] = x[4] xor Integer.rotateLeft(x[0] + x[12], 7)
        x[8] = x[8] xor Integer.rotateLeft(x[4] + x[0], 9)
        x[12] = x[12] xor Integer.rotateLeft(x[8] + x[4], 13)
        x[0] = x[0] xor Integer.rotateLeft(x[12] + x[8], 18)

        x[9] = x[9] xor Integer.rotateLeft(x[5] + x[1], 7)
        x[13] = x[13] xor Integer.rotateLeft(x[9] + x[5], 9)
        x[1] = x[1] xor Integer.rotateLeft(x[13] + x[9], 13)
        x[5] = x[5] xor Integer.rotateLeft(x[1] + x[13], 18)

        x[14] = x[14] xor Integer.rotateLeft(x[10] + x[6], 7)
        x[2] = x[2] xor Integer.rotateLeft(x[14] + x[10], 9)
        x[6] = x[6] xor Integer.rotateLeft(x[2] + x[14], 13)
        x[10] = x[10] xor Integer.rotateLeft(x[6] + x[2], 18)

        x[3] = x[3] xor Integer.rotateLeft(x[15] + x[11], 7)
        x[7] = x[7] xor Integer.rotateLeft(x[3] + x[15], 9)
        x[11] = x[11] xor Integer.rotateLeft(x[7] + x[3], 13)
        x[15] = x[15] xor Integer.rotateLeft(x[11] + x[7], 18)

        x[1] = x[1] xor Integer.rotateLeft(x[0] + x[3], 7)
        x[2] = x[2] xor Integer.rotateLeft(x[1] + x[0], 9)
        x[3] = x[3] xor Integer.rotateLeft(x[2] + x[1], 13)
        x[0] = x[0] xor Integer.rotateLeft(x[3] + x[2], 18)

        x[6] = x[6] xor Integer.rotateLeft(x[5] + x[4], 7)
        x[7] = x[7] xor Integer.rotateLeft(x[6] + x[5], 9)
        x[4] = x[4] xor Integer.rotateLeft(x[7] + x[6], 13)
        x[5] = x[5] xor Integer.rotateLeft(x[4] + x[7], 18)

        x[11] = x[11] xor Integer.rotateLeft(x[10] + x[9], 7)
        x[8] = x[8] xor Integer.rotateLeft(x[11] + x[10], 9)
        x[9] = x[9] xor Integer.rotateLeft(x[8] + x[11], 13)
        x[10] = x[10] xor Integer.rotateLeft(x[9] + x[8], 18)

        x[12] = x[12] xor Integer.rotateLeft(x[15] + x[14], 7)
        x[13] = x[13] xor Integer.rotateLeft(x[12] + x[15], 9)
        x[14] = x[14] xor Integer.rotateLeft(x[13] + x[12], 13)
        x[15] = x[15] xor Integer.rotateLeft(x[14] + x[13], 18)
    }

    // ---- Poly1305 (TweetNaCl 17-byte-limb mod 2^130-5) ----

    private val POLY_MINUSP = intArrayOf(5, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 252)

    internal fun poly1305(data: ByteArray, offset: Int, length: Int, key32: ByteArray): ByteArray {
        val r = IntArray(17)
        val h = IntArray(17)
        val c = IntArray(17)
        val g = IntArray(17)

        for (j in 0 until 16) r[j] = key32[j].toInt() and 0xFF
        r[3] = r[3] and 15
        r[4] = r[4] and 252
        r[7] = r[7] and 15
        r[8] = r[8] and 252
        r[11] = r[11] and 15
        r[12] = r[12] and 252
        r[15] = r[15] and 15
        r[16] = 0

        var pos = offset
        var n = length
        while (n > 0) {
            c.fill(0)
            val take = minOf(16, n)
            for (j in 0 until take) c[j] = data[pos + j].toInt() and 0xFF
            c[take] = 1
            pos += take
            n -= take

            polyAdd(h, c)

            val hr = IntArray(17)
            for (i in 0 until 17) {
                var u = 0
                for (j in 0..i) u += h[j] * r[i - j]
                for (j in (i + 1) until 17) u += 320 * h[j] * r[i + 17 - j]
                hr[i] = u
            }
            System.arraycopy(hr, 0, h, 0, 17)
            polySqueeze(h)
        }

        polyFreeze(h)
        for (j in 0 until 16) c[j] = key32[j + 16].toInt() and 0xFF
        c[16] = 0
        polyAdd(h, c)
        return ByteArray(16) { h[it].toByte() }
    }

    private fun polyAdd(h: IntArray, c: IntArray) {
        var u = 0
        for (j in 0 until 17) {
            u += h[j] + c[j]
            h[j] = u and 255
            u = u ushr 8
        }
    }

    private fun polySqueeze(h: IntArray) {
        var u = 0
        for (j in 0 until 16) {
            u += h[j]
            h[j] = u and 255
            u = u ushr 8
        }
        u += h[16]
        h[16] = u and 3
        u = 5 * (u ushr 2)
        for (j in 0 until 16) {
            u += h[j]
            h[j] = u and 255
            u = u ushr 8
        }
        h[16] += u
    }

    private fun polyFreeze(h: IntArray) {
        val horig = h.copyOf()
        polyAdd(h, POLY_MINUSP)
        val negative = -((h[16] ushr 7) and 1)
        for (j in 0 until 17) {
            h[j] = h[j] xor (negative and (horig[j] xor h[j]))
        }
    }

    // ---- BLAKE2b (RFC 7693) ----

    private val BLAKE2B_IV = longArrayOf(
        0x6a09e667f3bcc908L, -0x4498517a7b3558c5L, // 0xbb67ae8584caa73b
        0x3c6ef372fe94f82bL, -0x5ab00ac5a0e2c90fL, // 0xa54ff53a5f1d36f1
        0x510e527fade682d1L, -0x64fa9773d4c193e1L, // 0x9b05688c2b3e6c1f
        0x1f83d9abfb41bd6bL, 0x5be0cd19137e2179L
    )

    private val BLAKE2B_SIGMA = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
        intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
        intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
        intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
        intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
        intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
        intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
        intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
        intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0),
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3)
    )

    internal fun blake2b(input: ByteArray, outLen: Int = 24): ByteArray {
        require(outLen in 1..64)
        val h = BLAKE2B_IV.copyOf()
        h[0] = h[0] xor (0x01010000L or outLen.toLong())

        var offset = 0
        var remaining = input.size
        var t0 = 0L
        var t1 = 0L
        val block = ByteArray(128)

        while (remaining > 128) {
            System.arraycopy(input, offset, block, 0, 128)
            val prevT0 = t0
            t0 += 128L
            if (java.lang.Long.compareUnsigned(t0, prevT0) < 0) t1++
            blake2bCompress(h, block, t0, t1, last = false)
            offset += 128
            remaining -= 128
        }

        block.fill(0)
        if (remaining > 0) {
            System.arraycopy(input, offset, block, 0, remaining)
        }
        val prevT0 = t0
        t0 += remaining.toLong()
        if (java.lang.Long.compareUnsigned(t0, prevT0) < 0) t1++
        blake2bCompress(h, block, t0, t1, last = true)

        val out = ByteArray(outLen)
        for (i in 0 until outLen) {
            out[i] = ((h[i ushr 3] ushr (8 * (i and 7))) and 0xFF).toByte()
        }
        return out
    }

    private fun blake2bCompress(h: LongArray, block: ByteArray, t0: Long, t1: Long, last: Boolean) {
        val m = LongArray(16) { idx -> le64(block, idx * 8) }
        val v = LongArray(16)
        System.arraycopy(h, 0, v, 0, 8)
        System.arraycopy(BLAKE2B_IV, 0, v, 8, 8)
        v[12] = v[12] xor t0
        v[13] = v[13] xor t1
        if (last) v[14] = v[14].inv()

        for (r in 0 until 12) {
            val s = BLAKE2B_SIGMA[r]
            g(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
            g(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
            g(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
            g(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
            g(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
            g(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
            g(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
            g(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
        }
        for (i in 0 until 8) {
            h[i] = h[i] xor v[i] xor v[i + 8]
        }
    }

    private fun g(v: LongArray, a: Int, b: Int, c: Int, d: Int, x: Long, y: Long) {
        v[a] = v[a] + v[b] + x
        v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 32)
        v[c] = v[c] + v[d]
        v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 24)
        v[a] = v[a] + v[b] + y
        v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 16)
        v[c] = v[c] + v[d]
        v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 63)
    }

    // ---- Field GF(2^255 - 19) ----

    private val _121665 = longArrayOf(0xDB41, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)

    private fun car25519(o: LongArray) {
        for (i in 0 until 16) {
            o[i] += 1L shl 16
            val c = o[i] shr 16
            o[(i + 1) * (if (i < 15) 1 else 0)] += c - 1L + (37L * (c - 1L) * (if (i == 15) 1 else 0))
            o[i] -= c shl 16
        }
    }

    private fun sel25519(p: LongArray, q: LongArray, b: Int) {
        val c = -(b.toLong())
        for (i in 0 until 16) {
            val t = c and (p[i] xor q[i])
            p[i] = p[i] xor t
            q[i] = q[i] xor t
        }
    }

    private fun pack25519(o: ByteArray, n: LongArray) {
        val m = LongArray(16)
        val t = n.copyOf(16)
        car25519(t)
        car25519(t)
        car25519(t)
        for (j in 0 until 2) {
            m[0] = t[0] - 0xffedL
            for (i in 1 until 15) {
                m[i] = t[i] - 0xffffL - ((m[i - 1] shr 16) and 1L)
                m[i - 1] = m[i - 1] and 0xffffL
            }
            m[15] = t[15] - 0x7fffL - ((m[14] shr 16) and 1L)
            val b = ((m[15] shr 16) and 1L).toInt()
            m[14] = m[14] and 0xffffL
            sel25519(t, m, 1 - b)
        }
        for (i in 0 until 16) {
            o[2 * i] = (t[i] and 0xffL).toByte()
            o[2 * i + 1] = ((t[i] shr 8) and 0xffL).toByte()
        }
    }

    private fun unpack25519(o: LongArray, n: ByteArray) {
        for (i in 0 until 16) {
            o[i] = (n[2 * i].toInt() and 0xFF).toLong() + ((n[2 * i + 1].toInt() and 0xFF).toLong() shl 8)
        }
        o[15] = o[15] and 0x7fffL
    }

    private fun add25519(o: LongArray, a: LongArray, b: LongArray) {
        for (i in 0 until 16) o[i] = a[i] + b[i]
    }

    private fun sub25519(o: LongArray, a: LongArray, b: LongArray) {
        for (i in 0 until 16) o[i] = a[i] - b[i]
    }

    private fun mul25519(o: LongArray, a: LongArray, b: LongArray) {
        val t = LongArray(31)
        for (i in 0 until 16) {
            for (j in 0 until 16) {
                t[i + j] += a[i] * b[j]
            }
        }
        for (i in 0 until 15) t[i] += 38L * t[i + 16]
        for (i in 0 until 16) o[i] = t[i]
        car25519(o)
        car25519(o)
    }

    private fun sqr25519(o: LongArray, a: LongArray) = mul25519(o, a, a)

    private fun inv25519(o: LongArray, i: LongArray) {
        val c = i.copyOf(16)
        for (a in 253 downTo 0) {
            sqr25519(c, c)
            if (a != 2 && a != 4) mul25519(c, c, i)
        }
        System.arraycopy(c, 0, o, 0, 16)
    }

    // ---- Little-endian & pure-Kotlin Base64 helpers (API 24+ safe) ----

    private fun le32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or
            ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or
            ((b[off + 3].toInt() and 0xFF) shl 24)

    private fun storeLe32(b: ByteArray, off: Int, v: Int) {
        b[off] = v.toByte()
        b[off + 1] = (v ushr 8).toByte()
        b[off + 2] = (v ushr 16).toByte()
        b[off + 3] = (v ushr 24).toByte()
    }

    private fun le64(b: ByteArray, off: Int): Long {
        var r = 0L
        for (i in 0 until 8) {
            r = r or ((b[off + i].toLong() and 0xFFL) shl (8 * i))
        }
        return r
    }

    private const val B64_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val B64_INV = IntArray(128) { -1 }.apply {
        B64_ALPHABET.forEachIndexed { idx, ch -> this[ch.code] = idx }
    }

    fun encodeBase64(data: ByteArray): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val has1 = i + 1 < data.size
            val has2 = i + 2 < data.size
            val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0
            val triplet = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(B64_ALPHABET[(triplet ushr 18) and 0x3F])
            sb.append(B64_ALPHABET[(triplet ushr 12) and 0x3F])
            sb.append(if (has1) B64_ALPHABET[(triplet ushr 6) and 0x3F] else '=')
            sb.append(if (has2) B64_ALPHABET[triplet and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun decodeBase64(encoded: String): ByteArray {
        val clean = encoded.filter { !it.isWhitespace() }
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 == 0) { "Invalid Base64 length" }
        val pad = clean.takeLast(2).count { it == '=' }
        val out = ByteArray((clean.length / 4) * 3 - pad)
        var outIdx = 0
        var i = 0
        while (i < clean.length) {
            val c0 = B64_INV.getOrElse(clean[i].code) { -1 }
            val c1 = B64_INV.getOrElse(clean[i + 1].code) { -1 }
            val c2 = if (clean[i + 2] == '=') 0 else B64_INV.getOrElse(clean[i + 2].code) { -1 }
            val c3 = if (clean[i + 3] == '=') 0 else B64_INV.getOrElse(clean[i + 3].code) { -1 }
            require(c0 >= 0 && c1 >= 0 && c2 >= 0 && c3 >= 0) { "Invalid Base64 character" }
            val triplet = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIdx < out.size) out[outIdx++] = ((triplet ushr 16) and 0xFF).toByte()
            if (outIdx < out.size) out[outIdx++] = ((triplet ushr 8) and 0xFF).toByte()
            if (outIdx < out.size) out[outIdx++] = (triplet and 0xFF).toByte()
            i += 4
        }
        return out
    }
}

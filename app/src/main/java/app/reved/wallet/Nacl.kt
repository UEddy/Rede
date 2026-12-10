package app.reved.wallet

import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.ParametersWithIV
import org.bouncycastle.math.ec.rfc7748.X25519
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom

/** Base58 (Bitcoin alphabet), the text form Solana and Phantom use for keys, nonces and signatures. */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val FIFTY_EIGHT = BigInteger.valueOf(58)

    fun encode(bytes: ByteArray): String {
        var n = BigInteger(1, bytes)
        val out = StringBuilder()
        while (n.signum() > 0) {
            val (q, r) = n.divideAndRemainder(FIFTY_EIGHT)
            out.append(ALPHABET[r.toInt()])
            n = q
        }
        for (b in bytes) if (b.toInt() == 0) out.append('1') else break
        return out.reverse().toString()
    }

    fun decode(text: String): ByteArray {
        var n = BigInteger.ZERO
        for (c in text) {
            val digit = ALPHABET.indexOf(c)
            require(digit >= 0) { "Not base58" }
            n = n.multiply(FIFTY_EIGHT).add(BigInteger.valueOf(digit.toLong()))
        }
        val body = n.toByteArray().let { if (it.size > 1 && it[0].toInt() == 0) it.copyOfRange(1, it.size) else it }
        val zeros = text.takeWhile { it == '1' }.length
        return if (n.signum() == 0) ByteArray(zeros) else ByteArray(zeros) + body
    }
}

/**
 * NaCl `box` (X25519 + XSalsa20-Poly1305), byte-compatible with tweetnacl, which Phantom's
 * deeplink protocol uses to encrypt everything it sends back to an app.
 */
object NaclBox {
    class KeyPair(val publicKey: ByteArray, val secretKey: ByteArray)

    private val random = SecureRandom()

    fun keyPair(): KeyPair {
        val sk = ByteArray(32).also { random.nextBytes(it) }
        return keyPair(sk)
    }

    fun keyPair(secretKey: ByteArray): KeyPair {
        val pk = ByteArray(32)
        X25519.scalarMultBase(secretKey, 0, pk, 0)
        return KeyPair(pk, secretKey.copyOf())
    }

    fun nonce(): ByteArray = ByteArray(24).also { random.nextBytes(it) }

    /** `nacl.box.before`: the shared key both sides derive from their own secret and the other's public key. */
    fun sharedKey(theirPublic: ByteArray, mySecret: ByteArray): ByteArray {
        val dh = ByteArray(32)
        check(X25519.calculateAgreement(mySecret, 0, theirPublic, 0, dh, 0)) { "Bad public key" }
        return hsalsa20(dh, ByteArray(16))
    }

    /** `nacl.box.after`: returns 16-byte tag followed by the ciphertext. */
    fun seal(message: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        val engine = XSalsa20Engine().apply { init(true, ParametersWithIV(KeyParameter(key), nonce)) }
        val polyKey = ByteArray(32).also { engine.processBytes(ByteArray(32), 0, 32, it, 0) }
        val cipher = ByteArray(message.size).also { engine.processBytes(message, 0, message.size, it, 0) }
        return tag(polyKey, cipher) + cipher
    }

    /** `nacl.box.open.after`, or null when the box was tampered with or the key is wrong. */
    fun open(box: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray? {
        if (box.size < 16) return null
        val engine = XSalsa20Engine().apply { init(false, ParametersWithIV(KeyParameter(key), nonce)) }
        val polyKey = ByteArray(32).also { engine.processBytes(ByteArray(32), 0, 32, it, 0) }
        val cipher = box.copyOfRange(16, box.size)
        if (!MessageDigest.isEqual(tag(polyKey, cipher), box.copyOfRange(0, 16))) return null
        return ByteArray(cipher.size).also { engine.processBytes(cipher, 0, cipher.size, it, 0) }
    }

    private fun tag(polyKey: ByteArray, data: ByteArray): ByteArray {
        val mac = Poly1305().apply { init(KeyParameter(polyKey)); update(data, 0, data.size) }
        return ByteArray(16).also { mac.doFinal(it, 0) }
    }

    /** HSalsa20 core with the "expand 32-byte k" constants, as in crypto_core_hsalsa20. */
    internal fun hsalsa20(key: ByteArray, input: ByteArray): ByteArray {
        fun word(b: ByteArray, i: Int) =
            (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or
                ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)
        val x = intArrayOf(
            0x61707865, word(key, 0), word(key, 4), word(key, 8),
            word(key, 12), 0x3320646e, word(input, 0), word(input, 4),
            word(input, 8), word(input, 12), 0x79622d32, word(key, 16),
            word(key, 20), word(key, 24), word(key, 28), 0x6b206574,
        )
        fun qr(a: Int, b: Int, c: Int, d: Int) {
            x[b] = x[b] xor Integer.rotateLeft(x[a] + x[d], 7)
            x[c] = x[c] xor Integer.rotateLeft(x[b] + x[a], 9)
            x[d] = x[d] xor Integer.rotateLeft(x[c] + x[b], 13)
            x[a] = x[a] xor Integer.rotateLeft(x[d] + x[c], 18)
        }
        repeat(10) {
            qr(0, 4, 8, 12); qr(5, 9, 13, 1); qr(10, 14, 2, 6); qr(15, 3, 7, 11)
            qr(0, 1, 2, 3); qr(5, 6, 7, 4); qr(10, 11, 8, 9); qr(15, 12, 13, 14)
        }
        val out = ByteArray(32)
        intArrayOf(0, 5, 10, 15, 6, 7, 8, 9).forEachIndexed { i, w ->
            for (j in 0 until 4) out[i * 4 + j] = (x[w] ushr (8 * j)).toByte()
        }
        return out
    }
}

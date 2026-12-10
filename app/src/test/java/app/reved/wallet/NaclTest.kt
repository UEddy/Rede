package app.reved.wallet

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reference values come from PyNaCl (libsodium), the same box Phantom's tweetnacl produces. */
class NaclTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val dapp = NaclBox.keyPair(ByteArray(32) { (it + 1).toByte() })
    private val phantom = NaclBox.keyPair(ByteArray(32) { (it + 101).toByte() })
    private val nonce = ByteArray(24) { (it + 200).toByte() }

    @Test fun publicKeysMatchLibsodium() {
        assertEquals("WpSggvhoqoVW4XJvfjsB52dvVunYSQWrz6XiuMQVsCf", Base58.encode(dapp.publicKey))
        assertEquals("6rvZvM15TRkYozYPXwXPiAMFpXPmiVoTPtCT6uqSLd1X", Base58.encode(phantom.publicKey))
    }

    @Test fun sharedKeyMatchesBoxBeforenm() {
        val expected = hex("72da8bbbf5a0760cea2a1d1f2c5f19d54f292f8e7a1dd292b7a86a567ceabc69")
        assertArrayEquals(expected, NaclBox.sharedKey(phantom.publicKey, dapp.secretKey))
        assertArrayEquals(expected, NaclBox.sharedKey(dapp.publicKey, phantom.secretKey))
    }

    @Test fun naclSpecVector() {
        // crypto_box_beforenm test vector from the NaCl distribution (Alice's secret, Bob's public key).
        val aliceSk = hex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a")
        val bobPk = hex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f")
        assertArrayEquals(hex("1b27556473e985d462cd51197a9a46c76009549eac6474f206c4ee0844f68389"), NaclBox.sharedKey(bobPk, aliceSk))
    }

    @Test fun opensAPhantomStyleReply() {
        val data = Base58.decode("LVB7UWmtroEWte1hVG82osZ4sKJ6GUuLqJFvaVMnwk1sjGKXQJ3jaoHtRB5NSrGfTuAo7Ap2JEWhfTpaeJRxCuQfsZSa1NHVyxXK7TaxkEMr5w38dYs7m6SUMyNZu3hq4MT")
        assertEquals(Base58.encode(nonce), "KJft8f661xPqD6M5oHmn7U42LTwaLKMug")
        val key = NaclBox.sharedKey(phantom.publicKey, dapp.secretKey)
        val plain = NaclBox.open(data, nonce, key)!!.decodeToString()
        assertEquals("""{"public_key": "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU", "session": "abc"}""", plain)
        // Sealing the same text with the same nonce gives the same bytes, so Phantom can read what we send.
        assertArrayEquals(data, NaclBox.seal(plain.encodeToByteArray(), nonce, key))
    }

    @Test fun rejectsTamperedReplies() {
        val key = NaclBox.sharedKey(phantom.publicKey, dapp.secretKey)
        val box = NaclBox.seal("hello".encodeToByteArray(), nonce, key)
        box[box.size - 1] = (box.last().toInt() xor 1).toByte()
        assertNull(NaclBox.open(box, nonce, key))
    }

    @Test fun base58RoundTripsLeadingZeros() {
        val bytes = byteArrayOf(0, 0, 1, 2, 3, -1)
        assertArrayEquals(bytes, Base58.decode(Base58.encode(bytes)))
        assertEquals("11", Base58.encode(byteArrayOf(0, 0)))
    }
}

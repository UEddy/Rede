package app.reved.chat

import app.reved.net.PlatformResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChatScannerTest {
    private fun result(verdict: String, age: Int?) = PlatformResult(
        verdict, "", "binance-support.net", emptyList(), null, null, null, "Binance", "binance.com", age, 0,
    )

    @Test
    fun `finds the links worth checking and skips everyday sites`() {
        assertEquals(
            listOf("binance-support.net", "t.me"),
            ChatScanner.domainsToCheck("Verify at https://www.binance-support.net/verify, video youtube.com/watch?v=1, group t.me/joinchat"),
        )
        assertEquals(emptyList<String>(), ChatScanner.domainsToCheck("Price is 182.40 and 3.5 today"))
    }

    @Test
    fun `warns on imitations always, and on new unknown sites only in crypto talk`() {
        assertNotNull(ChatScanner.linkAlert(result("impersonation", 182), cryptoTalk = false))
        assertNotNull(ChatScanner.linkAlert(result("not_tracked", 20), cryptoTalk = true))
        assertNull(ChatScanner.linkAlert(result("not_tracked", 20), cryptoTalk = false))
        assertNull(ChatScanner.linkAlert(result("not_tracked", 3000), cryptoTalk = true))
        assertNull(ChatScanner.linkAlert(result("known_exchange", 5000), cryptoTalk = true))
    }
}

package app.reved.chat

import app.reved.net.PlatformResult
import app.reved.net.TokenCheck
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
        // A brand's name on an address that may or may not be the brand's: amber, and only in crypto talk.
        assertEquals(
            "binance-support.net uses Binance's name, but isn't binance.com.",
            ChatScanner.linkAlert(result("lookalike", null), cryptoTalk = true),
        )
        assertNull(ChatScanner.linkAlert(result("lookalike", null), cryptoTalk = false))
    }

    @Test
    fun `a pushed coin quoted far from its live price is worth an alert`() {
        val gro = TokenCheck("7xKX", "caution", "Young coin", "GRO", "Grow", emptyList(), priceUsd = 0.0041)
        assertEquals(
            "The message says \$0.012. CoinGecko's pools have \$GRO at \$0.0041, 2.9 times lower.",
            ChatScanner.tokenPriceGap("Get \$GRO at 0.012 USDT before it lists", gro),
        )
        assertNull(ChatScanner.tokenPriceGap("Get \$GRO now at 0.0045 USDT", gro))
        assertNull(ChatScanner.tokenPriceGap("Get \$GRO at 0.012 USDT", gro.copy(priceUsd = null)))
    }

    @Test
    fun `a wallet address is flagged only when it looks like a collection wallet`() {
        val wallet = TokenCheck("9wFF", "wallet", "A wallet, not a token.", null, null, emptyList())
        assertEquals(true, wallet.isWallet)
        assertEquals(false, wallet.risky)
        assertEquals(false, wallet.copy(verdict = "wallet_caution").risky)
        assertEquals(true, wallet.copy(verdict = "wallet_risky").risky)
        assertEquals(false, TokenCheck("7xKX", "caution", "Young coin", "GRO", "Grow", emptyList()).isWallet)
    }

    @Test
    fun onlyLinksAddressesAndOffersCanBeChecked() {
        assertEquals(true, ChatScanner.checkable("binance-support.net"))
        assertEquals(true, ChatScanner.checkable("JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4"))
        assertEquals(true, ChatScanner.checkable("Selling SKR at $0.006 each, OTC, 50k minimum"))
        // A slow scam's friendly line: nothing for Check to look at.
        assertEquals(false, ChatScanner.checkable("My uncle works at a trading firm, he taught me a lot about crypto"))
        assertEquals(false, ChatScanner.checkable(null))
    }
}

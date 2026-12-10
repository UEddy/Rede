package app.reved.chat

import app.reved.chat.PressureRules.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressureRulesTest {
    private fun kinds(t: String) = PressureRules.check(t)?.kinds.orEmpty()

    @Test fun scamScriptsAreCaught() {
        assertTrue(Kind.SecretPhrase in kinds("Hello, this is Phantom support. Please share your 12 words so we can restore access"))
        assertTrue(Kind.RemoteAccess in kinds("To fix the issue, download AnyDesk and send me the code"))
        assertTrue(Kind.UnlockFee in kinds("Your profits are ready. Pay the 0.5 SOL unlock fee to withdraw"))
        assertTrue(Kind.UnlockFee in kinds("Your trading account is frozen until you pay the tax"))
        assertTrue(Kind.GuaranteedReturns in kinds("Guaranteed profit 30% daily on USDT, no risk"))
        assertTrue(Kind.GuaranteedReturns in kinds("Double your SOL in 24 hours with our bot"))
        assertTrue(Kind.FakeSupport in kinds("Binance security team: verify your wallet at the link below"))
        assertTrue(Kind.UrgentSend in kinds("Send the USDT now, the offer closes within 30 minutes"))
        assertTrue(Kind.UrgentSend in kinds("Buy this Solana token now before it pumps, trust me"))
        assertTrue(Kind.UrgentSend in kinds("Presale ends tonight, only 3 spots left. Send SOL to join"))
        assertTrue(Kind.UrgentSend in kinds("Invest in this coin before the listing on Binance"))
    }

    @Test fun ordinaryMessagesStayQuiet() {
        listOf(
            "Can you send me the photos now?",
            "Call me urgently when you're free",
            "I'll pay you back tomorrow",
            "Your OTP is 123456. Don't share it with anyone",
            "Our support team will reply within 24 hours",
            "The delivery fee is 1500 naira",
            "Happy birthday! 🎉",
            "Meeting moved to 3pm",
            "Buy bread before the shop closes",
            "Can you buy the tickets today?",
        ).forEach { assertNull(it, PressureRules.check(it)) }
    }

    @Test fun phraseAndRemoteAccessNeedNoCryptoWord() {
        assertEquals(listOf(Kind.SecretPhrase), kinds("Please type your recovery phrase here"))
        assertEquals(listOf(Kind.RemoteAccess), kinds("Install TeamViewer QuickSupport so I can help"))
    }

    @Test fun findsTheLinkToCheck() {
        assertEquals("binance-support.net/verify", PressureRules.check("Binance security team: verify your wallet at binance-support.net/verify now")?.target)
        assertNull(PressureRules.check("Guaranteed 100x on this SOL token, buy before it's too late")?.target)
    }

    @Test fun longMessagesAreQuotedShort() {
        val m = PressureRules.check("Pay the withdrawal fee in USDT today. " + "x".repeat(300))
        assertNotNull(m)
        assertTrue(m!!.quote.length <= 140)
    }
}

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

    @Test fun findsTokensBeingPushed() {
        val gro = "4tiefphNHJ5yX42SL8sbXVtMK9y2VZ5F48QN7j6rpump"
        assertEquals(listOf(gro), PressureRules.mints("New gem launching, CA: $gro buy before it pumps"))
        assertEquals(listOf(gro), PressureRules.mints("https://pump.fun/coin/$gro"))
        // SOL, USDC and SKR need no check; a wallet address in a message about rent isn't a token tip.
        assertEquals(emptyList<String>(), PressureRules.mints("Swap SOL So11111111111111111111111111111111111111112 for USDC EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"))
        assertEquals(emptyList<String>(), PressureRules.mints("Send the rent to 7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU please"))
    }

    @Test fun seekerAirdropBaitIsCaught() {
        assertTrue(Kind.SeekerBait in kinds("Season 2 SKR airdrop is live! Claim your allocation at skr-claim.app"))
        assertTrue(Kind.SeekerBait in kinds("Solana Mobile: verify your Genesis Token to stay eligible for rewards"))
        assertTrue(Kind.SeekerBait in kinds("You are eligible for the Seeker bonus, connect your wallet here"))
        assertNull(PressureRules.check("My Seeker arrived today, the screen is lovely"))
        assertNull(PressureRules.check("He's a job seeker in Lagos, can you help?"))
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

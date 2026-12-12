package app.reved.check

import app.reved.net.SeekerStatus
import app.reved.net.WalletValue
import app.reved.vault.GuardianWatch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Coins offered in chats at the seller's price, SKR at stake, and the trusted person's alert. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OfferTest {
    @Test fun readsAnOtcOfferForSkr() {
        assertEquals(ProfitClaims.Offer("SKR", 0.02), ProfitClaims.offer("Selling SKR OTC at \$0.02, minimum \$500. DM me"))
    }

    @Test fun readsAPresaleForACoinByItsCashtag() {
        assertEquals(ProfitClaims.Offer("GROK", 0.004), ProfitClaims.offer("\$GROK presale is live! 0.004 USDT per token, whitelist closes tonight"))
    }

    @Test fun takesThePricePerCoinNotTheOrderSize() {
        assertEquals(0.05, ProfitClaims.offer("Private sale: buy for \$1,000 and get SOL... no wait, JUP at \$0.05 each")!!.priceUsd, 1e-9)
    }

    @Test fun leavesOrdinaryMessagesAlone() {
        assertNull(ProfitClaims.offer("I'm selling my bike for \$300"))
        assertNull(ProfitClaims.offer("SOL is at \$182 today, nice"))
        assertNull(ProfitClaims.offer("Selling USDT at 0.95"))
    }

    @Test fun walletValueCarriesTheSkrInIt() {
        val j = JSONObject()
            .put("total", 2000.0).put("totalUsd", 2500.0).put("currency", "eur").put("sol", 4.0).put("unpriced", 0)
            .put("holdings", JSONArray()
                .put(JSONObject().put("mint", SeekerStatus.SKR_MINT).put("amount", 10_000.0).put("valueUsd", 1500.0))
                .put(JSONObject().put("mint", "So11111111111111111111111111111111111111112").put("amount", 4.0).put("valueUsd", 1000.0)))
        val v = WalletValue.from(j)
        assertEquals(10_000.0, v.skr, 1e-9)
        assertEquals(1200.0, v.skrValue!!, 1e-6) // 1,500 USD in EUR at the total's rate
    }

    @Test fun trustedPersonSeesWhatTheWithdrawalIsWorth() {
        assertTrue(GuardianWatch.alertAmount(800_000_000, 190.0, "usd").startsWith("0.8 SOL (about \$152"))
        assertEquals("0.8 SOL", GuardianWatch.alertAmount(800_000_000, null, "usd"))
        assertEquals("SOL", GuardianWatch.alertAmount(null, 190.0, "usd"))
    }
}

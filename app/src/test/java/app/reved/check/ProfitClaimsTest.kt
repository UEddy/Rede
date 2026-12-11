package app.reved.check

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProfitClaimsTest {
    private val today = LocalDate.of(2026, 12, 10)

    @Test
    fun `futures position split over lines`() {
        val text = """
            SOLUSDT Perpetual
            Cross 20x
            PNL (USDT)
            +4,812.33
            ROI
            +695.72%
            Entry Price
            182.40
            Mark Price
            245.85
            Liq. Price
            171.02
            Opened 2026-12-08 21:14
        """.trimIndent()
        val claims = ProfitClaims.parse(text, today)
        val entry = claims.single { it.label == "Entry Price" }
        assertEquals("SOL", entry.asset)
        assertEquals(182.40, entry.price!!, 1e-9)
        assertEquals(LocalDate.of(2026, 12, 8), entry.date)
        val mark = claims.single { it.label == "Mark Price" }
        assertEquals(245.85, mark.price!!, 1e-9)
        assertNull("mark price is today's, not the opening day's", mark.date)
        val gain = claims.single { it.gainPct != null }
        assertEquals(695.72 / 20, gain.gainPct!!, 1e-9)
        assertEquals(LocalDate.of(2026, 12, 8), gain.since)
        assertTrue("liquidation price is never a traded price", claims.none { it.price == 171.02 })
    }

    @Test
    fun `a prediction like will 3x is not leverage`() {
        val claims = ProfitClaims.parse("SOL will 3x from here, I bought at $95 on Mar 3 and I'm up +150%", today)
        val gain = claims.single { it.gainPct != null }
        assertNull(gain.leverage)
        assertEquals(150.0, gain.gainPct!!, 1e-9)
    }

    @Test
    fun `bare leverage on a position line still counts`() {
        val claims = ProfitClaims.parse("SOL Long 10x\nROI +200%\nEntry Price 150.00", today)
        assertEquals(10, claims.single { it.gainPct != null }.leverage)
        assertEquals("long", claims.single { it.gainPct != null }.side)
    }

    @Test
    fun `a short is sent as a short, so a falling price can back it`() {
        val gain = ProfitClaims.parse("BTCUSDT Perpetual\nShort 20x\nROI +340%", today).single { it.gainPct != null }
        assertEquals("short", gain.side)
        assertEquals(20, gain.leverage)
        // "As long as" isn't a position.
        assertNull(ProfitClaims.parse("BTC up +40% as long as you hold", today).single { it.gainPct != null }.side)
    }

    @Test
    fun `chat style claim with a currency sign and a written date`() {
        val claims = ProfitClaims.parse("I bought Bitcoin at $28,500 on Nov 20 and it's up +310% already", today)
        val price = claims.single { it.price != null }
        assertEquals("BTC", price.asset)
        assertEquals(28_500.0, price.price!!, 1e-9)
        assertEquals(LocalDate.of(2026, 11, 20), price.date)
        assertEquals(310.0, claims.single { it.gainPct != null }.gainPct!!, 1e-9)
    }

    @Test
    fun `european numbers and day-first dates`() {
        val claims = ProfitClaims.parse("ETH/EUR\nKaufpreis\nEntry price 2.950,50 €\n03/12/2026", today)
        val c = claims.single()
        assertEquals("ETH", c.asset)
        assertEquals(2950.50, c.price!!, 1e-9)
        assertEquals("eur", c.currency)
        assertEquals(LocalDate.of(2026, 12, 3), c.date)
    }

    @Test
    fun `entry price without a date looks back three months`() {
        val c = ProfitClaims.parse("BONK\nAvg price\n0.00004120", today).single()
        assertEquals("BONK", c.asset)
        assertEquals(0.0000412, c.price!!, 1e-12)
        assertEquals(today.minusDays(90), c.since)
    }

    @Test
    fun `year-less exchange timestamp`() {
        assertEquals(listOf(LocalDate.of(2026, 11, 28)), ProfitClaims.datesIn("11-28 14:32", today))
        assertEquals("a December date read in January is last year's",
            listOf(LocalDate.of(2025, 12, 28)), ProfitClaims.datesIn("Dec 28", LocalDate.of(2026, 1, 3)))
    }

    @Test
    fun `holdings and ordinary text give no claims`() {
        assertTrue(ProfitClaims.parse("Solana\nBalance\nSOL 12.5 $812.40\nSend  Receive  Swap", today).isEmpty())
        assertTrue(ProfitClaims.parse("Lunch at 12:30 tomorrow? Price is \$25 each", today).isEmpty())
        assertTrue(ProfitClaims.parse("Your total balance is $4,210", today).isEmpty())
    }

    @Test
    fun `tickers inside pairs and cashtags`() {
        assertEquals("SOL", ProfitClaims.assetIn("SOL/USDT"))
        assertEquals("BTC", ProfitClaims.assetIn("BTCUSDT Perp"))
        assertEquals("BONK", ProfitClaims.assetIn("buy \$BONK now"))
        assertNull(ProfitClaims.assetIn("ROI PNL USDT"))
    }

    @Test
    fun `number formats`() {
        assertEquals(68420.5, ProfitClaims.parseNumber("68,420.50")!!, 1e-9)
        assertEquals(68420.5, ProfitClaims.parseNumber("68.420,50")!!, 1e-9)
        assertEquals(0.5, ProfitClaims.parseNumber("0,5")!!, 1e-9)
        assertEquals(1234567.0, ProfitClaims.parseNumber("1,234,567")!!, 1e-9)
    }

    @Test
    fun `reads the price a message quotes for a pushed coin, not amounts`() {
        assertEquals(0.012, ProfitClaims.quotedUsdPrice("New gem just launched \uD83D\uDE80 \$GRO at 0.012 USDT, buy before it 10x")!!, 1e-12)
        assertEquals(0.0042, ProfitClaims.quotedUsdPrice("Entry price: 0.0042\nCA below")!!, 1e-12)
        assertEquals(1.2, ProfitClaims.quotedUsdPrice("Current price \$1.20, going to \$5")!!, 1e-12)
        assertNull(ProfitClaims.quotedUsdPrice("buy \$500 now, I made \$12,000 last week"))
        assertNull(ProfitClaims.quotedUsdPrice("target \$0.5 by Friday"))
        assertNull(ProfitClaims.quotedUsdPrice("send 2 SOL to join"))
    }

    @Test
    fun `says how far the quoted price is from the live one`() {
        assertEquals(
            "The message prices \$GRO at \$0.012. CoinGecko's pools have it at \$0.0041 right now, so the message is 2.9 times higher than the real price.",
            ProfitClaims.priceGap(0.012, 0.0041, "GRO"),
        )
        assertEquals(
            "The message prices this coin at \$0.0001. CoinGecko's pools have it at \$0.05 right now, so the message is 500 times lower than the real price.",
            ProfitClaims.priceGap(0.0001, 0.05, null),
        )
        assertNull(ProfitClaims.priceGap(0.005, 0.0041, "GRO"))
        assertNull(ProfitClaims.priceGap(0.005, 0.0, "GRO"))
    }
}

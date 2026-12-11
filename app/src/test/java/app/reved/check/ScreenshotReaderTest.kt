package app.reved.check

import app.reved.check.ScreenshotReader.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScreenshotReaderTest {
    /** The lines ML Kit finds in assets/sample_profits.png, in the scrambled order it can return them. */
    private val sample = listOf(
        Box("Mark Price", 420, 815, 573, 850), Box("Entry Price", 80, 815, 235, 850), Box("Liq. Price", 760, 815, 892, 850),
        Box("182.40", 80, 862, 219, 905), Box("245.85", 420, 862, 563, 905), Box("174.92", 760, 862, 891, 905),
        Box("ROI", 640, 445, 690, 475), Box("+695.72%", 640, 495, 965, 550), Box("Positions (1)", 60, 75, 317, 120),
        Box("SOLUSDT Perpetual", 80, 268, 563, 315), Box("Cross 20x", 100, 345, 245, 378),
        Box("Unrealized PNL (USDT)", 80, 445, 410, 475), Box("+4,812.33", 80, 495, 395, 550),
        Box("Opened", 80, 1035, 192, 1065), Box("2026-12-08 21:14:07", 80, 1080, 436, 1115),
        Box("Withdraw profit", 650, 1230, 936, 1270),
    )

    @Test
    fun `labels join the value under them, column by column`() {
        val text = ScreenshotReader.join(sample)
        assertTrue(text, text.contains("Entry Price 182.40"))
        assertTrue(text, text.contains("Mark Price 245.85"))
        assertTrue(text, text.contains("ROI +695.72%"))
    }

    @Test
    fun `the sample screenshot reads as a fake SOL position`() {
        val claims = ProfitClaims.parse(ScreenshotReader.join(sample), LocalDate.of(2026, 12, 10))
        val entry = claims.single { it.label == "Entry Price" }
        assertEquals(182.40, entry.price!!, 1e-9)
        assertEquals(LocalDate.of(2026, 12, 8), entry.date)
        val mark = claims.single { it.label == "Mark Price" }
        assertEquals(245.85, mark.price!!, 1e-9)
        // Checked over the same days as the position, not a separate window.
        assertEquals(LocalDate.of(2026, 12, 8), mark.since)
        assertEquals(695.72 / 20, claims.single { it.gainPct != null }.gainPct!!, 1e-9)
        assertTrue(claims.none { it.price == 174.92 })
    }
}

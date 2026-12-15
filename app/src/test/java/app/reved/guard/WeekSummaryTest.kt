package app.reved.guard

import org.junit.Assert.assertEquals
import org.junit.Test

class WeekSummaryTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 3_600_000L

    @Test
    fun `counts only the last seven days`() {
        val events = listOf(
            ProtectionEvent.LinkChecked to now - day,
            ProtectionEvent.LinkChecked to now - 2 * day,
            ProtectionEvent.LinkCaught to now - 2 * day,
            ProtectionEvent.Warning to now - 3 * day,
            ProtectionEvent.LinkChecked to now - 8 * day,
        )
        val w = WeekSummary.of(events, now)
        assertEquals(2, w.checked)
        assertEquals(1, w.caught)
        assertEquals("Rede caught 1 thing this week", w.headline)
        assertEquals(
            listOf("1 fake site in your messages", "1 pause before a wallet or vault payment", "2 checks against CoinGecko"),
            w.lines,
        )
    }

    @Test
    fun `a risky coin or wallet has its own bullet in the headline's count`() {
        val w = WeekSummary.of(listOf(ProtectionEvent.TokenCaught to now, ProtectionEvent.PushyMessage to now), now)
        assertEquals("Rede caught 2 things this week", w.headline)
        assertEquals(listOf("1 risky coin or wallet", "1 pushy message"), w.caughtLines)
    }

    @Test
    fun `quiet and all-clear weeks`() {
        assertEquals("A quiet week. Nothing needed checking.", WeekSummary.of(emptyList(), now).headline)
        assertEquals(
            "Rede checked 1 thing this week. All clear.",
            WeekSummary.of(listOf(ProtectionEvent.ClaimsChecked to now), now).headline,
        )
    }
}

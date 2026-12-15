package app.reved.safety

import app.reved.net.SafetyAlert
import org.junit.Assert.assertEquals
import org.junit.Test

class SafetyAlertsTest {
    private fun alert(id: String, onPhone: Boolean = false, solana: Boolean = false, fromNews: Boolean = false, loss: Double? = null) =
        SafetyAlert(id, "2026-12-15", id, id, "", listOf("step"), emptyList(), emptyList(), emptyList(), onPhone = onPhone, solana = solana, fromNews = fromNews, lossUsd = loss)

    @Test
    fun `notifies new breaches on this phone or big ones on Solana, phone first, three at most`() {
        val alerts = listOf(
            alert("elsewhere"),
            alert("sol-1", solana = true),
            alert("seen", onPhone = true),
            alert("sol-2", solana = true),
            alert("mine", onPhone = true),
            alert("sol-3", solana = true),
        )
        assertEquals(listOf("mine", "sol-1", "sol-2"), SafetyAlerts.toNotify(alerts, setOf("seen")).map { it.id })
        assertEquals(emptyList<String>(), SafetyAlerts.toNotify(listOf(alert("elsewhere")), emptySet()).map { it.id })
        // From the news: a $155K exploit on Solana waits on the Breach alerts screen; a $5M one notifies.
        val news = listOf(
            alert("small", solana = true, fromNews = true, loss = 155_000.0),
            alert("unknown", solana = true, fromNews = true),
            alert("big", solana = true, fromNews = true, loss = 5_200_000.0),
            alert("small-but-mine", onPhone = true, fromNews = true, loss = 1_000.0),
        )
        assertEquals(listOf("small-but-mine", "big"), SafetyAlerts.toNotify(news, emptySet()).map { it.id })
    }
}

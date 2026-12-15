package app.reved.safety

import app.reved.net.SafetyAlert
import org.junit.Assert.assertEquals
import org.junit.Test

class SafetyAlertsTest {
    private fun alert(id: String, onPhone: Boolean = false, solana: Boolean = false) =
        SafetyAlert(id, "2026-12-15", id, id, "", listOf("step"), emptyList(), emptyList(), emptyList(), onPhone = onPhone, solana = solana)

    @Test
    fun `notifies new breaches on this phone or on Solana, phone first, three at most`() {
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
    }
}

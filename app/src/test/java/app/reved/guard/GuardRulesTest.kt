package app.reved.guard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardRulesTest {
    private val now = 1_800_000_000_000L

    @Test fun quietWhenNothingIsHappening() {
        assertEquals(emptyList<Reason>(), GuardRules.reasons(Signals(now)))
        assertFalse(GuardRules.shouldWarn(emptyList(), passUntil = 0, now = now))
    }

    @Test fun aCallWarns() {
        val r = GuardRules.reasons(Signals(now, inCall = true))
        assertEquals(listOf(Reason.Call), r)
        assertTrue(GuardRules.shouldWarn(r, passUntil = 0, now = now))
    }

    @Test fun aRealCallReplacesTheDemoCall() {
        assertEquals(listOf(Reason.Call), GuardRules.reasons(Signals(now, inCall = true, simulatedCallUntil = now + 1000)))
        assertEquals(listOf(Reason.SimulatedCall), GuardRules.reasons(Signals(now, simulatedCallUntil = now + 1000)))
        assertEquals(emptyList<Reason>(), GuardRules.reasons(Signals(now, simulatedCallUntil = now - 1)))
    }

    @Test fun remoteAccessCountsForThirtyMinutes() {
        val recent = Signals(now, remoteAccessLastUsed = mapOf("AnyDesk" to now - 29 * 60_000))
        val old = Signals(now, remoteAccessLastUsed = mapOf("AnyDesk" to now - 31 * 60_000))
        assertEquals(listOf(Reason.RemoteAccess("AnyDesk")), GuardRules.reasons(recent))
        assertEquals(emptyList<Reason>(), GuardRules.reasons(old))
    }

    @Test fun aPushyChatCountsForAnHour() {
        val chat = Reason.Chat("WhatsApp", "Send 2 SOL now to unlock your withdrawal")
        assertEquals(listOf(chat), GuardRules.reasons(Signals(now, chat = chat, chatAt = now - 59 * 60_000)))
        assertEquals(emptyList<Reason>(), GuardRules.reasons(Signals(now, chat = chat, chatAt = now - 61 * 60_000)))
    }

    @Test fun continuingSilencesTheGuardForAFewMinutes() {
        val r = listOf(Reason.Call)
        assertFalse(GuardRules.shouldWarn(r, passUntil = now + 1, now = now))
        assertTrue(GuardRules.shouldWarn(r, passUntil = now, now = now))
    }

    @Test fun aCoolOffCantBeSkipped() {
        val r = GuardRules.reasons(Signals(now, coolOffUntil = now + 60_000))
        assertEquals(listOf(Reason.CoolingOff(now + 60_000)), r)
        assertTrue(GuardRules.shouldWarn(r, passUntil = now + 10 * 60_000, now = now))
        assertNull(GuardRules.continueAllowedAt(r, shownAt = now))
    }

    @Test fun continueUnlocksAfterTenSeconds() {
        assertEquals(now + 10_000, GuardRules.continueAllowedAt(listOf(Reason.Call), shownAt = now))
    }

    @Test fun reasonsComeInAStableOrder() {
        val r = GuardRules.reasons(
            Signals(
                now, inCall = true, coolOffUntil = now + 1,
                remoteAccessLastUsed = mapOf("RustDesk" to now, "AnyDesk" to now),
            ),
        )
        assertEquals(listOf(Reason.CoolingOff(now + 1), Reason.Call, Reason.RemoteAccess("AnyDesk"), Reason.RemoteAccess("RustDesk")), r)
    }
}

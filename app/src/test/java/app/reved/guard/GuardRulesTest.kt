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
        val r = listOf(Reason.RemoteAccess("AnyDesk"))
        val passed = GuardRules.kinds(r)
        assertFalse(GuardRules.shouldWarn(r, passUntil = now + 1, now = now, passed = passed))
        assertTrue(GuardRules.shouldWarn(r, passUntil = now, now = now, passed = passed))
    }

    @Test fun aNewWarningSignBringsThePauseBack() {
        // Continue on a call, then a scam message lands a minute later: that wasn't what they passed.
        val passed = GuardRules.kinds(listOf(Reason.Call))
        val later = listOf(Reason.Call, Reason.Chat("WhatsApp", "Send 2 SOL now"))
        assertTrue(GuardRules.shouldWarn(later, passUntil = now + 60_000, now = now, passed = passed))
        // A second message isn't covered by a pass for the first one.
        val first = GuardRules.kinds(listOf(Reason.Chat("WhatsApp", "Send 2 SOL now")))
        assertTrue(GuardRules.shouldWarn(listOf(Reason.Chat("WhatsApp", "Pay the release fee")), passUntil = now + 60_000, now = now, passed = first))
        // The same signs stay passed for the few minutes.
        assertFalse(GuardRules.shouldWarn(later, passUntil = now + 60_000, now = now, passed = GuardRules.kinds(later)))
    }

    @Test fun hangingUpIsANewSign() {
        val during = GuardRules.kinds(listOf(Reason.Call))
        assertTrue(GuardRules.shouldWarn(listOf(Reason.RecentCall(now - 5_000)), passUntil = now + 60_000, now = now, passed = during))
    }

    @Test fun aCoolOffCantBeSkipped() {
        val r = GuardRules.reasons(Signals(now, coolOffUntil = now + 60_000))
        assertEquals(listOf(Reason.CoolingOff(now + 60_000)), r)
        assertTrue(GuardRules.shouldWarn(r, passUntil = now + 10 * 60_000, now = now))
        assertNull(GuardRules.continueAllowedAt(r, shownAt = now))
    }

    @Test fun aFullPauseUnlocksAfterTenSeconds() {
        assertEquals(now + 10_000, GuardRules.continueAllowedAt(listOf(Reason.Call, Reason.RemoteAccess("AnyDesk")), shownAt = now))
        assertEquals(now + 10_000, GuardRules.continueAllowedAt(listOf(Reason.LongCall(now - GuardRules.LONG_CALL_MS)), shownAt = now))
        // The same message again, later in its hour: they've read it once, so no second wait.
        assertEquals(now, GuardRules.continueAllowedAt(listOf(Reason.Chat("WhatsApp", "Send 2 SOL now")), shownAt = now, seenBefore = true))
        assertNull(GuardRules.continueAllowedAt(listOf(Reason.CoolingOff(now + 1)), shownAt = now, seenBefore = true))
    }

    @Test fun aCallOnItsOwnIsALightCheck() {
        assertTrue(GuardRules.isLight(listOf(Reason.Call)))
        assertTrue(GuardRules.isLight(listOf(Reason.SimulatedCall)))
        assertEquals(now, GuardRules.continueAllowedAt(listOf(Reason.Call), shownAt = now))
        assertFalse(GuardRules.isLight(emptyList()))
        assertFalse(GuardRules.isLight(listOf(Reason.Call, Reason.Chat("WhatsApp", "Buy GRO before 6pm"))))
        assertFalse(GuardRules.isLight(listOf(Reason.Call, Reason.RemoteAccess("AnyDesk"))))
    }

    @Test fun aCallTheyTrustIsAskedAboutOnce() {
        val long = Reason.LongCall(now - GuardRules.LONG_CALL_MS)
        // Saying "continue" on a light check covers the rest of that call...
        assertFalse(GuardRules.shouldWarn(listOf(Reason.Call), passUntil = 0, now = now, callPass = 1))
        // ...until another warning sign turns up during it,
        assertTrue(GuardRules.shouldWarn(listOf(Reason.Call, Reason.Chat("WhatsApp", "Send 2 SOL now")), passUntil = 0, now = now, callPass = 1))
        // or the call runs long: that is asked about once more, as a full pause,
        assertTrue(GuardRules.shouldWarn(listOf(long), passUntil = 0, now = now, callPass = 1))
        assertEquals(2, GuardRules.callLevel(listOf(long)))
        // and then left alone for the rest of the call.
        assertFalse(GuardRules.shouldWarn(listOf(long), passUntil = 0, now = now, callPass = 2))
        assertTrue(GuardRules.shouldWarn(listOf(long, Reason.RemoteAccess("AnyDesk")), passUntil = 0, now = now, callPass = 2))
    }

    @Test fun theMinutesAfterACallGetALightCheck() {
        val ended = now - 3 * 60_000
        assertEquals(listOf(Reason.RecentCall(ended)), GuardRules.reasons(Signals(now, callEndedAt = ended)))
        assertTrue(GuardRules.isLight(listOf(Reason.RecentCall(ended))))
        assertEquals(emptyList<Reason>(), GuardRules.reasons(Signals(now, callEndedAt = now - GuardRules.AFTER_CALL_MS - 1)))
        // Once the minutes after a call are passed, they aren't asked about again. (A pass given
        // during the call doesn't carry over: GuardStore keeps the two apart.)
        assertFalse(GuardRules.shouldWarn(listOf(Reason.RecentCall(ended)), passUntil = 0, now = now, callPass = 1))
        assertTrue(GuardRules.shouldWarn(listOf(Reason.RecentCall(ended)), passUntil = 0, now = now, callPass = 0))
        // While on a new call, that call is what counts.
        assertEquals(listOf(Reason.Call), GuardRules.reasons(Signals(now, inCall = true, callEndedAt = ended)))
    }

    @Test fun theMinutesAfterALongCallAreAFullPause() {
        val ended = now - 3 * 60_000
        val after = GuardRules.reasons(Signals(now, callEndedAt = ended, lastCallSince = ended - 20 * 60_000))
        assertEquals(listOf(Reason.RecentCall(ended, ended - 20 * 60_000)), after)
        assertFalse(GuardRules.isLight(after))
        assertEquals(2, GuardRules.callLevel(after))
        // A light pass doesn't cover it; the full one does.
        assertTrue(GuardRules.shouldWarn(after, passUntil = 0, now = now, callPass = 1))
        assertFalse(GuardRules.shouldWarn(after, passUntil = 0, now = now, callPass = 2))
        // A short call stays light.
        assertTrue(GuardRules.isLight(GuardRules.reasons(Signals(now, callEndedAt = ended, lastCallSince = ended - 60_000))))
    }

    @Test fun aCallBecomesLongAfterFifteenMinutes() {
        val short = Signals(now, inCall = true, callSince = now - GuardRules.LONG_CALL_MS + 1)
        val long = Signals(now, inCall = true, callSince = now - GuardRules.LONG_CALL_MS)
        assertEquals(listOf(Reason.Call), GuardRules.reasons(short))
        assertEquals(listOf(Reason.LongCall(now - GuardRules.LONG_CALL_MS)), GuardRules.reasons(long))
        // A call whose start the guard didn't see stays an ordinary call.
        assertEquals(listOf(Reason.Call), GuardRules.reasons(Signals(now, inCall = true)))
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

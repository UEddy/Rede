package app.reved.chat

import app.reved.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The guard screen's slow-scam demo must be caught by conversation memory, and only on its last message. */
class SlowChatTest {
    @Test fun eachMessageIsQuietAlone() {
        MainViewModel.SLOW_CHAT.forEach { assertNull(it, PressureRules.check(it)) }
    }

    @Test fun theConversationMatchesOnTheLastMessage() {
        val cues = mutableSetOf<PressureRules.Kind>()
        val matched = MainViewModel.SLOW_CHAT.map { cues += PressureRules.cues(it); Playbook.match(cues) }
        assertEquals(listOf(null, null, Playbook.PigButchering), matched)
    }
}

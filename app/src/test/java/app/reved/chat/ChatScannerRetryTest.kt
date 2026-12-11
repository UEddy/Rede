package app.reved.chat

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import app.reved.guard.GuardStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A check that fails (no signal, a busy server) isn't lost: the message is tried again. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChatScannerRetryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("scan", Context.MODE_PRIVATE)
    private val hour = 3_600_000L

    @Before fun offline() {
        prefs.edit { clear() }
        GuardStore(context).apiBase = "http://127.0.0.1:9" // nothing listens here
    }

    @Test fun failedCheckIsNotMarkedSeenAndIsKeptToRetry() = runBlocking {
        val now = 100 * hour
        ChatScanner.scan(context, "WhatsApp", "Your account is frozen, verify at binance-support.net/verify", now)
        assertFalse(prefs.contains("seen.binance-support.net"))
        val due = ChatScanner.takeRetries(prefs, now + 60_000)
        assertEquals(1, due.size)
        assertEquals("WhatsApp", due[0].app)
    }

    @Test fun aRetryThatFailsAgainKeepsItsFirstTime() = runBlocking {
        val first = 100 * hour
        ChatScanner.scan(context, "Telegram", "claim at skr-claim.io today", first)
        // The next message drains the queue; offline again, the old one goes back with its first time.
        ChatScanner.scan(context, "Telegram", "hello", first + 10 * 60_000)
        assertEquals(listOf(first), ChatScanner.takeRetries(prefs, first + 20 * 60_000).map { it.at })
    }

    @Test fun retriesAreDroppedAfterAnHour() {
        ChatScanner.queueRetry(prefs, ChatScanner.Retry("SMS", "SMS message", "visit okx-earn.app", 0))
        assertTrue(ChatScanner.takeRetries(prefs, hour).isEmpty())
    }

    @Test fun oldSeenMarksAreDropped() {
        prefs.edit { putLong("seen.old.com", 0); putLong("seen.new.com", 30 * hour) }
        ChatScanner.forget(prefs, 30 * hour)
        assertFalse(prefs.contains("seen.old.com"))
        assertTrue(prefs.contains("seen.new.com"))
    }
}

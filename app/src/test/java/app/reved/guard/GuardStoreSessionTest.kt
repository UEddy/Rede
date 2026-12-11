package app.reved.guard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The session token never sits on disk in plain text, and an older plain copy doesn't linger. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuardStoreSessionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val disk = context.getSharedPreferences("guard", Context.MODE_PRIVATE)

    @Test fun tokenIsNotStoredInPlainText() {
        val store = GuardStore(context)
        store.session = "session-token-123"
        assertEquals("session-token-123", store.session)
        assertFalse(disk.all.values.any { it.toString().contains("session-token-123") })
    }

    @Test fun plainTokenFromAnOlderVersionIsMovedOff() {
        disk.edit().putString("session", "old-plain-token").commit()
        val store = GuardStore(context)
        assertEquals("old-plain-token", store.session)
        assertFalse(disk.all.values.any { it.toString().contains("old-plain-token") })
    }

    @Test fun signOutClearsIt() {
        val store = GuardStore(context)
        store.session = "t"
        store.session = null
        assertEquals(null, store.session)
        assertFalse(disk.contains("session"))
    }
}

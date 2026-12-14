package app.reved.guard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Continue" lets one wallet open without the pause; the others still pause. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GuardStorePassTest {
    private val store = GuardStore(ApplicationProvider.getApplicationContext<Context>())

    @Test fun passCoversOnlyTheWalletContinuedInto() {
        store.pass("Phantom", 5_000, setOf("call"))
        assertEquals(5_000, store.passUntil("Phantom"))
        assertEquals(0, store.passUntil("Solflare"))
    }

    @Test fun continuingIntoAnotherWalletMovesThePass() {
        store.pass("Phantom", 5_000, setOf("call"))
        store.pass("Solflare", 9_000, setOf("call"))
        assertEquals(0, store.passUntil("Phantom"))
        assertEquals(9_000, store.passUntil("Solflare"))
    }

    @Test fun aPassDuringACallDoesntCoverTheMinutesAfterIt() {
        store.callSince = 1_000
        store.passCall(1)
        assertEquals(1, store.callPass)
        // Hung up: the same call, now in the minutes after it.
        store.lastCallSince = 1_000; store.callEndedAt = 60_000; store.callSince = 0
        assertEquals(0, store.callPass)
        store.passCall(1)
        assertEquals(1, store.callPass)
        // The full pause after a long call raises the pass; a later light one doesn't lower it.
        store.passCall(2)
        assertEquals(2, store.callPass)
        store.passCall(1)
        assertEquals(2, store.callPass)
    }

    @Test fun aDemoForgetsEarlierPasses() {
        store.pass("Phantom", 5_000, setOf("call"))
        store.clearPasses()
        assertEquals(0, store.passUntil("Phantom"))
        assertTrue(store.passedKinds.isEmpty())
    }
}

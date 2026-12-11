package app.reved.guard

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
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
        store.pass("Phantom", 5_000)
        assertEquals(5_000, store.passUntil("Phantom"))
        assertEquals(0, store.passUntil("Solflare"))
    }

    @Test fun continuingIntoAnotherWalletMovesThePass() {
        store.pass("Phantom", 5_000)
        store.pass("Solflare", 9_000)
        assertEquals(0, store.passUntil("Phantom"))
        assertEquals(9_000, store.passUntil("Solflare"))
    }
}

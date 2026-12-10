package app.reved.check

import app.reved.guard.AutoScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PictureWatcherTest {
    @Test fun readsScreenshotsAndChatPicturesButNotCameraPhotos() {
        assertEquals("Screenshot", PictureWatcher.sourceOf("Pictures/Screenshots/"))
        assertEquals("Screenshot", PictureWatcher.sourceOf("DCIM/Screenshots/"))
        assertEquals("WhatsApp picture", PictureWatcher.sourceOf("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertEquals("Telegram picture", PictureWatcher.sourceOf("Pictures/Telegram/"))
        assertEquals("Downloaded picture", PictureWatcher.sourceOf("Download/"))
        assertNull(PictureWatcher.sourceOf("DCIM/Camera/"))
        assertNull(PictureWatcher.sourceOf("Pictures/Instagram/"))
    }

    @Test fun onlyChecksPicturesAboutCryptoOrProfits() {
        assertTrue(PictureWatcher.worthChecking("SOL/USDT\nEntry Price 182.40\nROI +695%"))
        assertTrue(PictureWatcher.worthChecking("Claim your airdrop now, connect wallet"))
        assertFalse(PictureWatcher.worthChecking("Dinner at 8? Table for 4 at Mama's"))
    }

    @Test fun automaticChecksSurviveStorage() {
        val scan = AutoScan("WhatsApp", "binance-support.net", "binance-support.net imitates Binance.", 1_800_000_000_000L, true)
        assertEquals(scan, AutoScan.decode(scan.encode()))
        assertNull(AutoScan.decode("broken"))
    }
}

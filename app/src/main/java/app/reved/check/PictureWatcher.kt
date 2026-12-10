package app.reved.check

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.reved.chat.ChatScanner
import app.reved.chat.PressureRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Checks new screenshots, and pictures saved from chat apps, without you sharing them. Runs
 * inside the guard service. Text recognition happens on the phone; a picture is only checked
 * further when its text shows a profit claim or talks about crypto, and then only a coin with
 * its price and date, a link's domain or a token address leaves the phone. Never the picture.
 *
 * Camera photos are left alone: only folders where screenshots and chat pictures land are read.
 */
class PictureWatcher(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("pictures", Context.MODE_PRIVATE)
    private var pending: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            // A screenshot fires several changes while it's written; wait until it settles.
            pending?.cancel()
            pending = scope.launch { delay(1_500); runCatching { checkNew() } }
        }
    }

    fun start() {
        if (!allowed(context)) return
        // Pictures from before the switch was turned on aren't Reved's business.
        if (prefs.getLong("since", 0) == 0L) prefs.edit { putLong("since", System.currentTimeMillis() / 1000) }
        context.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    fun stop() = runCatching { context.contentResolver.unregisterContentObserver(observer) }

    private suspend fun checkNew() {
        val nowSec = System.currentTimeMillis() / 1000
        // Only pictures from the last few minutes; a gallery sync shouldn't trigger a flood.
        val since = maxOf(prefs.getLong("since", nowSec), nowSec - 300)
        val found = mutableListOf<Pair<Uri, String>>()
        val folder = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, folder),
            "${MediaStore.Images.Media.DATE_ADDED} > ?", arrayOf(since.toString()),
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { c ->
            var latest = since
            while (c.moveToNext() && found.size < MAX_PER_BATCH) {
                latest = maxOf(latest, c.getLong(1))
                val source = sourceOf(c.getString(2) ?: "") ?: continue
                found += ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)) to source
            }
            prefs.edit { putLong("since", latest) }
        }
        for ((uri, source) in found) {
            val text = runCatching { ScreenshotReader.read(context, uri) }.getOrNull() ?: continue
            if (!worthChecking(text)) continue
            ChatScanner.scan(context, source, text, noun = source.lowercase(Locale.ROOT))
        }
    }

    companion object {
        private const val MAX_PER_BATCH = 3

        val permission: String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

        fun allowed(context: Context) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        /** Where a picture came from, judged by its folder, or null for one Reved leaves alone. */
        fun sourceOf(path: String): String? {
            val p = path.lowercase(Locale.ROOT)
            return when {
                "screenshot" in p -> "Screenshot"
                "whatsapp" in p -> "WhatsApp picture"
                "telegram" in p -> "Telegram picture"
                "signal" in p -> "Signal picture"
                "messenger" in p -> "Messenger picture"
                "discord" in p -> "Discord picture"
                "download" in p -> "Downloaded picture"
                else -> null
            }
        }

        /** A picture is checked further only if it quotes a profit or talks about crypto. */
        fun worthChecking(text: String) = ProfitClaims.parse(text).isNotEmpty() || PressureRules.isCrypto(text)
    }
}

package app.reved.check

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Reads a screenshot's text with ML Kit's bundled model. Runs on the phone; nothing is uploaded. */
object ScreenshotReader {
    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun read(context: Context, uri: Uri): String = recognize(InputImage.fromFilePath(context, uri))

    suspend fun read(bitmap: Bitmap): String = recognize(InputImage.fromBitmap(bitmap, 0))

    private suspend fun recognize(image: InputImage): String = suspendCancellableCoroutine { cont ->
        client.process(image)
            .addOnSuccessListener { cont.resume(join(boxes(it))) }
            .addOnFailureListener { cont.resumeWithException(it) }
    }

    private fun boxes(text: Text): List<Box> = text.textBlocks.flatMap { b ->
        b.lines.mapNotNull { l -> l.boundingBox?.let { r -> Box(l.text, r.left, r.top, r.right, r.bottom) } }
    }

    data class Box(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val height get() = bottom - top
        val hasDigit get() = text.any { it.isDigit() }
    }

    /**
     * Puts each label next to its value. Trading apps lay numbers out in a grid ("Entry Price"
     * with "182.40" under it, three columns across), and OCR returns the columns in any order.
     * A line without digits takes the nearest number directly under it or, failing that, on the
     * same row to its right. Everything else keeps reading order.
     */
    fun join(boxes: List<Box>): String {
        val sorted = boxes.sortedWith(compareBy({ it.top }, { it.left }))
        val used = BooleanArray(sorted.size)
        val out = mutableListOf<String>()
        sorted.forEachIndexed { i, a ->
            if (used[i]) return@forEachIndexed
            used[i] = true
            if (a.hasDigit) { out += a.text; return@forEachIndexed }
            val h = max(a.height, 1)
            val below = sorted.indices.filter { j ->
                val b = sorted[j]
                !used[j] && b.hasDigit && b.top >= a.top + h / 2 && b.top - a.bottom < h * 3 / 2 &&
                    min(a.right, b.right) - max(a.left, b.left) > 0
            }.minByOrNull { sorted[it].top - a.bottom }
            val right = below ?: sorted.indices.filter { j ->
                val b = sorted[j]
                !used[j] && b.hasDigit && b.left > a.right && abs((b.top + b.bottom) - (a.top + a.bottom)) < h
            }.minByOrNull { sorted[it].left - a.right }
            if (right != null) {
                used[right] = true
                out += a.text + " " + sorted[right].text
            } else {
                out += a.text
            }
        }
        return out.joinToString("\n")
    }
}

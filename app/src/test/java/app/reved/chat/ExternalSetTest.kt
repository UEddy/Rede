package app.reved.chat

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * An outside labelled set, measured when REVED_EXTERNAL_SET names a folder holding scam.txt (a
 * label, a tab, then the message) and benign.txt. The data isn't in the repository: its license
 * isn't stated. Prints only.
 *
 * Measured on the Shade63/scam-classification-multiclass set on Hugging Face (sentinel clean CSV:
 * 8,400 scams in four classes, 5,600 ordinary messages, written from templates, India-focused).
 * First measurement, before any change: 4,836 of 8,400 caught (57.6%), 22 of 5,600 ordinary
 * messages flagged (0.39%). After adding the families it missed (digital arrest, KYC and card
 * links, UPI PINs, job fees in rupees, sextortion, prize draws): 8,105 caught (96.5%), 1 flagged.
 * Most of what it still misses are romance openers that only count across a conversation.
 */
class ExternalSetTest {
    @Test fun externalSet() {
        val dir = System.getenv("REVED_EXTERNAL_SET")?.let(::File)
        assumeTrue(dir != null && File(dir, "scam.txt").exists())
        val scams = File(dir, "scam.txt").readLines().filter { it.isNotBlank() }.map { it.substringBefore('\t') to it.substringAfter('\t') }
        val benign = File(dir, "benign.txt").readLines().filter { it.isNotBlank() }
        val missed = scams.filter { PressureRules.check(it.second) == null }
        val flagged = benign.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        println("EXTERNAL RECALL %.3f (%d of %d), FALSE POSITIVES %.4f (%d of %d)".format(
            1.0 - missed.size.toDouble() / scams.size, scams.size - missed.size, scams.size,
            flagged.size.toDouble() / benign.size, flagged.size, benign.size))
        scams.groupBy { it.first }.forEach { (label, xs) ->
            println("EXTERNAL LABEL $label: ${xs.count { PressureRules.check(it.second) != null }} of ${xs.size}")
        }
        missed.shuffled(java.util.Random(3)).take(80).forEach { println("EXTERNAL MISSED ${it.first}: ${it.second}") }
        flagged.shuffled(java.util.Random(3)).take(40).forEach { println("EXTERNAL FLAGGED: ${it.first}  ${it.second}") }
    }
}

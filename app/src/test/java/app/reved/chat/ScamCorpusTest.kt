package app.reved.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Measures the rules against the labelled set in src/test/resources/scams. The bar: at least 90%
 * of scam messages caught on their own, at most 5% of ordinary messages flagged, every scam
 * conversation caught by its last message, and no ordinary conversation flagged.
 */
class ScamCorpusTest {
    private fun lines(name: String) = javaClass.classLoader!!.getResource("scams/$name")!!.readText()
        .lines().map { it.trim() }.filter { it.isNotEmpty() && (!it.startsWith("#") || it.startsWith("## ")) }

    private data class Convo(val scam: Boolean, val name: String, val messages: List<String>)

    private fun conversations(file: String = "conversations.txt"): List<Convo> {
        val out = mutableListOf<Convo>()
        var cur: Convo? = null
        for (l in lines(file)) {
            if (l.startsWith("## ")) {
                cur?.let(out::add)
                val (kind, name) = l.removePrefix("## ").split(":", limit = 2)
                cur = Convo(kind.trim() == "scam", name.trim(), emptyList())
            } else cur = cur!!.copy(messages = cur.messages + l)
        }
        cur?.let(out::add)
        return out
    }

    /** True once the conversation, read in order, raises an alert. */
    private fun flagged(messages: List<String>): Pair<Boolean, String> {
        val seen = mutableSetOf<PressureRules.Kind>()
        messages.forEachIndexed { i, m ->
            PressureRules.check(m)?.let { return true to "message ${i + 1}: ${it.kinds}" }
            seen += PressureRules.cues(m)
            Playbook.match(seen)?.let { return true to "message ${i + 1}: $it from $seen" }
        }
        return false to "cues $seen"
    }

    @Test fun scamMessagesAreCaught() {
        val scams = lines("scam.txt")
        val missed = scams.filter { PressureRules.check(it) == null }
        val recall = 1.0 - missed.size.toDouble() / scams.size
        println("RECALL %.3f (%d of %d)".format(recall, scams.size - missed.size, scams.size))
        missed.forEach { println("MISSED: $it  cues=${PressureRules.cues(it)}") }
        assertTrue("recall $recall", recall >= 0.95)
    }

    @Test fun ordinaryMessagesStayQuiet() {
        val benign = lines("benign.txt")
        val flagged = benign.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        val rate = flagged.size.toDouble() / benign.size
        println("FALSE POSITIVES %.3f (%d of %d)".format(rate, flagged.size, benign.size))
        flagged.forEach { println("FLAGGED: ${it.first}  ${it.second}") }
        assertTrue("false positive rate $rate", rate <= 0.03)
    }

    /** Messages written after the rules. Reported separately so the tuned numbers can't hide overfitting. */
    @Test fun heldOutMessages() {
        val scams = lines("holdout_scam.txt")
        val benign = lines("holdout_benign.txt")
        val missed = scams.filter { PressureRules.check(it) == null }
        val flagged = benign.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        println("HOLDOUT RECALL %.3f (%d of %d), FALSE POSITIVES %.3f (%d of %d)".format(
            1.0 - missed.size.toDouble() / scams.size, scams.size - missed.size, scams.size,
            flagged.size.toDouble() / benign.size, flagged.size, benign.size))
        missed.forEach { println("HOLDOUT MISSED: $it  cues=${PressureRules.cues(it)}") }
        flagged.forEach { println("HOLDOUT FLAGGED: ${it.first}  ${it.second}") }
        assertTrue(1.0 - missed.size.toDouble() / scams.size >= 0.9)
        assertTrue(flagged.size.toDouble() / benign.size <= 0.05)
    }

    /** A second held-out set, written after the first round of fixes. */
    @Test fun secondHeldOutMessages() {
        val scams = lines("fresh_scam.txt")
        val benign = lines("fresh_benign.txt")
        val missed = scams.filter { PressureRules.check(it) == null }
        val flagged = benign.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        println("FRESH RECALL %.3f (%d of %d), FALSE POSITIVES %.3f (%d of %d)".format(
            1.0 - missed.size.toDouble() / scams.size, scams.size - missed.size, scams.size,
            flagged.size.toDouble() / benign.size, flagged.size, benign.size))
        missed.forEach { println("FRESH MISSED: $it  cues=${PressureRules.cues(it)}") }
        flagged.forEach { println("FRESH FLAGGED: ${it.first}  ${it.second}") }
        assertTrue(1.0 - missed.size.toDouble() / scams.size >= 0.9)
        assertTrue(flagged.size.toDouble() / benign.size <= 0.05)
    }

    /** The third held-out set, written after the rules were frozen: the number reved reports. */
    @Test fun finalHeldOutMessages() {
        val scams = lines("final_scam.txt")
        val benign = lines("final_benign.txt")
        val missed = scams.filter { PressureRules.check(it) == null }
        val flagged = benign.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        println("FINAL RECALL %.3f (%d of %d), FALSE POSITIVES %.3f (%d of %d)".format(
            1.0 - missed.size.toDouble() / scams.size, scams.size - missed.size, scams.size,
            flagged.size.toDouble() / benign.size, flagged.size, benign.size))
        missed.forEach { println("FINAL MISSED: $it  cues=${PressureRules.cues(it)}") }
        flagged.forEach { println("FINAL FLAGGED: ${it.first}  ${it.second}") }
    }

    /**
     * Written by a separate agent that never saw the rules or the other sets. First measurement,
     * before any change: 43 of 60 caught (71.7%), 4 of 60 ordinary messages flagged (6.7%). The
     * misses were whole families (code theft, parcel texts, "new phone", job fees, digital arrest),
     * which were then added, so this set is no longer unseen. Prints only.
     */
    @Test fun blindMessages() = blind("blind", "BLIND")

    /**
     * A second blind set from a fresh agent, written after the rules for the first one were added.
     * First measurement, before any change: 40 of 80 caught (50%), 5 of 80 ordinary messages
     * flagged (6.3%); 4 of 5 slow scam chats caught, 0 of 5 ordinary chats flagged. The new families
     * (marketplace, tech support, callbacks, grants, rentals, fake recruiters) were then added, so it
     * is no longer unseen. The five it still misses are friendly openers that only count over a chat.
     * Prints only.
     */
    @Test fun secondBlindMessages() = blind("blind2", "BLIND2")

    /**
     * A third blind set, 100 and 100 with 12 chats, from a fresh agent, written after the rules for
     * the first two. First measurement, before any change: 58 of 100 caught (58%), 2 of 100
     * ordinary messages flagged (2%); 5 of 6 scam chats caught, 1 of 6 ordinary chats flagged.
     * Misses were mostly families the rules had no words for yet: wallet-drainer approvals,
     * recovery scams, bank-detail changes, toll and utility texts, fees to release money.
     * Prints only.
     */
    @Test fun thirdBlindMessages() = blind("blind3", "BLIND3")

    private fun blind(prefix: String, tag: String) {
        val scams = lines("${prefix}_scam.txt")
        val benign = lines("${prefix}_benign.txt")
        val missed = scams.filter { PressureRules.check(it) == null }
        val flagged = benign.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        println("$tag RECALL %.3f (%d of %d), FALSE POSITIVES %.3f (%d of %d)".format(
            1.0 - missed.size.toDouble() / scams.size, scams.size - missed.size, scams.size,
            flagged.size.toDouble() / benign.size, flagged.size, benign.size))
        missed.forEach { println("$tag MISSED: $it  cues=${PressureRules.cues(it)}") }
        flagged.forEach { println("$tag FLAGGED: ${it.first}  ${it.second}") }
        conversations("${prefix}_conversations.txt").forEach { c ->
            val (hit, why) = flagged(c.messages)
            println("$tag ${if (c.scam) "SCAM  " else "BENIGN"} ${if (hit) "flagged" else "quiet  "} ${c.name}: $why")
        }
    }

    /**
     * 4,827 real ordinary text messages from the UCI SMS Spam Collection (Almeida & Hidalgo, 2011,
     * CC BY 4.0). The false alarm rate on real people's messages, not ones written for the test.
     */
    @Test fun realOrdinaryMessages() {
        val ham = javaClass.classLoader!!.getResource("scams/uci_ham.txt")!!.readText().lines().filter { it.isNotBlank() }
        val flagged = ham.mapNotNull { m -> PressureRules.check(m)?.let { m to it.kinds } }
        println("UCI FALSE POSITIVES %.4f (%d of %d)".format(flagged.size.toDouble() / ham.size, flagged.size, ham.size))
        flagged.take(60).forEach { println("UCI FLAGGED: ${it.first}  ${it.second}") }
        assertTrue(flagged.size.toDouble() / ham.size <= 0.01)
    }

    @Test fun conversationsAreJudgedAsAWhole() {
        val convos = conversations()
        val wrong = convos.mapNotNull { c ->
            val (hit, why) = flagged(c.messages)
            println("${if (c.scam) "SCAM  " else "BENIGN"} ${if (hit) "flagged" else "quiet  "} ${c.name}: $why")
            c.name.takeIf { hit != c.scam }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun slowScamsAreQuietUntilTheMoneyMove() {
        // The first two messages of a pig-butchering chat are friendly and must not alert.
        val c = conversations().first { it.name.startsWith("wrong number") }
        assertEquals(false, flagged(c.messages.take(2)).first)
        assertEquals(true, flagged(c.messages).first)
    }
}

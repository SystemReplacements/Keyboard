package org.sysreplace.keyboard

import android.content.Context
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Word suggestions from the words you type: how often each word is used, and which word tends to
 * follow which. Kept in one file in the app's private storage; nothing leaves the phone.
 * A few common English and Polish words are there from the start so suggestions work on day one.
 */
class Words(ctx: Context) {
    private val file = File(ctx.filesDir, "words.txt")
    // Sorted, so the words starting with what's typed are one range, found without looking at the rest.
    private val counts = java.util.TreeMap<String, Int>()
    private val next = HashMap<String, HashMap<String, Int>>()
    private var dirty = false
    /** Saving writes the file on its own thread; only the newest copy waiting is written. */
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "words-save").apply { isDaemon = true } }
    private val waiting = AtomicReference<Pair<List<Pair<String, Int>>, List<Pair<String, List<Pair<String, Int>>>>>?>(null)

    init {
        STARTER.split(' ').forEach { if (it.isNotBlank()) counts[it] = 1 }
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                when {
                    p.size == 3 && p[0] == "w" -> counts[p[1]] = p[2].toIntOrNull() ?: 1
                    p.size == 4 && p[0] == "n" -> next.getOrPut(p[1]) { HashMap() }[p[2]] = p[3].toIntOrNull() ?: 1
                }
            }
        }
    }

    /** Remembers [word] (and that it came after [prev]). */
    fun learn(prev: String?, word: String) {
        val w = word.lowercase()
        if (w.length < 2 || w.length > 30 || w.any { it.isDigit() }) return
        counts[w] = (counts[w] ?: 0) + 1
        val p = prev?.lowercase()
        if (p != null && p.length >= 1) {
            val m = next.getOrPut(p) { HashMap() }
            m[w] = (m[w] ?: 0) + 1
            if (m.size > 40) m.minByOrNull { it.value }?.let { m.remove(it.key) }
        }
        // Capped at MAX words; trimmed back in one go when 10% over, not checked against every word each time.
        if (counts.size > MAX + MAX / 10) counts.entries.sortedBy { it.value }.take(counts.size - MAX).map { it.key }.forEach { counts.remove(it) }
        if (next.size > MAX + MAX / 10) next.entries.sortedBy { e -> e.value.values.sum() }.take(next.size - MAX).map { it.key }.forEach { next.remove(it) }
        dirty = true
    }

    /** Up to three words: ones starting with [typed], or likely next words when nothing is typed yet. */
    fun suggest(prev: String?, typed: String): List<String> {
        val p = prev?.lowercase()
        val after = p?.let { next[it] }.orEmpty()
        if (typed.isEmpty()) return after.entries.sortedByDescending { it.value }.take(3).map { it.key }
        val t = typed.lowercase()
        // The best three of the words in the range, kept as we go instead of sorting every match.
        val best = ArrayList<Pair<String, Int>>(4)
        for ((w, n) in counts.subMap(t, false, t + Char.MAX_VALUE, false)) {
            val score = n + 5 * (after[w] ?: 0)
            if (best.size == 3 && score <= best[2].second) continue
            val at = best.indexOfFirst { score > it.second }.let { if (it < 0) best.size else it }
            best.add(at, w to score)
            if (best.size > 3) best.removeAt(3)
        }
        val found = best.map { it.first }
        // Match the case of what was typed: "Hel" → "Hello", "HEL" → "HELLO".
        return found.map { w ->
            when {
                typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> w.uppercase()
                typed.first().isUpperCase() -> w.replaceFirstChar { it.uppercase() }
                else -> w
            }
        }
    }

    fun forget(word: String) {
        val w = word.lowercase()
        counts.remove(w); next.remove(w); next.values.forEach { it.remove(w) }
        dirty = true
    }

    fun clear() {
        counts.clear(); next.clear()
        STARTER.split(' ').forEach { if (it.isNotBlank()) counts[it] = 1 }
        dirty = false
        // After any save still in progress, so it can't write the old words back.
        waiting.set(null)
        saver.execute { file.delete() }
    }

    /** Learned words, not counting the starter list. */
    val learned get() = counts.count { it.value > 1 } + next.size

    /** A copy is taken here (the maps change while typing); the file is written in the background. */
    fun save() {
        if (!dirty) return
        dirty = false
        val copy = counts.entries.filter { it.value > 1 }.map { it.key to it.value } to next.map { (p, m) -> p to m.toList() }
        if (waiting.getAndSet(copy) == null) saver.execute { waiting.getAndSet(null)?.let(::write) }
    }

    private fun write(copy: Pair<List<Pair<String, Int>>, List<Pair<String, List<Pair<String, Int>>>>>) {
        runCatching {
            val tmp = File(file.parentFile, "words.tmp")
            tmp.bufferedWriter().use { w ->
                copy.first.forEach { (k, v) -> w.write("w\t$k\t$v\n") }
                copy.second.forEach { (p, m) -> m.forEach { (k, v) -> w.write("n\t$p\t$k\t$v\n") } }
            }
            tmp.renameTo(file)
        }
    }

    private companion object {
        /** Most words (and most "word follows word" lists) kept; the least used go first. */
        const val MAX = 20_000
        const val STARTER = "the and that have for not with you this but his from they say her she will one all would there their what " +
            "about which when make can like time just him know take people into year your good some could them see other than then " +
            "now look only come its over think also back after use two how our work first well way even new want because any these " +
            "give day most thanks thank hello please sorry okay yes maybe today tomorrow tonight morning evening later soon where why " +
            "who really right sure great love going doing being something nothing everything someone home again still never always " +
            "jest nie się to że na co jak ale do tak już mi ja ty on ona my wy oni mnie ciebie jestem jesteś będzie było była był " +
            "dzisiaj jutro wczoraj teraz potem dobrze dzięki dziękuję proszę przepraszam cześć hej dzień dobry wieczór noc tak nie " +
            "może można trzeba chcę chcesz mam masz wiem wiesz gdzie kiedy dlaczego bo więc też tylko jeszcze bardzo wszystko nic coś " +
            "ktoś zawsze nigdy później zaraz domu dom praca pracy szkoła szkole kocham fajnie super spoko okej wiadomość telefon"
    }
}

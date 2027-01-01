package org.sysreplace.keyboard

import android.content.Context
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * Word suggestions: the built-in English and Polish word lists (the languages picked in Settings), plus the
 * words you type — how often each is used, and which word tends to follow which. Learned words are kept in one
 * file in the app's private storage; nothing leaves the phone.
 */
class Words(ctx: Context) {
    private val app = ctx.applicationContext
    private val file = File(ctx.filesDir, "words.txt")
    // Sorted, so the words starting with what's typed are one range, found without looking at the rest.
    private val counts = java.util.TreeMap<String, Int>()
    private val next = HashMap<String, HashMap<String, Int>>()
    /** Words removed from the suggestions with a long press; the built-in lists skip them too. */
    private val blocked = HashSet<String>()
    private var dirty = false
    /** Saving writes the file on its own thread; only the newest copy waiting is written. */
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "words-save").apply { isDaemon = true } }
    private val waiting = AtomicReference<Snapshot?>(null)

    /** The word lists in use; replaced whole when the languages change, read by the main thread. */
    @Volatile private var dicts: List<Dict> = emptyList()
    private var langs = ""

    private class Snapshot(val counts: List<Pair<String, Int>>, val next: List<Pair<String, List<Pair<String, Int>>>>, val blocked: List<String>)

    init {
        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                when {
                    p.size == 3 && p[0] == "w" -> counts[p[1]] = p[2].toIntOrNull() ?: 1
                    p.size == 4 && p[0] == "n" -> next.getOrPut(p[1]) { HashMap() }[p[2]] = p[3].toIntOrNull() ?: 1
                    p.size == 2 && p[0] == "x" -> blocked += p[1]
                }
            }
        }
    }

    /** Uses the word lists for [wanted] ("en", "pl", "both" or "none"); they load in the background. */
    fun useLanguages(wanted: String) {
        if (wanted == langs) return
        langs = wanted
        val codes = when (wanted) { "both" -> listOf("en", "pl"); "en", "pl" -> listOf(wanted); else -> emptyList() }
        val have = dicts
        if (codes.isEmpty()) { dicts = emptyList(); return }
        saver.execute {
            val loaded = codes.mapNotNull { c -> have.firstOrNull { it.lang == c } ?: Dict.load(app, c) }
            // Only if the choice hasn't changed again meanwhile.
            if (langs == wanted) dicts = loaded
        }
    }

    /** Remembers [word] (and that it came after [prev]). */
    fun learn(prev: String?, word: String) {
        val w = word.lowercase()
        if (w.length < 2 || w.length > 30 || w.any { it.isDigit() }) return
        counts[w] = (counts[w] ?: 0) + 1
        blocked.remove(w)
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
        if (typed.isEmpty()) return after.entries.filter { it.key !in blocked }.sortedByDescending { it.value }.take(3).map { it.key }
        val t = typed.lowercase()
        val lists = dicts
        // Candidates by their lower-case form: how they're written, and their score.
        val shown = HashMap<String, String>()
        val score = HashMap<String, Int>()
        fun offer(word: String, s: Int) {
            val low = word.lowercase()
            if (low == t || low in blocked) return
            // Typed with marks ("zó"): only words with those marks. Without marks, any: "zolw" finds "żółw".
            val exact = low.startsWith(t)
            if (!exact && t.any { it > '\u007f' && it.isLetter() }) return
            val total = s + (if (exact) 6 else 0)
            if ((score[low] ?: Int.MIN_VALUE) < total) { score[low] = total; shown[low] = word }
        }

        // The built-in lists: the most common words starting with what's typed (marks and apostrophes ignored).
        val key = Dict.key(typed)
        if (key.isNotEmpty()) {
            val kb = key.toByteArray(Charsets.US_ASCII)
            for (d in lists) {
                // The best few kept as we go; only those are read out as words.
                val top = IntArray(TOP) { -1 }
                val topCls = IntArray(TOP) { -1 }
                for (i in d.range(kb)) {
                    val c = d.cls(i)
                    if (c <= topCls[TOP - 1]) continue
                    var at = TOP - 1
                    while (at > 0 && topCls[at - 1] < c) { topCls[at] = topCls[at - 1]; top[at] = top[at - 1]; at-- }
                    topCls[at] = c; top[at] = i
                }
                for (j in 0 until TOP) if (top[j] >= 0) {
                    val w = d.word(top[j])
                    offer(w, topCls[j] + 12 * (after[w.lowercase()] ?: 0).coerceAtMost(5))
                }
            }
        }
        // Words you've typed: more often used, higher up. One not in any list needs to be typed twice first,
        // so a one-off typo doesn't keep coming back.
        val mine = ArrayList<Pair<String, Int>>(9)
        for ((w, n) in counts.subMap(t, false, t + Char.MAX_VALUE, false)) {
            if (mine.size == 8 && n <= mine[7].second) continue
            val at = mine.indexOfFirst { n > it.second }.let { if (it < 0) mine.size else it }
            mine.add(at, w to n)
            if (mine.size > 8) mine.removeAt(8)
        }
        for ((w, n) in mine) {
            var base = -1
            var written = w
            for (d in lists) {
                val i = d.find(w)
                if (i >= 0 && d.cls(i) > base) { base = d.cls(i); written = d.word(i) }
            }
            if (base < 0 && n < 2 && lists.isNotEmpty()) continue
            if (base < 0) base = 30
            offer(written, base + 6 * n.coerceAtMost(10) + 12 * (after[w] ?: 0).coerceAtMost(5))
        }

        val found = score.entries.sortedByDescending { it.value }.take(3).map { shown.getValue(it.key) }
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
        blocked += w
        dirty = true
    }

    fun clear() {
        counts.clear(); next.clear(); blocked.clear()
        dirty = false
        // After any save still in progress, so it can't write the old words back.
        waiting.set(null)
        saver.execute { file.delete() }
    }

    /** How many words have been learned. */
    val learned get() = counts.size + next.size

    /** A copy is taken here (the maps change while typing); the file is written in the background. */
    fun save() {
        if (!dirty) return
        dirty = false
        val copy = Snapshot(counts.map { it.key to it.value }, next.map { (p, m) -> p to m.toList() }, blocked.toList())
        if (waiting.getAndSet(copy) == null) saver.execute { waiting.getAndSet(null)?.let(::write) }
    }

    private fun write(copy: Snapshot) {
        runCatching {
            val tmp = File(file.parentFile, "words.tmp")
            tmp.bufferedWriter().use { w ->
                copy.counts.forEach { (k, v) -> w.write("w\t$k\t$v\n") }
                copy.next.forEach { (p, m) -> m.forEach { (k, v) -> w.write("n\t$p\t$k\t$v\n") } }
                copy.blocked.forEach { w.write("x\t$it\n") }
            }
            tmp.renameTo(file)
        }
    }

    private companion object {
        /** Most words (and most "word follows word" lists) kept; the least used go first. */
        const val MAX = 20_000
        /** How many of the most common matching words each list gives. */
        const val TOP = 6
    }
}

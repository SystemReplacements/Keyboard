package org.sysreplace.keyboard

import android.content.Context
import java.util.zip.GZIPInputStream

/**
 * A built-in word list (assets/dict/<lang>.gz, made by tools/make_dicts.py; unpacked in the APK), kept as its raw bytes: one line per
 * word, sorted by a plain a–z key, so the words starting with what's typed are one range found by binary search.
 * A line is <class><key> or <class><key>\t<word>; class says how common the word is (0 = rare, about 77 = "the").
 */
class Dict private constructor(val lang: String, private val data: ByteArray, private val starts: IntArray) {

    val size get() = starts.size

    fun cls(i: Int) = data[starts[i]] - FIRST

    /** The word on line [i], with its marks, apostrophes and capitals. */
    fun word(i: Int): String {
        val s = starts[i] + 1
        var e = s
        while (data[e] != NL && data[e] != TAB) e++
        if (data[e] == NL) return String(data, s, e - s, Charsets.US_ASCII)
        var f = e + 1
        while (data[f] != NL) f++
        return String(data, e + 1, f - e - 1, Charsets.UTF_8)
    }

    /** The lines whose key starts with [prefix] (a key: a–z only). */
    fun range(prefix: ByteArray): IntRange {
        val lo = bound(prefix, false)
        val hi = bound(prefix, true)
        return lo until hi
    }

    /** The line of [word] (any case, marks as written), or -1 if it isn't in the list. */
    fun find(word: String): Int {
        val k = key(word)
        if (k.isEmpty()) return -1
        val kb = k.toByteArray(Charsets.US_ASCII)
        val lower = word.lowercase()
        for (i in range(kb)) {
            if (keyLength(i) == kb.size && word(i).lowercase() == lower) return i
        }
        return -1
    }

    /** The lines whose key is exactly [k] (the same word with or without marks: "zolw" and "żółw"). */
    fun exact(k: ByteArray): IntRange {
        val lo = bound(k, false)
        var hi = lo
        while (hi < starts.size && keyLength(hi) == k.size && compare(hi, k) == 0) hi++
        return lo until hi
    }

    /** The class of the most common word whose key starts with [prefix], or -1 if none does; looks at most [cap] lines. */
    fun best(prefix: ByteArray, cap: Int = 40_000): Int {
        var b = -1
        var n = 0
        for (i in range(prefix)) { val c = cls(i); if (c > b) b = c; if (++n >= cap) break }
        return b
    }

    private fun keyLength(i: Int): Int {
        val s = starts[i] + 1
        var e = s
        while (data[e] != NL && data[e] != TAB) e++
        return e - s
    }

    /** The first line whose key is at or past [p] (or, with [after], past every key starting with [p]). */
    private fun bound(p: ByteArray, after: Boolean): Int {
        var lo = 0
        var hi = starts.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val c = compare(mid, p)
            if (c < 0 || (after && c == 0)) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** <0 if the key on line [i] sorts before [p], 0 if it starts with [p], >0 if after. */
    private fun compare(i: Int, p: ByteArray): Int {
        var at = starts[i] + 1
        for (b in p) {
            val k = data[at]
            if (k == NL || k == TAB) return -1
            if (k != b) return k - b
            at++
        }
        return 0
    }

    companion object {
        private const val NL = '\n'.code.toByte()
        private const val TAB = '\t'.code.toByte()
        private const val FIRST = '!'.code

        private const val MARKED = "ąćęłńóśźżéèêëáàâäíìîïòôöúùûüçñ"
        private const val PLAIN = "acelnoszzeeeeaaaaiiiiooouuuucn"

        /** The key a word is sorted by: lower case, without marks or apostrophes, a–z only ("" if it has other letters). */
        fun key(word: String): String {
            val sb = StringBuilder(word.length)
            for (ch in word.lowercase()) {
                when {
                    ch in 'a'..'z' -> sb.append(ch)
                    ch == '\'' || ch == '’' -> {}
                    else -> { val m = MARKED.indexOf(ch); if (m < 0) return ""; sb.append(PLAIN[m]) }
                }
            }
            return sb.toString()
        }

        /** Reads the list for [lang]; a second or so of work, so not on the main thread. */
        fun load(ctx: Context, lang: String): Dict? = runCatching {
            // The APK build unpacks dict/<lang>.gz into dict/<lang>; the packed name is only a fallback.
            val bytes = runCatching { ctx.assets.open("dict/$lang").use { it.readBytes() } }.getOrNull()
                ?: GZIPInputStream(ctx.assets.open("dict/$lang.gz"), 1 shl 16).use { it.readBytes() }
            var n = 0
            for (b in bytes) if (b == NL) n++
            val starts = IntArray(n)
            var j = 0
            var s = 0
            for (i in bytes.indices) if (bytes[i] == NL) { starts[j++] = s; s = i + 1 }
            Dict(lang, bytes, starts)
        }.getOrNull()
    }
}

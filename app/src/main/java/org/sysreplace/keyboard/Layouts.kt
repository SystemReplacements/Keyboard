package org.sysreplace.keyboard

/** What a key does. [Char] types its text; the others are handled by the keyboard. */
enum class KeyType { Char, Shift, Delete, Symbols, Symbols2, Letters, Space, Enter, Gap }

/**
 * One key. [width] is relative to a normal letter key. [popups] appear on long-press (the first is
 * also shown as a small hint in the corner when [hint] is true).
 */
data class Key(
    val text: String,
    val type: KeyType = KeyType.Char,
    val width: Float = 1f,
    val popups: List<String> = emptyList(),
    val hint: Boolean = false,
)

typealias Layout = List<List<Key>>

enum class Page { Letters, Symbols, Symbols2, Numbers, Phone }

private fun c(text: String, popups: String = "", hint: Boolean = false) =
    Key(text, popups = popups.split(' ').filter { it.isNotEmpty() }, hint = hint)

/** Polish letters first, then other accents. */
private val ACCENTS = mapOf(
    "a" to "ą á à â ä ã å æ", "c" to "ć č ç", "e" to "ę é è ê ë ě", "l" to "ł", "n" to "ń ñ ň",
    "o" to "ó ö ô ò õ ø œ", "s" to "ś š ß", "z" to "ż ź ž", "u" to "ú ü û ù ů", "i" to "í ï î ì",
    "y" to "ý ÿ", "r" to "ř", "d" to "ď", "t" to "ť", "g" to "ğ",
)

private val NUMBERS = "1 2 3 4 5 6 7 8 9 0".split(' ')

private fun letter(ch: String, digit: String? = null): Key {
    val pops = listOfNotNull(digit) + ACCENTS[ch].orEmpty().split(' ').filter { it.isNotEmpty() }
    return Key(ch, popups = pops, hint = digit != null)
}

private val PERIOD_POPUPS = "? ! , ' \" : ; - ( ) / @ & … ¿ ¡"
private val bottomLetters = listOf(
    Key("?123", KeyType.Symbols, 1.5f), Key(",", popups = listOf("☺")), Key(" ", KeyType.Space, 5f),
    c(".", PERIOD_POPUPS), Key("", KeyType.Enter, 1.5f),
)
private val bottomSymbols = listOf(
    Key("ABC", KeyType.Letters, 1.5f), Key(",", popups = listOf("☺")), Key(" ", KeyType.Space, 5f),
    c(".", "… ·"), Key("", KeyType.Enter, 1.5f),
)

fun layout(page: Page, numberRow: Boolean): Layout = when (page) {
    Page.Letters -> listOfNotNull(
        if (numberRow) NUMBERS.map { c(it) } else null,
        "qwertyuiop".mapIndexed { i, ch -> letter(ch.toString(), if (numberRow) null else NUMBERS[i]) },
        listOf(Key("", KeyType.Gap, 0.5f)) + "asdfghjkl".map { letter(it.toString()) } + Key("", KeyType.Gap, 0.5f),
        listOf(Key("", KeyType.Shift, 1.5f)) + "zxcvbnm".map { letter(it.toString()) } + Key("", KeyType.Delete, 1.5f),
        bottomLetters,
    )
    Page.Symbols -> listOf(
        NUMBERS.map { n -> c(n, mapOf("1" to "¹ ½ ⅓ ¼", "2" to "² ⅔", "3" to "³ ¾", "0" to "∅ ⁰")[n].orEmpty()) },
        listOf(c("@"), c("#", "№"), c("$", "€ £ ¥ ¢ ₹ zł"), c("_"), c("&"), c("-", "– — ·"), c("+", "±"), c("(", "< { ["), c(")", "> } ]"), c("/", "\\")),
        listOf(Key("=\\<", KeyType.Symbols2, 1.5f), c("*", "★ †"), c("\"", "„ ” “ « »"), c("'", "‚ ’ ‘ ‹ ›"), c(":"), c(";"), c("!", "¡"), c("?", "¿"), Key("", KeyType.Delete, 1.5f)),
        bottomSymbols,
    )
    Page.Symbols2 -> listOf(
        "~ ` | • √ π ÷ × ¶ ∆".split(' ').map { c(it) },
        "£ ¢ € ¥ ^ ° = { } \\".split(' ').map { c(it) },
        listOf(Key("?123", KeyType.Symbols, 1.5f)) + "% © ® ™ ✓ [ ]".split(' ').map { c(it) } + Key("", KeyType.Delete, 1.5f),
        bottomSymbols,
    )
    Page.Numbers -> listOf(
        listOf(c("1"), c("2"), c("3"), c("-", "+")),
        listOf(c("4"), c("5"), c("6"), Key(" ", KeyType.Space)),
        listOf(c("7"), c("8"), c("9"), Key("", KeyType.Delete)),
        listOf(c(","), c("0"), c("."), Key("", KeyType.Enter)),
    )
    Page.Phone -> listOf(
        listOf(c("1"), c("2"), c("3"), c("+", "-")),
        listOf(c("4"), c("5"), c("6"), Key(" ", KeyType.Space)),
        listOf(c("7"), c("8"), c("9"), Key("", KeyType.Delete)),
        listOf(c("*", "#"), c("0", "+"), c("#", "*"), Key("", KeyType.Enter)),
    )
}

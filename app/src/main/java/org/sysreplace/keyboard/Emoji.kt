package org.sysreplace.keyboard

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import org.sysreplace.common.SRSettings

/**
 * Emoji by group, built from Unicode ranges and filtered to the ones the phone's font can draw,
 * so no list of thousands of emoji has to ship with the app.
 */
private val GROUPS = listOf(
    "😀" to listOf(0x1F600..0x1F64F, 0x1F910..0x1F917, 0x1F920..0x1F92F, 0x1F970..0x1F97A, 0x1FAE0..0x1FAE8),
    "👋" to listOf(0x1F44A..0x1F450, 0x270A..0x270D, 0x1F918..0x1F91F, 0x1FAF0..0x1FAF8, 0x1F440..0x1F445, 0x1F466..0x1F487, 0x1F930..0x1F939, 0x1F9D1..0x1F9DD),
    "🐶" to listOf(0x1F400..0x1F43F, 0x1F980..0x1F9AE, 0x1FAB0..0x1FABD, 0x1F330..0x1F344, 0x1F490..0x1F490),
    "🍔" to listOf(0x1F345..0x1F37F, 0x1F950..0x1F96F, 0x1F9C0..0x1F9CB, 0x1FAD0..0x1FADB),
    "⚽" to listOf(0x1F380..0x1F393, 0x1F3A0..0x1F3D3, 0x26BD..0x26BE, 0x1F93C..0x1F94F),
    "🚗" to listOf(0x1F680..0x1F6C5, 0x1F3D4..0x1F3F0, 0x1F30D..0x1F320, 0x26F0..0x26FA),
    "💡" to listOf(0x1F4A1..0x1F4A1, 0x1F4B0..0x1F4FF, 0x1F9F0..0x1F9FF, 0x1FA70..0x1FA7C, 0x231A..0x231B, 0x23F0..0x23F0),
    "❤️" to listOf(0x2764..0x2764, 0x1F493..0x1F49F, 0x1F4AF..0x1F4AF, 0x2705..0x2705, 0x274C..0x274C, 0x2753..0x2757, 0x2B50..0x2B50, 0x1F534..0x1F53D, 0x1F7E0..0x1F7EB, 0x1F500..0x1F533),
)

private const val FLAGS = "PL GB US DE FR ES IT UA CZ SK LT NL BE AT CH SE NO DK FI IE PT GR HU RO BG HR SI RS TR CA MX BR AR JP KR CN IN AU NZ ZA EG IL EU UN"

/** About 1,500 font checks: done once per process, and started in the background by [prewarmEmoji]. */
private val emojiCache: List<Pair<String, List<String>>> by lazy { computeEmojiGroups() }

fun emojiGroups(): List<Pair<String, List<String>>> = emojiCache

/** Fills the emoji list on a background thread, so opening the panel doesn't wait for it. */
fun prewarmEmoji() { Thread({ emojiGroups() }, "emoji-prewarm").apply { isDaemon = true }.start() }

private fun computeEmojiGroups(): List<Pair<String, List<String>>> {
    val paint = Paint()
    fun ok(s: String) = paint.hasGlyph(s)
    val groups = GROUPS.map { (label, ranges) ->
        label to ranges.flatMap { r -> r.map { cp -> String(Character.toChars(cp)) + if (cp < 0x1F000) "\uFE0F" else "" } }.filter(::ok)
    }
    val flags = listOf("🏁", "🏳️", "🏴", "🏳️‍🌈") + FLAGS.split(' ').map { code ->
        code.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    }
    return groups + ("🏁" to flags.filter(::ok))
}

/** "system", "twemoji" or "noto" (black and white). Only changes how emoji look in the keyboard. */
val EMOJI_STYLES = listOf("system" to "Phone's own", "twemoji" to "Twemoji (colour)", "noto" to "Noto Emoji (black and white)")

private val families = HashMap<String, FontFamily?>()

/** The font for the chosen emoji style, or null for the phone's own emoji. */
fun emojiFamily(ctx: Context): FontFamily? {
    val style = SRSettings.string("kb_emoji_style", "system")
    val file = when (style) { "twemoji" -> "emoji/twemoji.ttf"; "noto" -> "emoji/noto-emoji.ttf"; else -> return null }
    return families.getOrPut(style) { runCatching { FontFamily(Typeface.createFromAsset(ctx.assets, file)) }.getOrNull() }
}

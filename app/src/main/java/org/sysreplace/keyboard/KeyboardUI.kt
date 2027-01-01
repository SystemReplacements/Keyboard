package org.sysreplace.keyboard

import android.os.SystemClock
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardCapslock
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.ContentPasteGo
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import android.view.inputmethod.EditorInfo
import org.sysreplace.common.SRSettings
import kotlin.math.abs

private fun rowHeight() = when (SRSettings.string("kb_height", "normal")) { "small" -> 46.dp; "large" -> 62.dp; else -> 54.dp }

@Composable
fun KeyboardUI(s: KeyboardService) {
    val ctx = LocalContext.current
    val dark = when (SRSettings.theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val style = keyboardStyle()
    val scheme = remember(dark, style) { keyboardScheme(ctx, style, dark).first }
    MaterialTheme(colorScheme = scheme) {
        val rowH = rowHeight()
        val rows = if (SRSettings.bool("kb_number_row", false)) 5 else 4
        Column(Modifier.fillMaxWidth().keyboardBackground(style, scheme.surfaceContainer).navigationBarsPadding()) {
            Strip(s)
            val bodyH = rowH * rows + 8.dp
            when (s.panel.value) {
                Panel.Keys -> Keys(s, rowH)
                Panel.Emoji -> EmojiPanel(s, bodyH)
                Panel.Clipboard -> if (s.clipboardAllowed.value) ClipPanel(s, bodyH) else Keys(s, rowH)
            }
        }
    }
}

// ------------------------------------------------------------------------- suggestions / toolbar

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Strip(s: KeyboardService) {
    val sugg = s.suggestions.value
    val showTools = s.toolbar.value || sugg.isEmpty() || s.panel.value != Panel.Keys
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!showTools || s.toolbar.value) StripIcon(Icons.Outlined.Apps, "Tools", if (s.toolbar.value) c.primary else c.onSurfaceVariant) {
            s.toolbar.value = !s.toolbar.value
        }
        if (showTools) {
            LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (s.clipboardAllowed.value) item { StripIcon(Icons.Outlined.ContentPasteGo, "Clipboard", if (s.panel.value == Panel.Clipboard) c.primary else c.onSurfaceVariant) {
                    s.panel.value = if (s.panel.value == Panel.Clipboard) Panel.Keys else Panel.Clipboard } }
                item { StripIcon(Icons.Outlined.EmojiEmotions, "Emoji", if (s.panel.value == Panel.Emoji) c.primary else c.onSurfaceVariant) {
                    s.panel.value = if (s.panel.value == Panel.Emoji) Panel.Keys else Panel.Emoji } }
                item { StripIcon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Left") { s.moveCursor(-1) } }
                item { StripIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Right") { s.moveCursor(1) } }
                item { StripIcon(Icons.Outlined.SelectAll, "Select all") { s.menu(android.R.id.selectAll) } }
                item { StripIcon(Icons.Outlined.ContentCopy, "Copy") { s.menu(android.R.id.copy) } }
                item { StripIcon(Icons.Outlined.ContentPaste, "Paste") { s.menu(android.R.id.paste) } }
                item { StripIcon(Icons.AutoMirrored.Filled.Undo, "Undo") { s.undo() } }
                item { StripIcon(Icons.Outlined.Settings, "Settings") { s.openSettings() } }
            }
            StripIcon(Icons.Outlined.KeyboardHide, "Hide keyboard") { s.hide() }
        } else {
            // Best match in the middle, like most keyboards.
            val order = when (sugg.size) { 1 -> listOf(null, sugg[0], null); 2 -> listOf(sugg[1], sugg[0], null); else -> listOf(sugg[1], sugg[0], sugg[2]) }
            order.forEachIndexed { i, w ->
                if (i > 0) Box(Modifier.width(1.dp).height(20.dp).background(c.outlineVariant))
                Box(Modifier.weight(1f).fillMaxHeight().then(if (w != null) Modifier.combinedClickable(
                    onClick = { s.pick(w) }, onLongClick = { s.forget(w) }) else Modifier), contentAlignment = Alignment.Center) {
                    if (w != null) Text(w, color = c.onSurface, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (i == 1) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
        }
    }
}

@Composable
private fun StripIcon(icon: ImageVector, desc: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) { Icon(icon, desc, tint = tint, modifier = Modifier.size(22.dp)) }
}

// ------------------------------------------------------------------------------------------ keys

/** The part of a key's width, at each side, where a tap may go to the neighbouring key when that one is far likelier. */
private const val EDGE = 0.22f

@Composable
private fun Keys(s: KeyboardService, rowH: Dp) {
    val rows = layout(s.page.value, SRSettings.bool("kb_number_row", false))
    // Number and phone pads are narrower on wide (landscape) screens.
    val pad = s.page.value == Page.Numbers || s.page.value == Page.Phone
    Column(Modifier.fillMaxWidth().padding(horizontal = if (pad && LocalConfiguration.current.screenWidthDp > 600) 120.dp else 3.dp, vertical = 4.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().height(rowH)) {
                row.forEachIndexed { i, k -> KeyView(k, s, row.getOrNull(i - 1), row.getOrNull(i + 1)) }
            }
        }
    }
}

@Composable
private fun RowScope.KeyView(key: Key, s: KeyboardService, left: Key? = null, right: Key? = null) {
    if (key.type == KeyType.Gap) { Spacer(Modifier.weight(key.width)); return }
    val c = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var pressed by remember { mutableStateOf(false) }
    var popup by remember { mutableStateOf(false) }
    var sel by remember { mutableIntStateOf(0) }
    var keyX by remember { mutableFloatStateOf(0f) }
    var keyW by remember { mutableIntStateOf(1) }
    var keyH by remember { mutableIntStateOf(1) }
    val screenW = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val shift = s.shift.value
    val functional = key.type in listOf(KeyType.Shift, KeyType.Delete, KeyType.Symbols, KeyType.Symbols2, KeyType.Letters)
    val accent = key.type == KeyType.Enter || (key.type == KeyType.Shift && shift == Shift.Locked)
    val bg = when {
        accent -> c.primary
        pressed -> c.surfaceVariant
        functional -> c.secondaryContainer
        else -> c.surfaceContainerHighest
    }
    val fg = if (accent) c.onPrimary else if (functional) c.onSecondaryContainer else c.onSurface
    val popups = key.popups.map { s.shown(it) }
    // Where the long-press row starts, relative to the key, so it stays on screen.
    val cell = keyW.toFloat().coerceAtLeast(with(density) { 36.dp.toPx() })
    val popupLeft = if (popups.isEmpty()) 0f else minOf(0f, screenW - (keyX + popups.size * cell)).coerceAtLeast(-keyX)
    val borders = SRSettings.bool("kb_borders", false)
    // The touch handler outlives recompositions; it reads the latest position through these.
    val leftNow by rememberUpdatedState(popupLeft)
    val cellNow by rememberUpdatedState(cell)
    // Shift changes the popups' case: read through this, so the handler isn't restarted (dropping a press) when it flips.
    val popupsNow by rememberUpdatedState(popups)

    Box(
        // The touch area takes in the gaps around the key (taps there used to do nothing); only the drawn key is inset.
        Modifier.weight(key.width).fillMaxHeight()
            .pointerInput(key, left, right) {
                val longMs = 380L
                val slop = 18.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    s.feedback(key.type)
                    val t0 = SystemClock.uptimeMillis()
                    var long = false
                    var moved = false
                    var steps = 0
                    var lastRepeat = 0L
                    while (true) {
                        val ev = withTimeoutOrNull(40) { awaitPointerEvent() }
                        val now = SystemClock.uptimeMillis()
                        // Checked on every event too: a finger that moves a little still long-presses.
                        run {
                            if (!long && !moved && now - t0 >= longMs) {
                                long = when (key.type) {
                                    KeyType.Char -> popupsNow.isNotEmpty().also { if (it) { popup = true; sel = 0 } }
                                    KeyType.Delete, KeyType.Shift, KeyType.Space -> true
                                    else -> false
                                }
                                if (long) when (key.type) {
                                    KeyType.Shift -> s.shift.value = Shift.Locked
                                    KeyType.Space -> s.pickKeyboard()
                                    else -> {}
                                }
                            }
                            if (long && key.type == KeyType.Delete && now - lastRepeat >= 55) { s.delete(); lastRepeat = now }
                        }
                        if (ev == null) continue
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: continue
                        if (!ch.pressed) { ch.consume(); break }
                        val dx = ch.position.x - down.position.x
                        when {
                            popup -> sel = ((ch.position.x - leftNow) / cellNow).toInt().coerceIn(0, popupsNow.size - 1)
                            long -> {}
                            key.type == KeyType.Space && SRSettings.bool("kb_space_swipe", true) && (moved || abs(dx) > slop) -> {
                                moved = true
                                val n = (dx / 11.dp.toPx()).toInt()
                                if (n != steps) { s.moveCursor(n - steps); steps = n }
                            }
                            key.type == KeyType.Delete && SRSettings.bool("kb_delete_swipe", true) && (moved || dx < -slop) -> {
                                moved = true
                                val n = (-dx / 36.dp.toPx()).toInt()
                                if (n > steps) { repeat(n - steps) { s.deleteWord() }; steps = n }
                            }
                        }
                        ch.consume()
                    }
                    pressed = false
                    when {
                        popup -> { popup = false; popupsNow.getOrNull(sel)?.let(s::onPopup) }
                        // Near the left or right edge, the neighbour may be the key meant (see nudge).
                        !long && !moved -> s.onKey(when {
                            key.type != KeyType.Char -> key
                            down.position.x < size.width * EDGE -> s.nudge(key, left)
                            down.position.x > size.width * (1 - EDGE) -> s.nudge(key, right)
                            else -> key
                        })
                    }
                }
            }
            .padding(horizontal = 2.5.dp, vertical = 4.dp)
            .onGloballyPositioned { keyX = it.positionInWindow().x; keyW = it.size.width; keyH = it.size.height }
            .shadow(if (borders) 1.dp else 0.dp, RoundedCornerShape(7.dp))
            .clip(RoundedCornerShape(7.dp)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        KeyLabel(key, s, fg)
        if (key.hint && popups.isNotEmpty() && SRSettings.bool("kb_hints", true))
            Text(popups[0], fontSize = 10.sp, color = fg.copy(alpha = 0.55f), modifier = Modifier.align(Alignment.TopEnd).padding(top = 1.dp, end = 4.dp))

        val previewH = (keyH * 1.25f).toInt()
        if (pressed && !popup && key.type == KeyType.Char && SRSettings.bool("kb_preview", true)) {
            Popup(offset = IntOffset(0, -previewH - 6), properties = PopupProperties(focusable = false, clippingEnabled = false)) {
                Box(Modifier.width(with(density) { keyW.toDp() }).height(with(density) { previewH.toDp() })
                    .shadow(4.dp, RoundedCornerShape(10.dp)).background(c.surfaceContainerHighest.compositeOver(c.surfaceContainer), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center) {
                    Text(s.shown(if (key.text == ",") s.commaKey.value else key.text), fontSize = 28.sp, color = c.onSurface)
                }
            }
        }
        if (popup) {
            val cellDp = with(density) { cell.toDp() }
            Popup(offset = IntOffset(popupLeft.toInt(), -keyH - 10), properties = PopupProperties(focusable = false, clippingEnabled = false)) {
                Row(Modifier.shadow(6.dp, RoundedCornerShape(10.dp)).background(c.surfaceContainerHighest.compositeOver(c.surfaceContainer), RoundedCornerShape(10.dp))) {
                    popups.forEachIndexed { i, p ->
                        Box(Modifier.width(cellDp).height(with(density) { keyH.toDp() })
                            .background(if (i == sel) c.primary else Color.Transparent, RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center) {
                            Text(p, fontSize = if (p.length > 2) 14.sp else 22.sp, color = if (i == sel) c.onPrimary else c.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyLabel(key: Key, s: KeyboardService, fg: Color) {
    val iconMod = Modifier.size(22.dp)
    when (key.type) {
        KeyType.Shift -> Icon(if (s.shift.value == Shift.Locked) Icons.Filled.KeyboardCapslock else Icons.Outlined.ArrowUpward, "Shift",
            tint = if (s.shift.value == Shift.On) MaterialTheme.colorScheme.primary else fg, modifier = iconMod)
        KeyType.Delete -> Icon(Icons.AutoMirrored.Outlined.Backspace, "Delete", tint = fg, modifier = iconMod)
        KeyType.Enter -> Icon(when (s.enterAction.value) {
            EditorInfo.IME_ACTION_SEARCH -> Icons.Filled.Search
            EditorInfo.IME_ACTION_SEND -> Icons.AutoMirrored.Filled.Send
            EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT -> Icons.AutoMirrored.Filled.ArrowForward
            EditorInfo.IME_ACTION_DONE -> Icons.Filled.Check
            else -> Icons.AutoMirrored.Filled.KeyboardReturn
        }, "Enter", tint = fg, modifier = iconMod)
        KeyType.Space -> Text(if (s.page.value == Page.Letters) "SR" else "", fontSize = 11.sp, color = fg.copy(alpha = 0.4f))
        KeyType.Symbols, KeyType.Symbols2, KeyType.Letters -> Text(key.text, fontSize = 14.sp, color = fg, fontWeight = FontWeight.Medium)
        else -> {
            val t = s.shown(if (key.text == ",") s.commaKey.value else key.text)
            Text(t, fontSize = if (t.length > 1) 16.sp else 22.sp, color = fg, textAlign = TextAlign.Center)
        }
    }
}

// ----------------------------------------------------------------------------------------- emoji

@Composable
private fun EmojiPanel(s: KeyboardService, height: Dp) {
    val c = MaterialTheme.colorScheme
    val groups = emojiGroups() // computed once per process
    val family = emojiFamily(LocalContext.current)
    var tab by remember { mutableIntStateOf(if (s.recentEmoji().isEmpty()) 1 else 0) }
    Column(Modifier.fillMaxWidth().height(height)) {
        val list = if (tab == 0) s.recentEmoji() else groups[tab - 1].second
        if (list.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Emoji you use show up here", color = c.onSurfaceVariant)
        } else LazyVerticalGrid(GridCells.Adaptive(46.dp), Modifier.weight(1f).fillMaxWidth().padding(horizontal = 4.dp)) {
            items(list) { e ->
                Box(Modifier.height(46.dp).clip(RoundedCornerShape(8.dp)).combinedClickableCompat { s.typeEmoji(e) }, contentAlignment = Alignment.Center) {
                    Text(e, fontSize = 26.sp, fontFamily = family, color = c.onSurface)
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(44.dp).background(c.surfaceContainerHigh), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { s.panel.value = Panel.Keys }) { Text("ABC", color = c.onSurface, fontWeight = FontWeight.Medium) }
            LazyRow(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                item { EmojiTab(tab == 0, null, family) { tab = 0 } }
                items(groups.size) { i -> EmojiTab(tab == i + 1, groups[i].first, family) { tab = i + 1 } }
            }
            IconButton(onClick = { s.feedback(KeyType.Delete); s.delete() }) { Icon(Icons.AutoMirrored.Outlined.Backspace, "Delete", tint = c.onSurface) }
        }
    }
}

@Composable
private fun EmojiTab(selected: Boolean, label: String?, family: androidx.compose.ui.text.font.FontFamily?, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.size(40.dp).padding(2.dp).clip(RoundedCornerShape(8.dp))
        .background(if (selected) c.secondaryContainer else Color.Transparent).combinedClickableCompat(onClick), contentAlignment = Alignment.Center) {
        if (label == null) Icon(Icons.Outlined.Schedule, "Recent", tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp))
        else Text(label, fontSize = 18.sp, fontFamily = family, color = c.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit) = combinedClickable(onClick = onClick)

// ------------------------------------------------------------------------------------- clipboard

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClipPanel(s: KeyboardService, height: Dp) {
    val c = MaterialTheme.colorScheme
    val on = SRSettings.bool("kb_clipboard", true)
    val items = s.pinned.toList() + s.clips.filter { it !in s.pinned }
    Column(Modifier.fillMaxWidth().height(height)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Clipboard", color = c.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (s.clips.isNotEmpty()) TextButton(onClick = { s.clearClips() }) { Text("Clear") }
            IconButton(onClick = { s.panel.value = Panel.Keys }) { Icon(Icons.Outlined.Close, "Close", tint = c.onSurfaceVariant) }
        }
        if (items.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(if (on) "Text you copy shows up here. Tap to paste, pin to keep." else "Clipboard history is off in the settings.",
                color = c.onSurfaceVariant, textAlign = TextAlign.Center)
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items, key = { it }) { t ->
                val pin = t in s.pinned
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(c.surfaceContainerHighest)
                    .combinedClickable(onClick = { s.paste(t) }), verticalAlignment = Alignment.CenterVertically) {
                    Text(t, maxLines = 2, overflow = TextOverflow.Ellipsis, color = c.onSurface, fontSize = 14.sp,
                        modifier = Modifier.weight(1f).padding(start = 12.dp, top = 10.dp, bottom = 10.dp))
                    IconButton(onClick = { s.togglePin(t) }) {
                        Icon(if (pin) Icons.Filled.PushPin else Icons.Outlined.PushPin, if (pin) "Unpin" else "Pin",
                            tint = if (pin) c.primary else c.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    if (!pin) IconButton(onClick = { s.clips.remove(t) }) { Icon(Icons.Outlined.Close, "Remove", tint = c.onSurfaceVariant, modifier = Modifier.size(20.dp)) }
                }
            }
        }
        HorizontalDivider(color = c.outlineVariant)
    }
}

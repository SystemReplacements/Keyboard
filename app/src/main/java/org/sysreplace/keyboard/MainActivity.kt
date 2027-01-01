package org.sysreplace.keyboard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.sysreplace.common.ActionSetting
import org.sysreplace.common.PrefChoice
import org.sysreplace.common.PrefSwitch
import org.sysreplace.common.Release
import org.sysreplace.common.SRActivity
import org.sysreplace.common.SRAppTheme
import org.sysreplace.common.SRSettings
import org.sysreplace.common.SettingsScreen
import org.sysreplace.common.SettingsSection
import java.io.File

class MainActivity : SRActivity() {
    /** Bumped when the activity comes back, so the setup steps re-check. */
    private val resumed = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SRAppTheme { App(resumed.intValue) } }
    }

    override fun onResume() { super.onResume(); resumed.intValue++ }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) resumed.intValue++   // the keyboard picker is a dialog, not a new screen
    }
}

/** Empty until the first public release; entries start from then on. */
private val CHANGELOG = emptyList<Release>()

private fun enabled(ctx: Context) = (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
    .enabledInputMethodList.any { it.packageName == ctx.packageName }

private fun chosen(ctx: Context) = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
    ?.startsWith(ctx.packageName + "/") == true

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(resumed: Int) {
    val ctx = LocalContext.current
    var settings by rememberSaveable { mutableStateOf(false) }
    if (settings) { KeyboardSettings { settings = false }; return }
    val on = remember(resumed) { enabled(ctx) }
    val default = remember(resumed) { chosen(ctx) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Keyboard") }, actions = {
            IconButton(onClick = { settings = true }) { Icon(Icons.Outlined.Settings, "Settings") }
        })
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (!on || !default) Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Set up", style = MaterialTheme.typography.titleMedium)
                    Step(1, "Turn on Keyboard in the system settings", on, "Turn on") {
                        ctx.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    }
                    Step(2, "Choose it as the keyboard you type with", default, "Choose", enabled = on) {
                        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
                    }
                    Text("Android warns that a keyboard can see what you type. This one keeps learned words on your phone " +
                        "and never sends anything anywhere.", style = MaterialTheme.typography.bodySmall)
                }
            }
            var text by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Try it here") }, minLines = 3)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tips", style = MaterialTheme.typography.titleMedium)
                    listOf(
                        "Hold a key for accents (ą ć ę ł ń ó ś ź ż) and more symbols.",
                        "Slide on the space bar to move the cursor; hold it to switch keyboards.",
                        "Slide left from Delete to delete whole words; hold it to keep deleting.",
                        "Double-tap Shift for caps lock; double-tap space for a full stop.",
                        "Hold the comma for emoji. The bar on top has clipboard history, emoji and editing keys.",
                        "Hold a suggestion to forget that word.",
                    ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String, done: Boolean, button: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (done) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, Modifier.size(22.dp),
            tint = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer)
        Spacer(Modifier.width(12.dp))
        Text("$n. $text", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (!done) Button(onClick = onClick, enabled = enabled) { Text(button) }
    }
}

@Composable
private fun KeyboardSettings(onBack: () -> Unit) {
    val ctx = LocalContext.current
    var learned by remember { mutableIntStateOf(countLearned(ctx)) }
    SettingsScreen("Keyboard", CHANGELOG, onBack = onBack, dataSummary = "Deletes learned words, pinned clipboard items and settings") {
        SettingsSection("Keys", "Theme, number row, height, emoji style") {
            PrefChoice("kb_style", "system", "Theme", KEYBOARD_STYLES)
            PrefSwitch("kb_number_row", false, "Number row", "Always show 1–0 above the letters")
            PrefSwitch("kb_hints", true, "Key hints", "Small numbers on the top row; hold the key to type them")
            PrefSwitch("kb_preview", true, "Show the key you press", "A bigger letter above your finger")
            PrefSwitch("kb_borders", false, "Key shadows")
            PrefChoice("kb_height", "normal", "Keyboard height", listOf("small" to "Small", "normal" to "Normal", "large" to "Large"))
            PrefChoice("kb_emoji_style", "system", "Emoji style", EMOJI_STYLES)
            Text("The emoji style changes the emoji in the keyboard. Apps still show emoji in the phone's own style.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
        SettingsSection("Typing", "Capitals, full stop, cursor control") {
            PrefSwitch("kb_auto_caps", true, "Capitalise sentences", "Shift turns on at the start of a sentence")
            PrefSwitch("kb_double_space", true, "Double space for a full stop")
            PrefSwitch("kb_space_swipe", true, "Slide on space to move the cursor")
            PrefSwitch("kb_delete_swipe", true, "Slide from Delete to delete words")
        }
        SettingsSection("Suggestions", "Word suggestions, autocorrection and learned words") {
            PrefSwitch("kb_suggest", true, "Word suggestions", "Above the keys while you type")
            PrefChoice("kb_dict", "both", "Suggestion languages", listOf(
                "both" to "English and Polish", "en" to "English", "pl" to "Polish", "none" to "None, only words you type"))
            PrefChoice("kb_autocorrect", "normal", "Autocorrection", listOf(
                "off" to "Off", "mild" to "Mild: only clear slips in longer words", "normal" to "Normal",
                "strong" to "Strong: also two slips and rarer words"))
            PrefSwitch("kb_always_suggest", false, "Also in fields that ask for none", "Some apps turn suggestions off in their text fields")
            PrefSwitch("kb_learn", true, "Learn new words", "Never in password fields or incognito tabs")
            ActionSetting("Forget learned words", if (learned == 0) "Nothing learned yet" else "$learned words and word pairs") {
                File(ctx.filesDir, "words.txt").delete()
                // A running keyboard keeps its words in memory; this tells it to drop them too.
                SRSettings.set("kb_forget", System.currentTimeMillis().toString())
                learned = 0
                Toast.makeText(ctx, "Learned words forgotten", Toast.LENGTH_SHORT).show()
            }
        }
        SettingsSection("Clipboard and feedback", "Clipboard history, vibration, sound") {
            PrefSwitch("kb_clipboard", true, "Clipboard history", "Kept only while the keyboard runs; pinned items stay")
            PrefSwitch("kb_vibrate", true, "Vibrate on key press")
            PrefSwitch("kb_sound", false, "Sound on key press")
        }
    }
}

private fun countLearned(ctx: Context) =
    runCatching { File(ctx.filesDir, "words.txt").readLines().count { it.startsWith("w\t") || it.startsWith("n\t") } }.getOrDefault(0)

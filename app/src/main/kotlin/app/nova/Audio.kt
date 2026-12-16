package app.nova

import android.content.Context
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.nova.core.common.Trash
import app.nova.core.common.stampLine
import java.io.File

/** Band sliders, bass boost and virtualizer. Only what this device's audio effects support is shown. */
@Composable
fun EqualizerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val bands = remember { EqualizerHolder.bands() }
    val range = remember { EqualizerHolder.range() }
    var version by remember { mutableIntStateOf(0) }
    val levels = remember(version) { EqualizerHolder.levels() }
    var bass by remember(version) { mutableStateOf(EqualizerHolder.strength(context, "bass").toFloat()) }
    var surround by remember(version) { mutableStateOf(EqualizerHolder.strength(context, "virtualizer").toFloat()) }
    val saved = remember(version) { EqualizerHolder.saved(context) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.equalizer)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (bands.isEmpty()) Text(stringResource(R.string.equalizer_unavailable))
                bands.forEachIndexed { index, hertz ->
                    var level by remember(version) { mutableStateOf(levels.getOrElse(index) { 0 }.toFloat()) }
                    Text(if (hertz >= 1000) "${hertz / 1000} kHz" else "$hertz Hz", style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = level,
                        onValueChange = {
                            level = it
                            EqualizerHolder.setBand(context, index, it.toInt())
                        },
                        valueRange = range,
                    )
                }
                if (EqualizerHolder.hasBass()) {
                    Text(stringResource(R.string.bass_boost))
                    Slider(bass, { bass = it; EqualizerHolder.setStrength(context, "bass", it.toInt()) }, valueRange = 0f..1000f)
                }
                if (EqualizerHolder.hasVirtualizer()) {
                    Text(stringResource(R.string.surround))
                    Slider(surround, { surround = it; EqualizerHolder.setStrength(context, "virtualizer", it.toInt()) }, valueRange = 0f..1000f)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    saved.forEach { name ->
                        AssistChip(
                            onClick = {
                                EqualizerHolder.load(context, name)
                                version++
                            },
                            label = { Text(name) },
                        )
                    }
                }
                Row {
                    TextButton(enabled = bands.isNotEmpty(), onClick = {
                        EqualizerHolder.save(context)
                        version++
                    }) { Text(stringResource(R.string.save_preset)) }
                    TextButton(onClick = {
                        EqualizerHolder.reset(context)
                        version++
                    }) { Text(stringResource(R.string.reset)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

/** Edits the .lrc file beside a song; "stamp" writes the current playback time on the cursor's line. */
@Composable
fun LyricsEditorDialog(song: File, position: () -> Long, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val target = remember(song) { File(song.path.substringBeforeLast('.') + ".lrc") }
    // An unreadable or oversized file is never offered for overwriting.
    val original = remember(song) {
        if (!target.exists()) "" else runCatching { check(target.length() < 500_000); target.readText() }.getOrNull()
    }
    var value by remember { mutableStateOf(TextFieldValue(original.orEmpty())) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_lyrics)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp),
                )
                TextButton(onClick = {
                    val (text, cursor) = stampLine(value.text, value.selection.start, position())
                    value = TextFieldValue(text, TextRange(cursor))
                }) { Text(stringResource(R.string.stamp_time)) }
                Text(stringResource(R.string.lyrics_help), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = original != null && value.text.isNotBlank(),
                onClick = {
                    val result = runCatching {
                        // The previous version stays recoverable.
                        if (target.exists() && value.text != original) {
                            Trash(File(android.os.Environment.getExternalStorageDirectory(), TRASH_DIR)).put(target)
                        }
                        target.writeText(value.text)
                    }
                    toast(context, if (result.isSuccess) R.string.saved else R.string.op_failed)
                    if (result.isSuccess) onSaved()
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

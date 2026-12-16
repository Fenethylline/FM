package app.nova

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.Duplicates
import app.nova.core.common.LyricLine
import app.nova.core.common.SortKey
import app.nova.core.common.Trash
import app.nova.core.design.LocalNovaTokens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Nothing is selected or removed automatically; each copy goes to trash only when tapped and confirmed. */
@Composable
fun DuplicatesScreen(modifier: Modifier, trash: Trash, onExit: () -> Unit) {
    var groups by remember { mutableStateOf<List<List<File>>?>(null) }
    var doomed by remember { mutableStateOf<File?>(null) }
    var version by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val color = LocalNovaTokens.current.onBackground
    val failed = stringResource(R.string.op_failed)
    BackHandler(onBack = onExit)
    LaunchedEffect(version) {
        groups = null
        val root = Environment.getExternalStorageDirectory()
        val files = Category.entries.filter { it.extensions.isNotEmpty() }
            .flatMap { loadItems(root, it, "", false, SortKey.NAME, true).orEmpty() }
            .map { it.file }
        groups = withContext(Dispatchers.IO) { Duplicates.find(files) }
    }
    Column(modifier.padding(horizontal = 16.dp)) {
        ScreenHeader(stringResource(R.string.duplicates), onExit)
        val current = groups
        if (current == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (current.isEmpty()) {
            Text(stringResource(R.string.empty), color = color)
        } else {
            LazyColumn {
                items(current) { group ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Text(sizeText(group.first().length()), color = color)
                        group.forEach { file ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(file.path, color = color, modifier = Modifier.weight(1f))
                                TextButton(onClick = { doomed = file }) { Text(stringResource(R.string.delete)) }
                            }
                        }
                    }
                }
            }
        }
    }
    doomed?.let { file ->
        AlertDialog(
            onDismissRequest = { doomed = null },
            text = { Text(stringResource(R.string.trash_confirm, 1) + "\n" + file.path) },
            confirmButton = {
                TextButton(onClick = {
                    doomed = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { runCatching { trash.put(file) } }
                        if (result.isFailure) Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
                        version++
                    }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { doomed = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun Lyrics(lines: List<LyricLine>, position: Long, onSeek: (Long) -> Unit) {
    val current = lines.indexOfLast { it.timeMillis <= position }
    val state = rememberLazyListState()
    LaunchedEffect(current) { if (current >= 0) state.animateScrollToItem(current) }
    LazyColumn(state = state, modifier = Modifier.fillMaxWidth().heightIn(max = 140.dp)) {
        itemsIndexed(lines) { index, line ->
            Text(
                line.text,
                color = if (index == current) MaterialTheme.colorScheme.primary else LocalNovaTokens.current.onBackground,
                modifier = Modifier.fillMaxWidth().clickable { onSeek(line.timeMillis) }.padding(4.dp),
            )
        }
    }
}

/** Wraps the device's audio effects. Preset -1 is off, [CUSTOM] uses the saved band levels. */
object EqualizerHolder {
    private const val CUSTOM = -2
    private var equalizer: Equalizer? = null
    private var bass: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    private fun prefs(context: Context) = context.getSharedPreferences("audio", Context.MODE_PRIVATE)

    fun attach(context: Context, session: Int) {
        equalizer = runCatching { Equalizer(0, session) }.getOrNull()
        bass = runCatching { BassBoost(0, session) }.getOrNull()
        virtualizer = runCatching { Virtualizer(0, session) }.getOrNull()
        restore(context)
    }

    private fun restore(context: Context) {
        val store = prefs(context)
        val preset = store.getInt("preset", -1)
        if (preset == CUSTOM) applyBands(parse(store.getString("bands", ""))) else applyPreset(preset)
        applyStrength("bass", store.getInt("bass", 0))
        applyStrength("virtualizer", store.getInt("virtualizer", 0))
    }

    fun presets(): List<String> = runCatching {
        val effect = equalizer ?: return emptyList()
        (0 until effect.numberOfPresets).map { effect.getPresetName(it.toShort()) }
    }.getOrDefault(emptyList())

    /** Centre frequency of every band in hertz. */
    fun bands(): List<Int> = runCatching {
        val effect = equalizer ?: return emptyList()
        (0 until effect.numberOfBands).map { effect.getCenterFreq(it.toShort()) / 1000 }
    }.getOrDefault(emptyList())

    fun range(): ClosedFloatingPointRange<Float> = runCatching {
        val limits = equalizer!!.bandLevelRange
        limits[0].toFloat()..limits[1].toFloat()
    }.getOrDefault(-1500f..1500f)

    fun levels(): List<Int> = runCatching {
        val effect = equalizer ?: return emptyList()
        (0 until effect.numberOfBands).map { effect.getBandLevel(it.toShort()).toInt() }
    }.getOrDefault(emptyList())

    fun hasBass() = bass?.strengthSupported == true

    fun hasVirtualizer() = virtualizer?.strengthSupported == true

    fun strength(context: Context, key: String) = prefs(context).getInt(key, 0)

    fun choose(context: Context, preset: Int) {
        prefs(context).edit().putInt("preset", preset).apply()
        applyPreset(preset)
    }

    fun setBand(context: Context, band: Int, level: Int) {
        runCatching {
            equalizer?.let {
                it.setBandLevel(band.toShort(), level.toShort())
                it.enabled = true
            }
        }
        prefs(context).edit().putInt("preset", CUSTOM).putString("bands", levels().joinToString(",")).apply()
    }

    fun setStrength(context: Context, key: String, value: Int) {
        prefs(context).edit().putInt(key, value).apply()
        applyStrength(key, value)
    }

    fun saved(context: Context): List<String> =
        prefs(context).all.keys.filter { it.startsWith("saved:") }.map { it.removePrefix("saved:") }.sorted()

    fun save(context: Context) {
        var number = 1
        while (prefs(context).contains("saved:EQ $number")) number++
        prefs(context).edit().putString("saved:EQ $number", levels().joinToString(",")).apply()
    }

    fun load(context: Context, name: String) {
        val values = prefs(context).getString("saved:$name", "").orEmpty()
        prefs(context).edit().putInt("preset", CUSTOM).putString("bands", values).apply()
        applyBands(parse(values))
    }

    fun reset(context: Context) {
        prefs(context).edit().putInt("preset", -1).remove("bands").putInt("bass", 0).putInt("virtualizer", 0).apply()
        applyBands(List(bands().size) { 0 })
        restore(context)
    }

    private fun parse(text: String?) = text.orEmpty().split(",").mapNotNull { it.toIntOrNull() }

    private fun applyBands(values: List<Int>) {
        runCatching {
            equalizer?.let { effect ->
                values.take(effect.numberOfBands.toInt()).forEachIndexed { band, level ->
                    effect.setBandLevel(band.toShort(), level.toShort())
                }
                effect.enabled = true
            }
        }
    }

    private fun applyPreset(preset: Int) {
        runCatching {
            equalizer?.let {
                if (preset >= 0) it.usePreset(preset.toShort())
                it.enabled = preset >= 0
            }
        }
    }

    private fun applyStrength(key: String, value: Int) {
        runCatching {
            if (key == "bass") {
                bass?.let {
                    it.setStrength(value.toShort())
                    it.enabled = value > 0
                }
            } else {
                virtualizer?.let {
                    it.setStrength(value.toShort())
                    it.enabled = value > 0
                }
            }
        }
    }

    fun release() {
        equalizer?.release()
        bass?.release()
        virtualizer?.release()
        equalizer = null
        bass = null
        virtualizer = null
    }
}

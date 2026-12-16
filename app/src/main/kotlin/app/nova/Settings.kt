package app.nova

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.nova.core.common.ThemeSpec
import app.nova.core.design.IconSize
import app.nova.core.design.LocalNovaTokens
import app.nova.core.design.NeuCard
import app.nova.core.design.Space
import app.nova.core.design.rgb

data class AppSettings(
    val themeMode: Int,
    val animations: Boolean,
    val accent: Int,
    val style: Int = 0,
    val fontScale: Float = 1f,
    val spec: ThemeSpec = ThemeSpec(0x6C7CFF, -1, 6, 24),
)

/** Theme gallery groups: 0 all, 1 dark, 2 light, 3 colourful, 4 glass, 5 minimal. */
private val categories = listOf(
    R.string.cat_all_themes, R.string.theme_cat_dark, R.string.theme_cat_light,
    R.string.theme_cat_colorful, R.string.theme_cat_glass, R.string.theme_cat_minimal,
)

private class Preset(val name: String, val category: Int, val spec: ThemeSpec)

private val presets = listOf(
    Preset("Nebula", 1, ThemeSpec(0x7B5CFF, -1, 6, 24)),
    Preset("Ocean", 1, ThemeSpec(0x1E9BFF, 0x0B1422, 7, 26)),
    Preset("Emerald", 1, ThemeSpec(0x00BFA5, 0x0C1715, 6, 22)),
    Preset("Ruby", 1, ThemeSpec(0xE83E6B, 0x170D12, 6, 24)),
    Preset("AMOLED", 1, ThemeSpec(0x9A7BFF, 0x000000, 0, 24)),
    Preset("Midnight", 1, ThemeSpec(0x5C8DFF, 0x0A0E1A, 6, 24)),
    Preset("Graphite", 1, ThemeSpec(0xFF9F43, 0x1B1B1F, 5, 20)),
    Preset("Forest", 1, ThemeSpec(0x4CAF50, 0x0F1A12, 6, 24)),
    Preset("Snow", 2, ThemeSpec(0x5B4BE0, 0xE9ECF4, 6, 24)),
    Preset("Sand", 2, ThemeSpec(0xD9822B, 0xF1E9DC, 6, 24)),
    Preset("Mint", 2, ThemeSpec(0x0FA38A, 0xE3F1EC, 6, 24)),
    Preset("Lavender", 2, ThemeSpec(0x7B5CFF, 0xECE8F6, 6, 26)),
    Preset("Rose", 2, ThemeSpec(0xE83E6B, 0xF6E7EB, 6, 24)),
    Preset("Sunset", 3, ThemeSpec(0xFF6B35, 0x2A1420, 6, 28, 3)),
    Preset("Candy", 3, ThemeSpec(0xFF4FA3, 0x2B1530, 7, 30, 3)),
    Preset("Lime", 3, ThemeSpec(0x9BE000, 0x13190A, 6, 24, 3)),
    Preset("Aqua", 3, ThemeSpec(0x00D4FF, 0x08202A, 6, 28, 3)),
    Preset("Aurora Glass", 4, ThemeSpec(0x7B5CFF, 0x10122B, 8, 28, 1)),
    Preset("Ice Glass", 4, ThemeSpec(0x5CC8FF, 0x0B1A2A, 8, 28, 1)),
    Preset("Rose Glass", 4, ThemeSpec(0xFF5C9A, 0x240F1C, 8, 28, 1)),
    Preset("Frost Glass", 4, ThemeSpec(0x4B6CFF, 0xDCE6F5, 6, 28, 1)),
    Preset("Paper", 5, ThemeSpec(0x111111, 0xFFFFFF, 0, 12, 2)),
    Preset("Ink", 5, ThemeSpec(0xFFFFFF, 0x101010, 0, 12, 2)),
    Preset("Slate", 5, ThemeSpec(0x4C8DFF, 0x1C2128, 0, 16, 2)),
    Preset("Sepia", 5, ThemeSpec(0xB5651D, 0xF3EAD7, 0, 14, 2)),
)

private val accents = listOf(
    0x1E7BFF, 0x7B5CFF, 0xE8890C, 0x16A765, 0xE83E6B, 0x00A3A3, 0xFF5252, 0xFFC107,
    0x9C27B0, 0x3F51B5, 0x8BC34A, 0xFF7043, 0x00BCD4, 0xEC407A, 0x795548, 0x607D8B,
)

private val styles = listOf(
    R.string.style_neu, R.string.style_glass, R.string.style_flat, R.string.style_clay, R.string.style_skeu,
    R.string.style_liquid, R.string.style_aurora, R.string.style_cyber, R.string.style_fluent, R.string.style_m3,
    R.string.style_outline, R.string.style_premium, R.string.style_softui, R.string.style_hybrid,
)

private val settingCategories = listOf(
    R.string.cat_appearance, R.string.cat_themes, R.string.cat_colors, R.string.cat_animations, R.string.cat_files,
    R.string.cat_storage, R.string.cat_video, R.string.cat_privacy, R.string.cat_performance, R.string.cat_accessibility,
    R.string.cat_language, R.string.cat_about,
)

/** View and visibility choices used by the file browser. */
object Display {
    private fun prefs(context: Context) = context.getSharedPreferences("display", Context.MODE_PRIVATE)
    fun view(context: Context) = prefs(context).getInt("view", 0)
    fun setView(context: Context, value: Int) = prefs(context).edit().putInt("view", value).apply()
    fun hidden(context: Context) = prefs(context).getBoolean("hidden", false)
    fun setHidden(context: Context, value: Boolean) = prefs(context).edit().putBoolean("hidden", value).apply()
}

val viewLabels = listOf(R.string.view_list, R.string.view_grid, R.string.view_compact, R.string.view_large)

@Composable
fun SettingsScreen(
    modifier: Modifier,
    settings: AppSettings,
    resumeCount: Int,
    onThemeMode: (Int) -> Unit,
    onAccent: (Int) -> Unit,
    onPreset: (ThemeSpec) -> Unit,
    onStyle: (Int) -> Unit,
    haptics: Boolean,
    onHaptics: (Boolean) -> Unit,
    onFontScale: (Float) -> Unit,
    onColors: () -> Unit,
    onAnimations: (Boolean) -> Unit,
    onLanguage: () -> Unit,
    onAccess: () -> Unit,
    onSecurity: () -> Unit,
    onStorage: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    var view by remember { mutableIntStateOf(Display.view(context)) }
    var hidden by remember { mutableStateOf(Display.hidden(context)) }
    var cat by rememberSaveable { mutableIntStateOf(0) }

    Centered(modifier) {
        ScreenHeader(stringResource(R.string.settings), onExit)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                settingCategories.forEachIndexed { index, label ->
                    FilterChip(selected = cat == index, onClick = { cat = index }, label = { Text(stringResource(label)) })
                }
            }
            SectionHeader(stringResource(settingCategories[cat]))
            if (cat == 5) StorageWidget(resumeCount, onStorage)

            if (cat == 0) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                listOf(2 to R.string.theme_light, 1 to R.string.theme_dark, 0 to R.string.theme_system).forEach { (mode, label) ->
                    val active = settings.themeMode == mode
                    NeuCard(Modifier.weight(1f).fillMaxHeight(), onClick = { onThemeMode(mode) }, padding = Space.m) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            IconTile(
                                if (active) R.drawable.ic_check else R.drawable.ic_image,
                                if (active) MaterialTheme.colorScheme.primary else Color(0xFF6B7385),
                                IconSize.tile,
                            )
                            Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            if (cat == 2) {
            Text(stringResource(R.string.theme_color), style = MaterialTheme.typography.labelLarge)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(Space.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                accents.forEach { value ->
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable { onAccent(value) }.padding(6.dp)
                            .background(rgb(value), CircleShape)
                            .border(
                                if (settings.accent == value) 3.dp else 0.dp,
                                if (settings.accent == value) LocalNovaTokens.current.onBackground else Color.Transparent,
                                CircleShape,
                            ),
                    )
                }
                TextButton(onClick = onColors) { Text(stringResource(R.string.colors)) }
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                TextButton(onClick = { onAccent(context.getColor(android.R.color.system_accent1_500) and 0xFFFFFF) }) {
                    Text(stringResource(R.string.system_colors))
                }
            }
            if (cat == 2) {
                PalettesSection(settings.spec, onPreset)
            }

            }
            if (cat == 0) {
            Text(stringResource(R.string.ui_style), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                styles.forEachIndexed { index, label ->
                    val active = settings.style == index
                    NeuCard(Modifier.weight(1f).fillMaxHeight(), onClick = { onStyle(index) }, padding = Space.s) {
                        Text(
                            (if (active) "● " else "") + stringResource(label),
                            Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }


            }
            if (cat == 1) {
                ThemesSection(settings.spec, onPreset, presets.map { it.name to it.spec })
            }
            if (cat == 0 || cat == 9) {
            Text(stringResource(R.string.font_size), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf(0.85f, 1f, 1.15f, 1.3f).forEach { value ->
                    FilterChip(
                        selected = settings.fontScale == value,
                        onClick = { onFontScale(value) },
                        label = { Text("${(value * 100).toInt()}%") },
                    )
                }
            }

            }
            if (cat == 3 || cat == 8) {
            SwitchRow(R.string.animations, R.string.animations_hint, settings.animations, onAnimations)


                Text(stringResource(R.string.perf_hint), style = MaterialTheme.typography.bodySmall)
            }
            if (cat == 3 || cat == 9) SwitchRow(R.string.haptics, R.string.haptics_hint, haptics, onHaptics)
            if (cat == 6) {
            val playerPrefs = remember { context.getSharedPreferences("video", Context.MODE_PRIVATE) }
            var skipSeconds by remember { mutableIntStateOf(playerPrefs.getInt("skip_seconds", 10)) }
            var holdSpeed by remember { mutableFloatStateOf(playerPrefs.getFloat("hold_speed", 2f)) }
            var barUi by remember { mutableIntStateOf(playerPrefs.getInt("player_ui", 1)) }
            Text(stringResource(R.string.player_layout), style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf(R.string.pl_classic, R.string.pl_glass, R.string.pl_color, R.string.pl_minimal).forEachIndexed { index, label ->
                    FilterChip(
                        selected = barUi == index,
                        onClick = {
                            barUi = index
                            playerPrefs.edit().putInt("player_ui", index).apply()
                        },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            Text(stringResource(R.string.skip_seconds), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf(5, 10, 15, 30).forEach { value ->
                    FilterChip(
                        selected = skipSeconds == value,
                        onClick = {
                            skipSeconds = value
                            playerPrefs.edit().putInt("skip_seconds", value).apply()
                        },
                        label = { Text("$value") },
                    )
                }
            }
            Text(stringResource(R.string.hold_speed), style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                listOf(1.5f, 2f, 3f).forEach { value ->
                    FilterChip(
                        selected = holdSpeed == value,
                        onClick = {
                            holdSpeed = value
                            playerPrefs.edit().putFloat("hold_speed", value).apply()
                        },
                        label = { Text(value.toString().removeSuffix(".0") + "x") },
                    )
                }
            }
            Text(stringResource(R.string.gestures_help), style = MaterialTheme.typography.bodySmall)


            }
            if (cat == 4) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                viewLabels.forEachIndexed { index, label ->
                    FilterChip(
                        selected = view == index,
                        onClick = {
                            view = index
                            Display.setView(context, index)
                        },
                        label = { Text(stringResource(label)) },
                    )
                }
            }
            SwitchRow(R.string.hidden, R.string.hidden_hint, hidden) {
                hidden = it
                Display.setHidden(context, it)
            }


            }
            if (cat == 6) {
            SettingRow(R.drawable.ic_timer, stringResource(R.string.clear_history)) {
                History.clear(context)
                toast(context, R.string.history_cleared)
            }


            }
            if (cat == 7) {
            SettingRow(R.drawable.ic_lock, stringResource(R.string.vault), onSecurity)
            SettingRow(R.drawable.ic_folder, stringResource(R.string.file_access), onAccess)


            }
            if (cat == 10) SettingRow(R.drawable.ic_info, stringResource(R.string.language_switch), onLanguage)
            if (cat == 11) {
                Text(stringResource(R.string.about, version), style = MaterialTheme.typography.bodySmall)
                SettingRow(R.drawable.ic_close, stringResource(R.string.exit_app)) {
                    (context as? ComponentActivity)?.finishAndRemoveTask()
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: Int, hint: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title))
            Text(stringResource(hint), style = MaterialTheme.typography.labelSmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingRow(icon: Int, label: String, onClick: () -> Unit) {
    NeuCard(Modifier.fillMaxWidth(), onClick = onClick, padding = Space.m) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Glyph(icon)
            Text(label, Modifier.weight(1f))
            Glyph(R.drawable.ic_chevron)
        }
    }
}

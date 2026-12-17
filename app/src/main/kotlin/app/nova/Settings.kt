package app.nova

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.unit.dp
import app.nova.core.common.ThemeSpec
import app.nova.core.design.IconSize
import app.nova.core.design.LocalNovaTokens
import app.nova.core.design.NeuCard
import app.nova.core.design.Space
import app.nova.core.design.rgb
import kotlin.math.roundToInt

data class AppSettings(
    val themeMode: Int,
    val animations: Boolean,
    val accent: Int,
    val style: Int = 0,
    val fontScale: Float = 1f,
    val spec: ThemeSpec = ThemeSpec(0xFFB300, 0x0C0C10, 6, 24, 11),
)

/** Theme gallery groups: 0 all, 1 dark, 2 light, 3 colourful, 4 glass, 5 minimal. */
private class Preset(val name: String, val category: Int, val spec: ThemeSpec)

/** Every preset has its own name, colours and style; none repeats a palette or hybrid theme. */
private val presets = listOf(
    Preset("Nebula", 1, ThemeSpec(0x7B5CFF, 0x14131F, 6, 24, 11)),
    Preset("Deep Sea", 1, ThemeSpec(0x1E9BFF, 0x0B1422, 7, 26, 0)),
    Preset("Obsidian", 1, ThemeSpec(0xFFB300, 0x0C0C10, 6, 24, 11)),
    Preset("Jade Night", 1, ThemeSpec(0x00BFA5, 0x0C1715, 6, 22, 12)),
    Preset("Wine", 1, ThemeSpec(0xE83E6B, 0x170D12, 6, 24, 4)),
    Preset("AMOLED", 1, ThemeSpec(0x9A7BFF, 0x000000, 0, 24, 10)),
    Preset("Midnight", 1, ThemeSpec(0x5C8DFF, 0x0A0E1A, 6, 24, 8)),
    Preset("Moss", 1, ThemeSpec(0x4CAF50, 0x0F1A12, 6, 24, 9)),
    Preset("Snow", 2, ThemeSpec(0x5B4BE0, 0xE9ECF4, 6, 24, 0)),
    Preset("Sand", 2, ThemeSpec(0xD9822B, 0xF1E9DC, 6, 24, 12)),
    Preset("Mint", 2, ThemeSpec(0x0FA38A, 0xE3F1EC, 6, 24, 9)),
    Preset("Lilac", 2, ThemeSpec(0x7B5CFF, 0xECE8F6, 6, 26, 3)),
    Preset("Blush", 2, ThemeSpec(0xE83E6B, 0xF6E7EB, 6, 24, 4)),
    Preset("Cloud", 2, ThemeSpec(0x3B82F6, 0xF4F6FA, 4, 20, 8)),
    Preset("Sunset", 3, ThemeSpec(0xFF6B35, 0x2A1420, 6, 28, 3)),
    Preset("Candy", 3, ThemeSpec(0xFF4FA3, 0x2B1530, 7, 30, 3)),
    Preset("Lime", 3, ThemeSpec(0x9BE000, 0x13190A, 6, 24, 11)),
    Preset("Aqua", 3, ThemeSpec(0x00D4FF, 0x08202A, 6, 28, 12)),
    Preset("Neon Tokyo", 3, ThemeSpec(0xFF2BD6, 0x0A0A14, 4, 14, 7, 0x00F0FF)),
    Preset("Aurora Night", 4, ThemeSpec(0x7B5CFF, 0x10122B, 8, 28, 1)),
    Preset("Ice", 4, ThemeSpec(0x5CC8FF, 0x0B1A2A, 8, 28, 5)),
    Preset("Rose Quartz", 4, ThemeSpec(0xFF5C9A, 0x240F1C, 8, 28, 13)),
    Preset("Frost", 4, ThemeSpec(0x4B6CFF, 0xDCE6F5, 6, 28, 1)),
    Preset("Northern Lights", 4, ThemeSpec(0x00E5A8, 0x0A1626, 8, 28, 6, 0x7B5CFF)),
    Preset("Paper", 5, ThemeSpec(0x111111, 0xFFFFFF, 0, 12, 2)),
    Preset("Ink", 5, ThemeSpec(0xFFFFFF, 0x101010, 0, 12, 10)),
    Preset("Slate", 5, ThemeSpec(0x4C8DFF, 0x1C2128, 0, 16, 2)),
    Preset("Sepia", 5, ThemeSpec(0xB5651D, 0xF3EAD7, 0, 14, 10)),
)

private val styles = listOf(
    R.string.style_neu, R.string.style_glass, R.string.style_flat, R.string.style_clay, R.string.style_skeu,
    R.string.style_liquid, R.string.style_aurora, R.string.style_cyber, R.string.style_fluent, R.string.style_m3,
    R.string.style_outline, R.string.style_premium, R.string.style_softui, R.string.style_hybrid,
)

private val darkBackgrounds = listOf(0x000000, 0x0C0C10, 0x121826, 0x1B1B1F, 0x10122B, 0x0F1A12, 0x240F1C, 0x2A1F14)
private val lightBackgrounds = listOf(0xFFFFFF, 0xF2F2F2, 0xE9ECF4, 0xF1E9DC, 0xE3F1EC, 0xF6E7EB, 0xE6EEF8, 0xF4EEFA)

/** Settings pages: title, short description, icon. The same order is used for the pages below. */
private class Page(val title: Int, val hint: Int, val icon: Int)

private val pages = listOf(
    Page(R.string.cat_appearance, R.string.sub_appearance, R.drawable.ic_image),
    Page(R.string.cat_color_accent, R.string.sub_color_accent, R.drawable.ic_edit),
    Page(R.string.cat_effects, R.string.sub_effects, R.drawable.ic_star),
    Page(R.string.cat_interface, R.string.sub_interface, R.drawable.ic_speed),
    Page(R.string.cat_language, R.string.sub_language, R.drawable.ic_sort),
    Page(R.string.cat_other, R.string.sub_other, R.drawable.ic_info),
    Page(R.string.cat_advanced, R.string.sub_advanced, R.drawable.ic_lock),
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
    var page by rememberSaveable { mutableIntStateOf(-1) }
    BackHandler(enabled = page >= 0) { page = -1 }

    Centered(modifier) {
        ScreenHeader(
            stringResource(if (page < 0) R.string.settings else pages[page].title),
            if (page < 0) onExit else ({ page = -1 }),
        )
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Space.l).padding(bottom = Space.l),
            verticalArrangement = Arrangement.spacedBy(Space.l),
        ) {
            when (page) {
                -1 -> pages.forEachIndexed { index, item ->
                    NeuCard(Modifier.fillMaxWidth(), onClick = { page = index }, padding = Space.m) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                            IconTile(item.icon, MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(item.title), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    stringResource(item.hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LocalNovaTokens.current.onBackground.copy(alpha = 0.7f),
                                )
                            }
                            Glyph(R.drawable.ic_chevron)
                        }
                    }
                }
                0 -> AppearancePage(settings, onThemeMode, onStyle)
                1 -> ColorsPage(settings, onAccent, onPreset, onColors)
                2 -> EffectsPage(settings, onPreset)
                3 -> InterfacePage(settings, haptics, onHaptics, onAnimations, onFontScale)
                4 -> SettingRow(R.drawable.ic_sort, stringResource(R.string.language_switch), onLanguage)
                5 -> {
                    StorageWidget(resumeCount, onStorage)
                    SettingRow(R.drawable.ic_lock, stringResource(R.string.vault), onSecurity)
                    SettingRow(R.drawable.ic_folder, stringResource(R.string.file_access), onAccess)
                    Panel { Text(stringResource(R.string.about, version), style = MaterialTheme.typography.bodyMedium) }
                    SettingRow(R.drawable.ic_close, stringResource(R.string.exit_app)) {
                        (context as? ComponentActivity)?.finishAndRemoveTask()
                    }
                }
                6 -> AdvancedPage(settings, onThemeMode, onStyle, onPreset, onFontScale)
            }
        }
    }
}

/** The five main looks, in the order users see them. The other styles stay available under Advanced. */
private val mainStyles = listOf(
    4 to R.string.style_skeu,
    0 to R.string.style_neu,
    1 to R.string.style_glass,
    3 to R.string.style_clay,
    7 to R.string.style_cyber,
)

private val extraStyles = listOf(
    2 to R.string.style_flat, 5 to R.string.style_liquid, 6 to R.string.style_aurora, 8 to R.string.style_fluent,
    9 to R.string.style_m3, 10 to R.string.style_outline, 11 to R.string.style_premium, 12 to R.string.style_softui,
    13 to R.string.style_hybrid,
)

@Composable
private fun AppearancePage(settings: AppSettings, onThemeMode: (Int) -> Unit, onStyle: (Int) -> Unit) {
    ModeRow(settings, onThemeMode)
    Text(stringResource(R.string.ui_style), style = MaterialTheme.typography.titleSmall)
    StylePicker(settings.style, mainStyles, onStyle)
    val extra = extraStyles.firstOrNull { it.first == settings.style }
    if (extra != null) {
        Text(
            stringResource(R.string.current_style) + ": " + stringResource(extra.second),
            style = MaterialTheme.typography.bodySmall,
            color = LocalNovaTokens.current.onBackground.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun ModeRow(settings: AppSettings, onThemeMode: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
        listOf(2 to R.string.theme_light, 1 to R.string.theme_dark, 0 to R.string.theme_system).forEach { (mode, label) ->
            val active = settings.themeMode == mode
            NeuCard(Modifier.weight(1f).fillMaxHeight(), onClick = { onThemeMode(mode) }, padding = Space.m) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    IconTile(
                        if (active) R.drawable.ic_check else R.drawable.ic_image,
                        if (active) MaterialTheme.colorScheme.primary else Color(0xFF6B7385),
                        IconSize.tile,
                    )
                    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

/** Shadow and depth controls, tucked into a panel that can be collapsed. */
@Composable
private fun EffectsPage(settings: AppSettings, onPreset: (ThemeSpec) -> Unit) {
    val spec = settings.spec
    var open by rememberSaveable { mutableStateOf(true) }
    NeuCard(Modifier.fillMaxWidth(), onClick = { open = !open }, padding = Space.m) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.shadow_depth), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(if (open) "−" else "+", style = MaterialTheme.typography.titleLarge)
        }
    }
    androidx.compose.animation.AnimatedVisibility(open) {
        Panel {
            LabeledSlider(R.string.shadow_strength, spec.shadow.toFloat(), 0f..200f) { onPreset(spec.copy(shadow = it.roundToInt())) }
            LabeledSlider(R.string.depth, spec.depth.toFloat(), 0f..12f) { onPreset(spec.copy(depth = it.roundToInt())) }
            LabeledSlider(R.string.highlight_strength, spec.highlight.toFloat(), 0f..200f) { onPreset(spec.copy(highlight = it.roundToInt())) }
            LabeledSlider(R.string.corner, spec.corner.toFloat(), 0f..40f) { onPreset(spec.copy(corner = it.roundToInt())) }
        }
    }
}

@Composable
private fun InterfacePage(
    settings: AppSettings,
    haptics: Boolean,
    onHaptics: (Boolean) -> Unit,
    onAnimations: (Boolean) -> Unit,
    onFontScale: (Float) -> Unit,
) {
    val context = LocalContext.current
    Text(stringResource(R.string.interface_text), style = MaterialTheme.typography.titleSmall)
    Panel {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            listOf(0.85f, 1f, 1.15f, 1.3f, 1.4f).forEach { value ->
                FilterChip(
                    selected = settings.fontScale == value,
                    onClick = { onFontScale(value) },
                    label = { Text("${(value * 100).toInt()}%") },
                )
            }
        }
    }
    Text(stringResource(R.string.interface_motion), style = MaterialTheme.typography.titleSmall)
    Panel {
        SwitchRow(R.string.animations, R.string.animations_hint, settings.animations, onAnimations)
        SwitchRow(R.string.haptics, R.string.haptics_hint, haptics, onHaptics)
        Text(
            stringResource(R.string.perf_hint),
            style = MaterialTheme.typography.bodySmall,
            color = LocalNovaTokens.current.onBackground.copy(alpha = 0.7f),
        )
    }
    Text(stringResource(R.string.interface_files), style = MaterialTheme.typography.titleSmall)
    var view by remember { mutableIntStateOf(Display.view(context)) }
    var hidden by remember { mutableStateOf(Display.hidden(context)) }
    Panel {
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
    Text(stringResource(R.string.interface_media), style = MaterialTheme.typography.titleSmall)
    VideoPage(context)
}

@Composable
private fun AdvancedPage(
    settings: AppSettings,
    onThemeMode: (Int) -> Unit,
    onStyle: (Int) -> Unit,
    onPreset: (ThemeSpec) -> Unit,
    onFontScale: (Float) -> Unit,
) {
    Text(stringResource(R.string.more_styles), style = MaterialTheme.typography.titleSmall)
    StylePicker(settings.style, extraStyles, onStyle)
    ThemesSection(settings.spec, onPreset, presets.map { it.name to it.spec })
    TextButton(onClick = {
        onThemeMode(1)
        onPreset(ThemeSpec(0xFFB300, 0x0C0C10, 6, 24, 11))
        onFontScale(1f)
    }) { Text(stringResource(R.string.reset_appearance)) }
}

@Composable
private fun ColorsPage(settings: AppSettings, onAccent: (Int) -> Unit, onPreset: (ThemeSpec) -> Unit, onColors: () -> Unit) {
    val context = LocalContext.current
    PalettesSection(settings.spec, onPreset)
    Text(stringResource(R.string.backgrounds), style = MaterialTheme.typography.labelLarge)
    listOf(darkBackgrounds, lightBackgrounds).forEach { group ->
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            group.forEach { value ->
                val active = settings.spec.background == value
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .clickable { onPreset(settings.spec.copy(background = value)) }
                        .background(rgb(value), CircleShape)
                        .border(
                            if (active) 3.dp else 1.dp,
                            if (active) MaterialTheme.colorScheme.primary else LocalNovaTokens.current.onBackground.copy(alpha = 0.25f),
                            CircleShape,
                        ),
                )
            }
        }
    }
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        TextButton(onClick = { onAccent(context.getColor(android.R.color.system_accent1_500) and 0xFFFFFF) }) {
            Text(stringResource(R.string.system_colors))
        }
    }
    Button(onClick = onColors) { Text(stringResource(R.string.colors)) }
}

@Composable
private fun VideoPage(context: Context) {
    val playerPrefs = remember { context.getSharedPreferences("video", Context.MODE_PRIVATE) }
    var skipSeconds by remember { mutableIntStateOf(playerPrefs.getInt("skip_seconds", 10)) }
    var holdSpeed by remember { mutableFloatStateOf(playerPrefs.getFloat("hold_speed", 2f)) }
    var barUi by remember { mutableIntStateOf(playerPrefs.getInt("player_ui", 1)) }
    var keepScreen by remember { mutableStateOf(playerPrefs.getBoolean("keep_screen", true)) }
    Panel {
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
        Text(
            stringResource(R.string.gestures_help),
            style = MaterialTheme.typography.bodySmall,
            color = LocalNovaTokens.current.onBackground.copy(alpha = 0.7f),
        )
        SwitchRow(R.string.keep_screen, R.string.keep_screen_hint, keepScreen) {
            keepScreen = it
            playerPrefs.edit().putBoolean("keep_screen", it).apply()
        }
    }
    SettingRow(R.drawable.ic_timer, stringResource(R.string.clear_history)) {
        History.clear(context)
        toast(context, R.string.history_cleared)
    }
}

/** A raised group of settings. */
@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    NeuCard(Modifier.fillMaxWidth(), padding = Space.m) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.m), content = content)
    }
}

@Composable
private fun LabeledSlider(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row {
            Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(value.roundToInt().toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SwitchRow(title: Int, hint: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title))
            Text(
                stringResource(hint),
                style = MaterialTheme.typography.labelSmall,
                color = LocalNovaTokens.current.onBackground.copy(alpha = 0.7f),
            )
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

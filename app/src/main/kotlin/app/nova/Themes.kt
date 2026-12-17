package app.nova

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.ColorMath
import app.nova.core.common.ThemeSpec
import app.nova.core.design.LocalNovaTokens
import app.nova.core.design.NeuCard
import app.nova.core.design.NovaTheme
import app.nova.core.design.Space
import app.nova.core.design.novaTokens
import app.nova.core.design.rgb
import app.nova.core.design.wantsGlow

/** A named colour pair: the accent and an optional second colour. */
class Palette(val name: String, val accent: Int, val secondary: Int = -1)

val palettes = listOf(
    Palette("Amber Gold", 0xFFB300, 0xFF6F00), Palette("Sunset Orange", 0xFF6B35, 0xFFB347),
    Palette("Crimson Red", 0xDC143C, 0xFF6B6B), Palette("Ruby", 0xE0115F, 0x9B1B4B),
    Palette("Emerald", 0x00BFA5, 0x2ECC71), Palette("Forest Green", 0x2E8B57, 0x9BD770),
    Palette("Ocean Blue", 0x1E9BFF, 0x00D4FF), Palette("Navy", 0x1F3A93, 0x5C8DFF),
    Palette("Royal Purple", 0x7B3FE4, 0xC77DFF), Palette("Violet", 0x8F5CFF, 0xFF5CD2),
    Palette("Lavender", 0xA78BFA, 0xE0C3FC), Palette("Rose Pink", 0xFF5C9A, 0xFFC1D9),
    Palette("Coral", 0xFF7F6B, 0xFFB88C), Palette("Graphite", 0x8A94A6, 0x4A5568),
    Palette("Silver", 0xB8C0CC, 0x8E9AAF), Palette("Titanium", 0x9AA5B1, 0x6B7A8F),
    Palette("Champagne", 0xE8C9A0, 0xC9A66B), Palette("Copper", 0xB87333, 0xE29B5C),
    Palette("Monochrome", 0xFFFFFF, 0x888888), Palette("Teal Mist", 0x14B8A6, 0x38BDF8),
)

private class Hybrid(val name: String, val spec: ThemeSpec)

private val hybrids = listOf(
    Hybrid("Neo-Skeuomorphic", ThemeSpec(0xFFB300, 0x24201A, 6, 22, 4, shadow = 110, highlight = 80)),
    Hybrid("Liquid-Neomorphic", ThemeSpec(0x5CC8FF, 0x121A2B, 8, 28, 5, 0x7B5CFF, highlight = 90)),
    Hybrid("Glass-3D", ThemeSpec(0xFF5C9A, 0x1B1230, 8, 28, 13, 0x5CC8FF)),
    Hybrid("Soft Premium", ThemeSpec(0xE8C9A0, 0xECE6DC, 6, 26, 12, 0xC9A66B, 70, 90)),
    Hybrid("Material-Neo", ThemeSpec(0x6C7CFF, 0xE4E7F2, 5, 24, 9, 0x00BFA5)),
    Hybrid("Aurora-Glass", ThemeSpec(0x7B5CFF, 0x0E1030, 8, 28, 6, 0x00D4FF, 100, 100, 0x1A0F3A)),
    Hybrid("Cyber Premium", ThemeSpec(0x00F0FF, 0x0A0A14, 4, 14, 7, 0xFF2BD6)),
    Hybrid("Minimal 3D", ThemeSpec(0x111111, 0xF2F2F2, 5, 18, 11, 0x888888, 70, 80)),
)

/** User-saved themes live in preferences as one "name<TAB>code" line each. */
object SavedThemes {
    private fun prefs(c: Context) = c.getSharedPreferences("themes", Context.MODE_PRIVATE)

    fun list(c: Context): List<Pair<String, ThemeSpec>> =
        prefs(c).getString("list", "").orEmpty().lines().mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) return@mapNotNull null
            ThemeSpec.decode(line.substring(i + 1))?.let { line.substring(0, i) to it }
        }

    private fun write(c: Context, items: List<Pair<String, ThemeSpec>>) =
        prefs(c).edit().putString("list", items.joinToString("\n") { "${it.first}\t${it.second.encode()}" }).apply()

    fun save(c: Context, name: String, spec: ThemeSpec) {
        val clean = name.trim().replace('\t', ' ').replace('\n', ' ').take(40).ifBlank { return }
        write(c, list(c).filter { it.first != clean } + (clean to spec))
    }

    fun delete(c: Context, name: String) = write(c, list(c).filter { it.first != name })

    fun rename(c: Context, old: String, new: String) {
        val clean = new.trim().replace('\t', ' ').replace('\n', ' ').take(40).ifBlank { return }
        write(c, list(c).map { if (it.first == old) clean to it.second else it })
    }
}

@Composable
fun ThemesSection(current: ThemeSpec, onApply: (ThemeSpec) -> Unit, presetList: List<Pair<String, ThemeSpec>>) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var saved by remember { mutableStateOf(SavedThemes.list(context)) }
    var preview by remember { mutableStateOf<ThemeSpec?>(null) }
    var naming by remember { mutableStateOf<String?>(null) } // null closed, "" new, else rename target
    var nameText by remember { mutableStateOf("") }

    Text(stringResource(R.string.hybrid_themes), style = MaterialTheme.typography.labelLarge)
    ChipRow {
        hybrids.forEach { h -> ThemeChip(h.name, h.spec.accent) { preview = h.spec } }
    }
    Text(stringResource(R.string.theme_gallery), style = MaterialTheme.typography.labelLarge)
    ChipRow {
        presetList.forEach { (name, spec) -> ThemeChip(name, spec.accent) { preview = spec } }
    }
    Text(stringResource(R.string.saved_themes), style = MaterialTheme.typography.labelLarge)
    TextButton(onClick = { nameText = ""; naming = "" }) { Text(stringResource(R.string.save_theme)) }
    if (saved.isEmpty()) Text(stringResource(R.string.no_saved), style = MaterialTheme.typography.bodySmall)
    saved.forEach { (name, spec) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).background(rgb(spec.accent), CircleShape))
            TextButton(onClick = { preview = spec }, modifier = Modifier.weight(1f)) { Text(name, maxLines = 1) }
            TextButton(onClick = { nameText = name; naming = name }) { Text(stringResource(R.string.rename)) }
            TextButton(onClick = { SavedThemes.delete(context, name); saved = SavedThemes.list(context) }) {
                Text(stringResource(R.string.delete))
            }
        }
    }

    naming?.let { target ->
        AlertDialog(
            onDismissRequest = { naming = null },
            title = { Text(stringResource(R.string.theme_name)) },
            text = { OutlinedTextField(nameText, { nameText = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    if (target.isEmpty()) SavedThemes.save(context, nameText, current) else SavedThemes.rename(context, target, nameText)
                    saved = SavedThemes.list(context)
                    naming = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    preview?.let { spec ->
        ThemePreviewDialog(spec, onDismiss = { preview = null }) { onApply(spec); preview = null }
    }
}

@Composable
fun PalettesSection(current: ThemeSpec, onApply: (ThemeSpec) -> Unit) {
    Text(stringResource(R.string.palettes), style = MaterialTheme.typography.labelLarge)
    ChipRow {
        palettes.forEach { p ->
            ThemeChip(p.name, p.accent) { onApply(current.copy(accent = p.accent, secondary = p.secondary)) }
        }
    }
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
        content = content,
    )
}

@Composable
private fun ThemeChip(name: String, accent: Int, onClick: () -> Unit) {
    NeuCard(onClick = onClick, padding = Space.s) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
            Box(Modifier.size(22.dp).background(rgb(accent), CircleShape))
            Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** Builds the tokens a spec would produce, so a preview can show it without applying it. */
@Composable
private fun previewTokens(spec: ThemeSpec): Pair<app.nova.core.design.NovaTokens, Boolean> {
    val systemDark = LocalNovaTokens.current.background.luminance() < 0.5f
    val dark = if (spec.background < 0) systemDark else ColorMath.onColor(spec.background) == 0xFFFFFF
    val hi = spec.highlight / 100f
    val sh = spec.shadow / 100f
    val base = if (spec.background < 0) novaTokens(dark, spec.accent, shadowIntensity = sh, highlightIntensity = hi)
    else novaTokens(dark, spec.accent, spec.background, shadowIntensity = sh, highlightIntensity = hi)
    return base.copy(
        depth = spec.depth.dp, corner = spec.corner.dp, style = spec.style,
        secondary = if (spec.secondary < 0) Color.Unspecified else rgb(spec.secondary),
        gradient = if (spec.gradient < 0) Color.Unspecified else rgb(spec.gradient),
    ) to dark
}

@Composable
fun ThemePreviewDialog(spec: ThemeSpec, onDismiss: () -> Unit, onApply: () -> Unit) {
    val (tokens, dark) = previewTokens(spec)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.preview)) },
        text = {
            // The mini screen is wrapped in the candidate theme; the dialog around it keeps the current one.
            NovaTheme(tokens, dark, animate = false) {
                val second = if (tokens.secondary == Color.Unspecified) tokens.accent else tokens.secondary
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            if (tokens.gradient != Color.Unspecified) Brush.verticalGradient(listOf(tokens.background, tokens.gradient))
                            else Brush.verticalGradient(listOf(tokens.background, tokens.background)),
                        )
                        .let { m ->
                            if (tokens.wantsGlow()) m.background(Brush.linearGradient(listOf(tokens.accent.copy(alpha = 0.35f), second.copy(alpha = 0.2f)))) else m
                        }
                        .padding(Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.m),
                ) {
                    Text(stringResource(R.string.preview_hint), color = tokens.onBackground, style = MaterialTheme.typography.labelMedium)
                    NeuCard(Modifier.fillMaxWidth()) {
                        Column {
                            Text(stringResource(R.string.app_name), color = tokens.onBackground, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(progress = { 0.62f }, Modifier.fillMaxWidth(), color = tokens.accent)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                        NeuCard(Modifier.weight(1f), padding = Space.s) { Text("Docs", color = tokens.onBackground) }
                        NeuCard(Modifier.weight(1f), padding = Space.s) { Text("Photos", color = tokens.onBackground) }
                    }
                    NeuCard(Modifier.fillMaxWidth(), padding = Space.s) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s)) {
                            Box(Modifier.size(28.dp).background(tokens.accent, CircleShape))
                            Text("report.pdf", color = tokens.onBackground)
                        }
                    }
                    Button(onClick = {}, colors = ButtonDefaults.buttonColors(containerColor = tokens.accent)) { Text("OK") }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf(tokens.accent, second, tokens.onBackground.copy(alpha = 0.4f), tokens.onBackground.copy(alpha = 0.4f)).forEach {
                            Box(Modifier.size(14.dp).background(it, CircleShape))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onApply) { Text(stringResource(R.string.apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Style choices as big cards, each previewing the real look. The whole card is the touch target. */
@Composable
fun StylePicker(selected: Int, items: List<Pair<Int, Int>>, onSelect: (Int) -> Unit) {
    val tokens = LocalNovaTokens.current
    val columns = 3
    Column(verticalArrangement = Arrangement.spacedBy(Space.m)) {
        items.indices.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.m)) {
                row.forEach { index ->
                    val styleId = items[index].first
                    val active = selected == styleId
                    val shown = tokens.copy(style = styleId)
                    Column(
                        Modifier.weight(1f)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                            .clickable { onSelect(styleId) }
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalNovaTokens provides shown) {
                            val second = if (tokens.secondary == Color.Unspecified) tokens.accent else tokens.secondary
                            Box(
                                Modifier.fillMaxWidth().height(76.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                                    .background(
                                        if (shown.wantsGlow()) Brush.linearGradient(listOf(tokens.accent.copy(alpha = 0.55f), second.copy(alpha = 0.3f)))
                                        else Brush.linearGradient(listOf(tokens.background, tokens.background)),
                                    )
                                    .then(
                                        if (active) Modifier.border(2.dp, tokens.accent, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                                        else Modifier,
                                    )
                                    .padding(10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                NeuCard(Modifier.fillMaxSize(), padding = 0.dp, corner = 14.dp) {
                                    Box(Modifier.align(Alignment.Center).size(16.dp).background(tokens.accent, CircleShape))
                                }
                            }
                        }
                        Text(
                            (if (active) "✓ " else "") + stringResource(items[index].second),
                            Modifier.padding(top = 6.dp),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

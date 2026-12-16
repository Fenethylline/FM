package app.nova

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nova.core.common.ColorMath
import app.nova.core.common.ThemeSpec
import app.nova.core.design.rgb
import kotlin.math.roundToInt

@Composable
fun ColorDialog(initial: ThemeSpec, onDismiss: () -> Unit, onSave: (ThemeSpec) -> Unit) {
    var accentText by remember { mutableStateOf(ColorMath.toHex(initial.accent)) }
    var backgroundText by remember {
        mutableStateOf(if (initial.background < 0) "" else ColorMath.toHex(initial.background))
    }
    var depth by remember { mutableFloatStateOf(initial.depth.toFloat()) }
    var corner by remember { mutableFloatStateOf(initial.corner.toFloat()) }
    var code by remember { mutableStateOf("") }
    var secondaryText by remember { mutableStateOf(if (initial.secondary < 0) "" else ColorMath.toHex(initial.secondary)) }
    var gradientText by remember { mutableStateOf(if (initial.gradient < 0) "" else ColorMath.toHex(initial.gradient)) }
    var shadow by remember { mutableFloatStateOf(initial.shadow.toFloat()) }
    var highlight by remember { mutableFloatStateOf(initial.highlight.toFloat()) }
    var style by remember { mutableStateOf(initial.style) }
    val secondary = if (secondaryText.isBlank()) -1 else ColorMath.parseHex(secondaryText)
    val gradient = if (gradientText.isBlank()) -1 else ColorMath.parseHex(gradientText)

    val accent = ColorMath.parseHex(accentText)
    val background = if (backgroundText.isBlank()) -1 else ColorMath.parseHex(backgroundText)
    val spec = if (accent != null && background != null && secondary != null && gradient != null) {
        ThemeSpec(accent, background, depth.roundToInt(), corner.roundToInt(), style, secondary, shadow.roundToInt(), highlight.roundToInt(), gradient)
    } else {
        null
    }

    fun show(theme: ThemeSpec) {
        accentText = ColorMath.toHex(theme.accent)
        backgroundText = if (theme.background < 0) "" else ColorMath.toHex(theme.background)
        depth = theme.depth.toFloat()
        corner = theme.corner.toFloat()
        secondaryText = if (theme.secondary < 0) "" else ColorMath.toHex(theme.secondary)
        gradientText = if (theme.gradient < 0) "" else ColorMath.toHex(theme.gradient)
        shadow = theme.shadow.toFloat()
        highlight = theme.highlight.toFloat()
        style = theme.style
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.colors)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0x7B5CFF, 0x1E9BFF, 0xE91E63, 0x00BFA5, 0xFF9800).forEach { preset ->
                        Box(
                            Modifier.size(32.dp).background(rgb(preset), CircleShape)
                                .clickable { accentText = ColorMath.toHex(preset) },
                        )
                    }
                }
                OutlinedTextField(
                    value = accentText,
                    onValueChange = { accentText = it },
                    label = { Text(stringResource(R.string.accent_color)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = backgroundText,
                    onValueChange = { backgroundText = it },
                    label = { Text(stringResource(R.string.background_color)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = secondaryText,
                    onValueChange = { secondaryText = it },
                    label = { Text(stringResource(R.string.secondary_color)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = gradientText,
                    onValueChange = { gradientText = it },
                    label = { Text(stringResource(R.string.gradient_color)) },
                    singleLine = true,
                )
                Text(stringResource(R.string.shadow_strength))
                Slider(value = shadow, onValueChange = { shadow = it }, valueRange = 0f..200f)
                Text(stringResource(R.string.highlight_strength))
                Slider(value = highlight, onValueChange = { highlight = it }, valueRange = 0f..200f)
                Text(stringResource(R.string.depth))
                Slider(value = depth, onValueChange = { depth = it }, valueRange = 0f..12f)
                Text(stringResource(R.string.corner))
                Slider(value = corner, onValueChange = { corner = it }, valueRange = 0f..40f)
                TextButton(onClick = { show(ThemeSpec(0x7B5CFF, -1, 6, 24, style)) }) {
                    Text(stringResource(R.string.reset))
                }
                OutlinedTextField(
                    value = code,
                    onValueChange = { text ->
                        code = text
                        ThemeSpec.decode(text)?.let(::show)
                    },
                    label = { Text(stringResource(R.string.theme_code)) },
                )
                TextButton(onClick = { code = spec?.encode().orEmpty() }, enabled = spec != null) {
                    Text(stringResource(R.string.export_theme))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { spec?.let(onSave) }, enabled = spec != null) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

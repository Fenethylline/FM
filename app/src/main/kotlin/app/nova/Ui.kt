package app.nova

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.nova.core.design.LocalNovaTokens

@Composable
fun Glyph(icon: Int, label: String? = null, modifier: Modifier = Modifier, tint: Color = LocalNovaTokens.current.onBackground) {
    Icon(painterResource(icon), contentDescription = label, modifier = modifier, tint = tint)
}

/** An icon on a glossy raised tile: top highlight, deeper base and a coloured shadow. */
@Composable
fun IconTile(icon: Int, color: Color, size: Dp = 48.dp) {
    val shape = RoundedCornerShape(size / 3)
    Box(
        Modifier
            .size(size)
            .shadow(8.dp, shape, ambientColor = color, spotColor = color)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(lerp(color, Color.White, 0.3f), color, lerp(color, Color.Black, 0.35f)))),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, modifier = Modifier.size(size * 0.54f), tint = Color.White)
    }
}

@Composable
fun IconAction(icon: Int, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val base = if (active) MaterialTheme.colorScheme.primary else LocalNovaTokens.current.onBackground
    IconButton(onClick = onClick, enabled = enabled) {
        Glyph(icon, label, tint = if (enabled) base else base.copy(alpha = 0.3f))
    }
}

/** Icon with a caption, for action bars. */
@Composable
fun LabeledAction(icon: Int, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Glyph(icon)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun ScreenHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconAction(R.drawable.ic_back, title, onClick = onBack)
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        )
        actions()
    }
}

data class Kind(val icon: Int, val color: Color)

fun kindOf(extension: String, directory: Boolean): Kind {
    val ext = extension.lowercase()
    return when {
        directory -> Kind(R.drawable.ic_folder, Color(0xFFE5A520))
        ext in Category.IMAGES.extensions -> Kind(R.drawable.ic_image, Color(0xFF7B5CFF))
        ext in Category.VIDEOS.extensions -> Kind(R.drawable.ic_video, Color(0xFF1E9BFF))
        ext in Category.MUSIC.extensions -> Kind(R.drawable.ic_music, Color(0xFFE83E6B))
        ext in Category.APK.extensions -> Kind(R.drawable.ic_apk, Color(0xFF22A96B))
        ext in Category.ARCHIVES.extensions -> Kind(R.drawable.ic_archive, Color(0xFF3D6DEB))
        ext in Category.DOCUMENTS.extensions -> Kind(R.drawable.ic_doc, Color(0xFFEF8A17))
        else -> Kind(R.drawable.ic_file, Color(0xFF6B7385))
    }
}

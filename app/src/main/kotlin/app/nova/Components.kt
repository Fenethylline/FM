package app.nova

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.nova.core.common.AgeUnit
import app.nova.core.common.Responsive
import app.nova.core.common.ageOf
import app.nova.core.common.pushRecent
import app.nova.core.design.IconSize
import app.nova.core.design.LocalNovaTokens
import app.nova.core.design.MaxContentWidth
import app.nova.core.design.NeuCard
import app.nova.core.design.Radius
import app.nova.core.design.Space
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun widthClass() = Responsive.widthClass(LocalConfiguration.current.screenWidthDp)

/** Centres a column of content and stops it from stretching across a tablet. */
@Composable
fun Centered(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier, contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = MaxContentWidth).fillMaxSize(), content = content)
    }
}

/** A raised round button. */
@Composable
fun RoundButton(icon: Int, label: String, active: Boolean = false, onClick: () -> Unit) {
    NeuCard(Modifier.size(48.dp), onClick = onClick, padding = 12.dp, corner = 24.dp) {
        Glyph(
            icon,
            label,
            Modifier.fillMaxSize(),
            if (active) MaterialTheme.colorScheme.primary else LocalNovaTokens.current.onBackground,
        )
    }
}

/** Large page title with its own raised icon, a short subtitle and actions. */
@Composable
fun PageHeader(icon: Int, color: Color, title: String, subtitle: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.m),
    ) {
        IconTile(icon, color, IconSize.category)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LocalNovaTokens.current.onBackground.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        actions()
    }
}

@Composable
fun PillTabs(tabs: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.l, vertical = Space.s),
        horizontalArrangement = Arrangement.spacedBy(Space.s),
    ) {
        tabs.forEachIndexed { index, (icon, label) ->
            val active = index == selected
            val surface = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
            val content = if (active) Color.White else LocalNovaTokens.current.onBackground
            Row(
                Modifier.shadow(6.dp, CircleShape).clip(CircleShape).background(surface).clickable { onSelect(index) }
                    .heightIn(min = 48.dp).padding(horizontal = Space.l, vertical = Space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.s),
            ) {
                Glyph(icon, modifier = Modifier.size(IconSize.inline), tint = content)
                Text(label, color = content, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, hint: String) {
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Glyph(R.drawable.ic_search) },
        trailingIcon = if (value.isEmpty()) {
            null
        } else {
            { IconAction(R.drawable.ic_close, hint) { onChange("") } }
        },
        singleLine = true,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.l, vertical = Space.xs),
    )
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** A "more" button that opens a list of named actions. */
@Composable
fun MoreMenu(actions: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconAction(R.drawable.ic_more, stringResource(R.string.more)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        open = false
                        action()
                    },
                )
            }
        }
    }
}

@Composable
fun FileRow(file: File, title: String, line: String, onClick: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    NeuCard(Modifier.fillMaxWidth(), onClick = onClick, padding = 10.dp, corner = Radius.medium) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.m)) {
            Thumbnail(file, Modifier.size(56.dp).clip(RoundedCornerShape(Radius.small)))
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    line,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalNovaTokens.current.onBackground.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            actions()
        }
    }
}

@Composable
fun dateText(millis: Long): String {
    val locale = LocalContext.current.resources.configuration.locales[0]
    return DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(millis))
}

@Composable
fun relativeText(millis: Long): String {
    val age = ageOf(millis, System.currentTimeMillis())
    return when (age.unit) {
        AgeUnit.NOW -> stringResource(R.string.just_now)
        AgeUnit.MINUTES -> stringResource(R.string.minutes_ago, age.value)
        AgeUnit.HOURS -> stringResource(R.string.hours_ago, age.value)
        AgeUnit.DAYS -> stringResource(R.string.days_ago, age.value)
        AgeUnit.OLDER -> dateText(millis)
    }
}

@Composable
fun DetailsDialog(file: File, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(file.name, maxLines = 3, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
                if (file.isFile) Text(sizeText(file.length()))
                if (file.isDirectory) Text(stringResource(R.string.item_count, file.list()?.size ?: 0))
                Text(dateText(file.lastModified()))
                if (file.isFile && file.extension.isNotEmpty()) Text(file.extension.uppercase())
                Text(file.path, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
}

/** Favorite paths, shared with the file browser. */
class Favorites(context: Context) {
    private val prefs = context.getSharedPreferences("favorites", Context.MODE_PRIVATE)
    var paths by mutableStateOf(prefs.getStringSet("paths", emptySet()).orEmpty().toSet())
        private set

    fun toggle(files: Collection<File>) {
        val chosen = files.map { it.path }.toSet()
        val current = prefs.getStringSet("paths", emptySet()).orEmpty().toSet()
        paths = if (current.containsAll(chosen)) current - chosen else current + chosen
        prefs.edit().putStringSet("paths", paths).apply()
    }
}

@Composable
fun rememberFavorites(): Favorites {
    val context = LocalContext.current
    return remember { Favorites(context) }
}

/** Recently played paths, newest first. Stored only on this device. */
object History {
    private fun prefs(context: Context) = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun get(context: Context, key: String): List<String> =
        prefs(context).getString(key, "").orEmpty().split("\n").filter { it.isNotEmpty() }

    fun add(context: Context, key: String, path: String, limit: Int = 30) {
        prefs(context).edit().putString(key, pushRecent(get(context, key), path, limit).joinToString("\n")).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}

fun toast(context: Context, message: Int) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

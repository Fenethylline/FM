package app.nova

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import app.nova.core.common.Trash
import app.nova.core.common.TrashEntry
import app.nova.core.design.LocalNovaTokens
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TrashScreen(modifier: Modifier, trash: Trash, onExit: () -> Unit) {
    var entries by remember { mutableStateOf(emptyList<TrashEntry>()) }
    var doomed by remember { mutableStateOf<List<TrashEntry>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val color = LocalNovaTokens.current.onBackground
    val failed = stringResource(R.string.op_failed)
    BackHandler { if (!busy) onExit() }
    LaunchedEffect(version) { entries = withContext(Dispatchers.IO) { trash.list() } }

    fun run(targets: List<TrashEntry>, action: (TrashEntry) -> Unit) {
        busy = true
        scope.launch {
            val failures = withContext(Dispatchers.IO) { targets.count { runCatching { action(it) }.isFailure } }
            busy = false
            version++
            if (failures > 0) Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier.padding(horizontal = 16.dp)) {
        ScreenHeader(stringResource(R.string.trash), { if (!busy) onExit() }) {
            TextButton(onClick = { doomed = entries }, enabled = !busy && entries.isNotEmpty()) {
                Text(stringResource(R.string.empty_trash))
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (entries.isEmpty()) Text(stringResource(R.string.empty), color = color)
        LazyColumn {
            items(entries, key = { it.id }) { entry ->
                val date = DateFormat.getDateTimeInstance(
                    DateFormat.MEDIUM,
                    DateFormat.SHORT,
                    context.resources.configuration.locales[0],
                ).format(Date(entry.deletedMillis))
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    Text(entry.file.name, color = color)
                    Text("${entry.originalPath}\n$date", style = MaterialTheme.typography.bodySmall, color = color)
                    Row {
                        TextButton(onClick = { run(listOf(entry)) { trash.restore(it) } }, enabled = !busy) {
                            Text(stringResource(R.string.restore))
                        }
                        TextButton(onClick = { doomed = listOf(entry) }, enabled = !busy) {
                            Text(stringResource(R.string.delete))
                        }
                    }
                }
            }
        }
    }

    doomed?.let { targets ->
        AlertDialog(
            onDismissRequest = { doomed = null },
            text = { Text(stringResource(R.string.delete_confirm, targets.size)) },
            confirmButton = {
                TextButton(onClick = {
                    doomed = null
                    run(targets) { trash.deleteForever(it) }
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { doomed = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

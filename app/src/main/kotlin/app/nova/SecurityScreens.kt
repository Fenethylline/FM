package app.nova

import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import app.nova.core.design.LocalNovaTokens
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SecurityScreen(modifier: Modifier, onExit: () -> Unit) {
    val context = LocalContext.current
    val vault = remember { Vault(context) }
    var files by remember { mutableStateOf(emptyList<Pair<File, String>>()) }
    var version by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val color = LocalNovaTokens.current.onBackground
    val failed = stringResource(R.string.op_failed)
    BackHandler { if (!busy) onExit() }
    LaunchedEffect(version) { files = withContext(Dispatchers.IO) { vault.list() } }

    Column(modifier.padding(horizontal = 16.dp)) {
        ScreenHeader(stringResource(R.string.vault), { if (!busy) onExit() })
        Text(stringResource(R.string.vault_warning), style = MaterialTheme.typography.bodySmall, color = color)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn {
            items(files, key = { it.first.path }) { (file, name) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(name, color = color, modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        vault.restore(
                                            file,
                                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                                        )
                                    }
                                }
                                busy = false
                                version++
                                if (result.isFailure) Toast.makeText(context, failed, Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text(stringResource(R.string.restore)) }
                }
            }
        }
    }
}

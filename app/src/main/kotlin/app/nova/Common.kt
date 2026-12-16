package app.nova

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.nova.core.common.ByteUnit
import app.nova.core.common.formatBytes

@Composable
fun sizeText(bytes: Long): String {
    val size = formatBytes(bytes, LocalConfiguration.current.locales[0])
    val unit = when (size.unit) {
        ByteUnit.B -> R.string.unit_b
        ByteUnit.KB -> R.string.unit_kb
        ByteUnit.MB -> R.string.unit_mb
        ByteUnit.GB -> R.string.unit_gb
        ByteUnit.TB -> R.string.unit_tb
    }
    return "${size.number} ${stringResource(unit)}"
}

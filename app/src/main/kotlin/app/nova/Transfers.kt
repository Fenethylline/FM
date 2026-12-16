package app.nova

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.nova.core.common.FileOps
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Copy and move outlive the screen that started them; only one runs at a time. */
object Transfers {
    private val scope = MainScope()
    private var job: Job? = null

    /** 0..1 while running, null when idle. */
    var progress by mutableStateOf<Float?>(null)
        private set

    /** Grows after every transfer so file lists know to reload. */
    var finished by mutableIntStateOf(0)
        private set

    fun start(context: Context, files: List<File>, target: File, move: Boolean) {
        if (progress != null) return
        val app = context.applicationContext
        progress = 0f
        job = scope.launch {
            var failures = 0
            try {
                withContext(Dispatchers.IO) {
                    val total = FileOps.totalBytes(files).coerceAtLeast(1)
                    var done = 0L
                    var shown = 0
                    val report: (Long) -> Boolean = { bytes ->
                        done += bytes
                        val percent = (done * 100 / total).toInt().coerceAtMost(100)
                        if (percent != shown) {
                            shown = percent
                            progress = percent / 100f
                        }
                        isActive
                    }
                    for (file in files) {
                        ensureActive()
                        val result = runCatching {
                            if (move) FileOps.move(file, target, report) else FileOps.copy(file, target, report)
                        }
                        if (result.isFailure && isActive) failures++
                    }
                }
            } finally {
                progress = null
                finished++
                if (failures > 0) toast(app, R.string.op_failed)
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

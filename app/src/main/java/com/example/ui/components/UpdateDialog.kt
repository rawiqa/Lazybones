package com.example.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.update.ReleaseInfo
import com.example.update.UpdateState
import java.io.File

fun formatMb(bytes: Long): String = String.format(java.util.Locale.US, "%.1f МБ", bytes / 1_048_576.0)

/** Диалог «Доступна новая версия»: что нового → скачивание → установка. */
@Composable
fun UpdateDialog(
    state: UpdateState,
    currentVersion: String,
    onDownload: (ReleaseInfo) -> Unit,
    onInstall: (File) -> Unit,
    onLater: (String) -> Unit
) {
    val info = when (state) {
        is UpdateState.Available -> state.info
        is UpdateState.Downloading -> state.info
        is UpdateState.Ready -> state.info
        else -> return
    }
    AlertDialog(
        onDismissRequest = { onLater(info.version) },
        title = { Text("Доступна версия ${info.version}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 360.dp)) {
                Text("У вас установлена $currentVersion.", style = MaterialTheme.typography.bodyMedium)
                when (state) {
                    is UpdateState.Downloading -> {
                        val p = if (state.total > 0) state.done.toFloat() / state.total else 0f
                        LinearProgressIndicator(progress = { p }, modifier = Modifier.padding(vertical = 12.dp))
                        Text("Скачано ${formatMb(state.done)} из ${formatMb(state.total)}", style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Ready -> Text(
                        "Обновление скачано и проверено. Нажмите «Установить», Android попросит подтвердить установку.",
                        modifier = Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    else -> if (info.notes.isNotBlank()) {
                        Text("Что нового", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                        Text(info.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            when (state) {
                is UpdateState.Available -> TextButton(onClick = { onDownload(info) }) { Text("Скачать (${formatMb(info.sizeBytes)})") }
                is UpdateState.Ready -> TextButton(onClick = { onInstall(state.file) }) { Text("Установить") }
                else -> Unit
            }
        },
        dismissButton = {
            TextButton(onClick = { onLater(info.version) }) {
                Text(if (state is UpdateState.Downloading) "Свернуть" else "Позже")
            }
        }
    )
}

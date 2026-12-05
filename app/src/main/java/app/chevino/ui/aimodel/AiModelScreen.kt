package app.chevino.ui.aimodel

import android.Manifest
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.llm.ModelState
import app.chevino.core.llm.VlmModel
import app.chevino.core.llm.VlmVariant
import app.chevino.ui.common.ConfirmDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiModelScreen(onBack: () -> Unit, viewModel: AiModelViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun size(bytes: Long) = Formatter.formatShortFileSize(context, bytes)
    var mobileData by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<VlmVariant?>(null) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<VlmVariant?>(null) }
    // Solo per mostrare l'avanzamento nella notifica: il download funziona anche senza.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pending?.let { v -> viewModel.download(v, mobileData) }
    }
    val startDownload = { v: VlmVariant ->
        pending = v
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS) else viewModel.download(v, mobileData)
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(viewModel::export)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.ai_intro))
            }
            Text(stringResource(R.string.ai_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            val device = state.device
            if (device != null && !device.supported) {
                Notice(false, stringResource(R.string.ai_unsupported))
                return@Column
            }

            val installedCount = state.variants.count { it.state == ModelState.Installed }
            if (installedCount > 0) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.ai_enabled)) },
                    supportingContent = { Text(stringResource(R.string.ai_enabled_help)) },
                    trailingContent = { Switch(state.enabled, viewModel::setEnabled) },
                )
            }
            val anyDownloadable = state.variants.any { it.state is ModelState.NotInstalled || it.state is ModelState.Failed }
            if (anyDownloadable) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(mobileData, { mobileData = it })
                    Text(stringResource(R.string.ai_mobile_data))
                }
            }

            for (vs in state.variants) {
                val v = vs.variant
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(v.displayName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                if (v == VlmModel.QWEN3_VL_4B) R.string.ai_variant_4b else R.string.ai_variant_2b,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            stringResource(R.string.ai_model_info, size(v.totalBytes), VlmModel.LICENSE) + " · " +
                                stringResource(R.string.ai_seconds, v.typicalSeconds.first, v.typicalSeconds.last),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        when (val m = vs.state) {
                            ModelState.NotInstalled, is ModelState.Failed -> {
                                if (m is ModelState.Failed) {
                                    Notice(false, stringResource(if (m.reason == "checksum") R.string.ai_err_checksum else R.string.ai_err_download))
                                }
                                if (device != null && !device.enoughRam(v)) {
                                    Notice(false, stringResource(R.string.ai_low_ram, size(device.ramBytes)), warning = true)
                                }
                                if (device != null && !device.enoughSpace(v)) Notice(false, stringResource(R.string.ai_low_space, size(device.freeBytes)))
                                Button(onClick = { startDownload(v) }, enabled = device?.enoughSpace(v) != false) {
                                    Text(stringResource(R.string.ai_download, size(v.totalBytes)))
                                }
                            }
                            is ModelState.Downloading -> {
                                Text(
                                    if (m.waitingForNetwork) stringResource(if (mobileData) R.string.ai_waiting_network else R.string.ai_waiting_wifi)
                                    else stringResource(R.string.ai_downloading, size(m.bytes), size(m.total)),
                                )
                                LinearProgressIndicator(progress = { m.bytes.toFloat() / m.total }, modifier = Modifier.fillMaxWidth())
                                Text(stringResource(R.string.ai_download_background), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                OutlinedButton(onClick = { viewModel.cancel(v) }) { Text(stringResource(R.string.ai_pause)) }
                            }
                            ModelState.Installed -> {
                                if (vs.active) {
                                    Notice(true, stringResource(R.string.ai_in_use))
                                } else {
                                    Notice(true, stringResource(R.string.ai_installed))
                                    Button(onClick = { viewModel.use(v) }) { Text(stringResource(R.string.ai_use_this)) }
                                }
                                OutlinedButton(onClick = { confirmDelete = v }) { Text(stringResource(R.string.ai_delete, size(v.totalBytes))) }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()
            Text(stringResource(R.string.ai_examples_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ai_examples_intro), style = MaterialTheme.typography.bodyMedium)
            ListItem(
                headlineContent = { Text(stringResource(R.string.ai_examples_collect)) },
                supportingContent = { Text(stringResource(R.string.ai_examples_count, state.examples.total, state.examples.corrected)) },
                trailingContent = { Switch(state.collect, viewModel::setCollect) },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { exportLauncher.launch("chevino-esempi.zip") }, enabled = state.examples.total > 0) {
                    Text(stringResource(R.string.ai_examples_export))
                }
                OutlinedButton(onClick = { confirmClear = true }, enabled = state.examples.total > 0) {
                    Text(stringResource(R.string.ai_examples_clear))
                }
            }
            state.exported?.let { n ->
                Notice(n >= 0, if (n >= 0) stringResource(R.string.ai_examples_exported, n) else stringResource(R.string.ai_examples_export_failed))
            }
        }
    }
    confirmDelete?.let { v ->
        ConfirmDialog(
            title = stringResource(R.string.ai_delete_confirm),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = { confirmDelete = null; viewModel.delete(v) },
            onDismiss = { confirmDelete = null },
        )
    }
    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.ai_examples_clear_confirm),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = { confirmClear = false; viewModel.clearExamples() },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun Notice(ok: Boolean, text: String, warning: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            when { ok -> Icons.Outlined.CheckCircle; warning -> Icons.Outlined.Warning; else -> Icons.Outlined.ErrorOutline },
            null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(text)
    }
}

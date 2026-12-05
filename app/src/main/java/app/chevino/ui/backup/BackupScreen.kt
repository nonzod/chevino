package app.chevino.ui.backup

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.backup.BackupRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupRepository.MIME)) { uri ->
        uri?.let(viewModel::export)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::restore)
    }
    val working = state == BackupUiState.Working

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_title)) },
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
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.backup_export_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.backup_export_help), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { create.launch(viewModel.suggestedName()) }, enabled = !working) {
                        Icon(Icons.Outlined.FileDownload, null)
                        Text(stringResource(R.string.backup_export), Modifier.padding(start = 8.dp))
                    }
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.backup_restore_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.backup_restore_help), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(
                        onClick = { open.launch(arrayOf(BackupRepository.MIME, "application/octet-stream", "application/x-zip-compressed")) },
                        enabled = !working,
                    ) {
                        Icon(Icons.Outlined.FileUpload, null)
                        Text(stringResource(R.string.backup_restore), Modifier.padding(start = 8.dp))
                    }
                }
            }
            when (val s = state) {
                BackupUiState.Idle -> Unit
                BackupUiState.Working -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.backup_working))
                }
                is BackupUiState.Exported -> Outcome(
                    ok = true,
                    text = stringResource(
                        R.string.backup_exported,
                        pluralStringResource(R.plurals.backup_photos, s.result.photos, s.result.photos),
                        Formatter.formatShortFileSize(context, s.result.bytes),
                    ),
                )
                is BackupUiState.Restored -> Outcome(
                    ok = true,
                    text = buildString {
                        append(stringResource(R.string.backup_restored, s.result.stats.wines, s.result.stats.tastings, s.result.photos))
                        if (s.result.identityRestored) append("\n\n").append(stringResource(R.string.backup_identity_restored, s.result.from))
                    },
                )
                is BackupUiState.Error -> Outcome(
                    ok = false,
                    text = stringResource(if (s.invalidFile) R.string.backup_err_invalid else R.string.backup_err_generic),
                )
            }
        }
    }
}

@Composable
private fun Outcome(ok: Boolean, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(
            if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(text)
    }
}

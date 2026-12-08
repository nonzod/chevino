package app.chevino.ui.backup

import app.chevino.ui.common.AppRule
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.BackupError
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppButtonStyle
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.StatusNote
import app.chevino.ui.common.LoadingDots
import app.chevino.ui.common.frame
import app.chevino.ui.theme.Tokens
import kotlinx.coroutines.delay

@Composable
fun BackupScreen(onBack: () -> Unit, viewModel: BackupViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BACKUP_MIME)) { uri ->
        uri?.let(viewModel::export)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::restore)
    }
    val working = state == BackupUiState.Working

    Scaffold(
        containerColor = Tokens.Background,
        topBar = { AppTopBar(stringResource(R.string.backup_title), onBack, backDescription = stringResource(R.string.back)) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BackupCard(Glyph.Download, stringResource(R.string.backup_export_title), dark = true) {
                Text(stringResource(R.string.backup_export_help), style = Tokens.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp))
                AppButton(stringResource(R.string.backup_export), { create.launch(viewModel.suggestedName()) }, icon = Glyph.Download, enabled = !working)
            }
            BackupCard(Glyph.Upload, stringResource(R.string.backup_restore_title), dark = false) {
                Text(stringResource(R.string.backup_restore_help), style = Tokens.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp))
                AppButton(
                    stringResource(R.string.backup_restore),
                    { open.launch(arrayOf(BACKUP_MIME, "application/octet-stream", "application/x-zip-compressed")) },
                    icon = Glyph.Upload,
                    style = AppButtonStyle.Ghost,
                    enabled = !working,
                )
            }
            when (val s = state) {
                BackupUiState.Idle -> Unit
                BackupUiState.Working -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoadingDots()
                    Text(stringResource(R.string.backup_working), style = Tokens.Body)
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
                    text = stringResource(
                        when (s.error) {
                            BackupError.NotABackup, BackupError.Corrupted -> R.string.backup_err_invalid
                            BackupError.NewerVersion -> R.string.backup_err_newer
                            BackupError.CannotOpen -> R.string.backup_err_open
                            BackupError.Io -> R.string.backup_err_generic
                        },
                    ),
                )
            }
        }
    }
}

/** Card con testata (icona + titolo) e corpo; [dark] = testata bordeaux scuro con icona oro. */
@Composable
private fun BackupCard(icon: Glyph, title: String, dark: Boolean, content: @Composable () -> Unit) {
    AppCard(contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            Modifier.fillMaxWidth().background(if (dark) Tokens.PrimaryDark else Tokens.Surface).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).frame(if (dark) Tokens.Primary else Tokens.Background, border = if (dark) Tokens.AccentOnDark else Tokens.Outline),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(icon, null, tint = if (dark) Tokens.AccentOnDark else Tokens.Primary) }
            Text(title, style = Tokens.Section.copy(fontSize = 21.sp, color = if (dark) Tokens.OnDark else Tokens.Ink), modifier = Modifier.weight(1f))
        }
        AppRule()
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

@Composable
private fun Outcome(ok: Boolean, text: String) {
    StatusNote(ok, text, Modifier.fillMaxWidth().frame(Tokens.SurfaceAlt).padding(horizontal = 16.dp, vertical = 14.dp))
}

private const val BACKUP_MIME = "application/zip"

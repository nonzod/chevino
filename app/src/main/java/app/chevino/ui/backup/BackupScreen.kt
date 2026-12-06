package app.chevino.ui.backup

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
import app.chevino.core.data.backup.BackupRepository
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelButtonStyle
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.StatusNote
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.theme.Px
import kotlinx.coroutines.delay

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
        containerColor = Px.Cream,
        topBar = { PixelTopBar(stringResource(R.string.backup_title), onBack, backDescription = stringResource(R.string.back)) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 12.dp, top = 22.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            BackupCard(PxIcon.Download, stringResource(R.string.backup_export_title), dark = true) {
                Text(stringResource(R.string.backup_export_help), style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp))
                PixelButton(stringResource(R.string.backup_export), { create.launch(viewModel.suggestedName()) }, icon = PxIcon.Download, enabled = !working)
            }
            BackupCard(PxIcon.Upload, stringResource(R.string.backup_restore_title), dark = false) {
                Text(stringResource(R.string.backup_restore_help), style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp))
                PixelButton(
                    stringResource(R.string.backup_restore),
                    { open.launch(arrayOf(BackupRepository.MIME, "application/octet-stream", "application/x-zip-compressed")) },
                    icon = PxIcon.Upload,
                    style = PixelButtonStyle.Ghost,
                    enabled = !working,
                )
            }
            when (val s = state) {
                BackupUiState.Idle -> Unit
                BackupUiState.Working -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PixelDots()
                    Text(stringResource(R.string.backup_working), style = Px.Body)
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

/** Card con testata (icona + titolo) e corpo; [dark] = testata bordeaux scuro con icona oro. */
@Composable
private fun BackupCard(icon: PxIcon, title: String, dark: Boolean, content: @Composable () -> Unit) {
    PixelCard(contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            Modifier.fillMaxWidth().background(if (dark) Px.BordeauxDark else Px.Paper).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).pixelFrame(if (dark) Px.Bordeaux else Px.Cream, border = if (dark) Px.GoldLight else Px.Ink),
                contentAlignment = Alignment.Center,
            ) { PixelIcon(icon, null, tint = if (dark) Px.GoldLight else Px.Bordeaux) }
            Text(title, style = Px.Section.copy(fontSize = 21.sp, color = if (dark) Px.Cream else Px.Ink), modifier = Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Px.Ink))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
    }
}

/** Tre quadratini che si accendono in sequenza, al posto dello spinner. */
@Composable
private fun PixelDots() {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(350); step = (step + 1) % 3 } }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { Box(Modifier.size(8.dp).background(if (it == step) Px.Bordeaux else Px.Track)) }
    }
}

@Composable
private fun Outcome(ok: Boolean, text: String) {
    StatusNote(ok, text, Modifier.fillMaxWidth().pixelFrame(Px.Sand).padding(horizontal = 16.dp, vertical = 14.dp))
}

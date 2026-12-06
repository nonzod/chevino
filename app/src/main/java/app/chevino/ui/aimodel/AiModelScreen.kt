package app.chevino.ui.aimodel

import android.Manifest
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.llm.ModelState
import app.chevino.core.llm.VlmModel
import app.chevino.core.llm.VlmVariant
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelButtonStyle
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelCheckbox
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelSwitch
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.SegmentedProgress
import app.chevino.ui.common.StatusNote
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.theme.Px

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
        containerColor = Px.Cream,
        topBar = { PixelTopBar(stringResource(R.string.ai_title), onBack, backDescription = stringResource(R.string.back)) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 12.dp, top = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.padding(end = 3.dp, bottom = 3.dp).size(52.dp).pixelFrame(Px.BordeauxDark, shadow = 3.dp),
                    contentAlignment = Alignment.Center,
                ) { PixelIcon(PxIcon.Sparkle, null, size = 36.dp, tint = Px.GoldLight) }
                Text(stringResource(R.string.ai_intro), style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp), modifier = Modifier.weight(1f))
            }
            Row(Modifier.padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                PixelIcon(PxIcon.Lock, null, Modifier.padding(top = 3.dp), size = 12.dp, tint = Px.GoldText)
                Text(stringResource(R.string.ai_privacy), style = Px.Secondary.copy(lineHeight = 20.sp))
            }

            val device = state.device
            if (device != null && !device.supported) {
                Notice(false, stringResource(R.string.ai_unsupported))
                return@Column
            }

            val installedCount = state.variants.count { it.state == ModelState.Installed }
            if (installedCount > 0) {
                SwitchRow(stringResource(R.string.ai_enabled), stringResource(R.string.ai_enabled_help), state.enabled, viewModel::setEnabled)
            }
            val anyDownloadable = state.variants.any { it.state is ModelState.NotInstalled || it.state is ModelState.Failed }
            if (anyDownloadable) {
                Row(
                    Modifier.padding(end = 4.dp).heightIn(min = 44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PixelCheckbox(mobileData, { mobileData = it })
                    Text(stringResource(R.string.ai_mobile_data), style = Px.BodySmall.copy(fontSize = 15.sp))
                }
            }

            for (vs in state.variants) {
                val v = vs.variant
                PixelCard(shadowColor = if (vs.active) Px.Bordeaux else Px.Ink) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(v.displayName, style = Px.Section.copy(fontSize = 22.sp), modifier = Modifier.weight(1f))
                        if (vs.active) {
                            CapsText(
                                stringResource(R.string.settings_ai_badge_in_use), color = Px.Paper, style = Px.Caps.copy(fontSize = 10.sp),
                                modifier = Modifier.background(Px.Bordeaux).padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    Text(
                        stringResource(if (v == VlmModel.QWEN3_VL_4B) R.string.ai_variant_4b else R.string.ai_variant_2b),
                        style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp),
                    )
                    CapsText(
                        stringResource(R.string.ai_model_info, size(v.totalBytes), VlmModel.LICENSE) + " \u00b7 " +
                            stringResource(R.string.ai_seconds, v.typicalSeconds.first, v.typicalSeconds.last),
                        style = Px.Caps.copy(lineHeight = 18.sp),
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
                            PixelButton(
                                stringResource(R.string.ai_download, size(v.totalBytes)), { startDownload(v) },
                                icon = PxIcon.Download, enabled = device?.enoughSpace(v) != false,
                            )
                        }
                        is ModelState.Downloading -> {
                            Text(
                                if (m.waitingForNetwork) stringResource(if (mobileData) R.string.ai_waiting_network else R.string.ai_waiting_wifi)
                                else stringResource(R.string.ai_downloading, size(m.bytes), size(m.total)),
                                style = Px.ItemTitle,
                            )
                            SegmentedProgress(10, (10L * m.bytes / m.total.coerceAtLeast(1)).toInt().coerceIn(0, 10), gap = 3.dp)
                            Text(stringResource(R.string.ai_download_background), style = Px.Secondary)
                            PixelButton(stringResource(R.string.ai_pause), { viewModel.cancel(v) }, icon = PxIcon.Pause, style = PixelButtonStyle.Ghost)
                        }
                        ModelState.Installed -> {
                            if (vs.active) {
                                Notice(true, stringResource(R.string.ai_in_use))
                            } else {
                                Notice(true, stringResource(R.string.ai_installed))
                                PixelButton(stringResource(R.string.ai_use_this), { viewModel.use(v) })
                            }
                            PixelButton(
                                stringResource(R.string.ai_delete, size(v.totalBytes)), { confirmDelete = v },
                                icon = PxIcon.Trash, style = PixelButtonStyle.Ghost,
                            )
                        }
                    }
                }
            }

            Ornament(Modifier.padding(end = 4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ai_examples_title), style = Px.Section.copy(fontSize = 22.sp))
                Text(stringResource(R.string.ai_examples_intro), style = Px.BodySmall.copy(lineHeight = 22.sp))
                SwitchRow(
                    stringResource(R.string.ai_examples_collect),
                    stringResource(R.string.ai_examples_count, state.examples.total, state.examples.corrected),
                    state.collect, viewModel::setCollect, Modifier,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PixelButton(
                        stringResource(R.string.ai_examples_export), { exportLauncher.launch("chevino-esempi.zip") },
                        enabled = state.examples.total > 0,
                    )
                    PixelButton(
                        stringResource(R.string.ai_examples_clear), { confirmClear = true },
                        style = PixelButtonStyle.Ghost, enabled = state.examples.total > 0,
                    )
                }
                state.exported?.let { n ->
                    Notice(n >= 0, if (n >= 0) stringResource(R.string.ai_examples_exported, n) else stringResource(R.string.ai_examples_export_failed))
                }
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

/** Riga in riquadro con titolo, spiegazione e interruttore. */
@Composable
private fun SwitchRow(title: String, help: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().padding(end = 4.dp).pixelFrame(Px.Paper).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Px.ItemTitle)
            Text(help, style = Px.Secondary.copy(lineHeight = 18.sp))
        }
        PixelSwitch(checked, onChange)
    }
}

@Composable
private fun Notice(ok: Boolean, text: String, warning: Boolean = false) {
    StatusNote(ok, text, warning = warning)
}

package app.chevino.ui.sync

import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.sync.DuplicatePair
import app.chevino.core.sync.SyncPermissions
import app.chevino.core.sync.SyncState
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelButtonStyle
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.SegmentedProgress
import app.chevino.ui.common.dither
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.theme.Px
import kotlinx.coroutines.delay

@Composable
fun SyncScreen(onBack: () -> Unit, viewModel: SyncViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val duplicates by viewModel.duplicatePairs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val needed = remember { SyncPermissions.required() }
    var granted by remember {
        mutableStateOf(needed.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = needed.all { result[it] == true || ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) viewModel.start()
    }

    Scaffold(
        containerColor = Px.Cream,
        topBar = { PixelTopBar(stringResource(R.string.sync_title), onBack, backDescription = stringResource(R.string.back)) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = padding.calculateTopPadding() + 22.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item {
                when (val s = state) {
                    SyncState.Idle -> IdleCard(onStart = { if (granted) viewModel.start() else launcher.launch(needed.toTypedArray()) })
                    is SyncState.Searching -> SearchingCard(s, viewModel)
                    is SyncState.Connecting -> Progress(stringResource(R.string.sync_connecting, s.peerName))
                    is SyncState.Confirm -> ConfirmCard(s, viewModel)
                    is SyncState.Syncing -> SyncingCard(s)
                    is SyncState.Done -> DoneCard(s, onAgain = viewModel::again)
                    is SyncState.Failed -> FailedCard(s, onAgain = viewModel::again)
                }
            }
            if (duplicates.isNotEmpty()) {
                item {
                    Column(Modifier.padding(top = 8.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.dup_title), style = Px.Section.copy(fontSize = 22.sp))
                        Text(stringResource(R.string.dup_help), style = Px.Secondary.copy(fontSize = 14.sp, lineHeight = 21.sp))
                    }
                }
                items(duplicates, key = { it.keep.id + it.drop.id }) { pair ->
                    DuplicateCard(pair, onMerge = { viewModel.merge(pair) }, onDismiss = { viewModel.dismiss(pair) })
                }
            }
        }
    }
}

@Composable
private fun IdleCard(onStart: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Box(
            Modifier.padding(end = 6.dp, bottom = 6.dp).size(112.dp)
                .pixelFrame(Px.BordeauxDark, shadow = 6.dp)
                .dither(Px.GoldLight.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center,
        ) { PixelIcon(PxIcon.People, null, size = 72.dp, tint = Px.GoldLight) }
        Text(stringResource(R.string.sync_intro), style = Px.Body, textAlign = TextAlign.Center)
        PixelButton(stringResource(R.string.sync_start), onStart, modifier = Modifier.fillMaxWidth().padding(end = 3.dp))
        Text(stringResource(R.string.sync_privacy), style = Px.Secondary.copy(fontSize = 14.sp, lineHeight = 21.sp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun SearchingCard(s: SyncState.Searching, vm: SyncViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PixelDots()
            Text(stringResource(R.string.sync_searching), style = Px.Section, modifier = Modifier.weight(1f))
        }
        Text(stringResource(R.string.sync_searching_help), style = Px.Secondary.copy(fontSize = 14.sp, lineHeight = 21.sp))
        for (peer in s.peers) {
            PixelCard(
                Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(14.dp),
                onClick = { vm.connect(peer) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PixelIcon(PxIcon.Phone, null, tint = Px.Bordeaux)
                    Column(Modifier.weight(1f)) {
                        Text(peer.name, style = Px.ItemTitle)
                        Text(stringResource(R.string.sync_tap_to_connect), style = Px.Secondary)
                    }
                    PixelIcon(PxIcon.ChevRight, null, size = 12.dp, tint = Px.Ink)
                }
            }
        }
    }
}

@Composable
private fun ConfirmCard(s: SyncState.Confirm, vm: SyncViewModel) {
    PixelCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(
                stringResource(R.string.sync_confirm_title, s.peerName),
                style = Px.Section.copy(fontSize = 24.sp, lineHeight = 28.sp), textAlign = TextAlign.Center,
            )
            // Il codice, cifra per cifra; per l'accessibilità viene letto come un unico testo.
            Row(
                Modifier.semantics(mergeDescendants = true) { contentDescription = s.code },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (ch in s.code) {
                    Box(
                        Modifier.padding(end = 4.dp, bottom = 4.dp).size(width = 56.dp, height = 68.dp)
                            .pixelFrame(Px.Ink, border = Px.Ink, shadow = 4.dp, shadowColor = Px.Gold),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(ch.toString(), style = Px.Number.copy(fontSize = 44.sp, lineHeight = 48.sp, color = Px.GoldLight), modifier = Modifier.clearAndSetSemantics { })
                    }
                }
            }
            Text(stringResource(R.string.sync_confirm_help), style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp), textAlign = TextAlign.Center)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PixelButton(stringResource(R.string.sync_reject), { vm.reject(s.endpointId) }, style = PixelButtonStyle.Ghost, modifier = Modifier.weight(1f))
                PixelButton(stringResource(R.string.sync_accept), { vm.accept(s.endpointId) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SyncingCard(s: SyncState.Syncing) {
    val label = when (s.step) {
        SyncState.Step.Exchanging -> stringResource(R.string.sync_step_exchanging, s.peerName)
        SyncState.Step.Photos -> stringResource(R.string.sync_step_photos, s.photosReceived, s.photosExpected)
        SyncState.Step.Finishing -> stringResource(R.string.sync_step_finishing)
    }
    PixelCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = Px.Section.copy(fontSize = 22.sp, lineHeight = 26.sp))
        if (s.step == SyncState.Step.Photos && s.photosExpected > 0) {
            // Un blocco per foto fino a 20 foto; oltre, scala a 12 blocchi.
            val total = if (s.photosExpected <= 20) s.photosExpected else 12
            val filled = if (s.photosExpected <= 20) s.photosReceived else (s.photosReceived * 12L / s.photosExpected).toInt()
            SegmentedProgress(total, filled.coerceIn(0, total), segmentHeight = 18.dp)
        } else {
            IndeterminateBlocks()
        }
        Text(stringResource(R.string.sync_keep_close), style = Px.Secondary.copy(fontSize = 14.sp, lineHeight = 21.sp))
    }
}

/** Blocchi che scorrono: avanzamento indeterminato. */
@Composable
private fun IndeterminateBlocks() {
    val total = 12
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(180); step = (step + 1) % total } }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { i ->
            val on = (i - step + total) % total < 3
            Box(Modifier.weight(1f).height(18.dp).pixelFrame(if (on) Px.Bordeaux else Px.Paper))
        }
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
private fun Progress(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PixelDots()
        Text(text, style = Px.Section)
    }
}

@Composable
private fun DoneCard(s: SyncState.Done, onAgain: () -> Unit) {
    PixelCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).pixelFrame(Px.Bordeaux), contentAlignment = Alignment.Center) {
                PixelIcon(PxIcon.Check, null, size = 12.dp, tint = Px.Paper)
            }
            Text(stringResource(R.string.sync_done, s.peerName), style = Px.Section.copy(lineHeight = 23.sp), modifier = Modifier.weight(1f))
        }
        if (s.stats.total == 0 && s.photosReceived == 0) {
            Text(stringResource(R.string.sync_nothing_new), style = Px.Body)
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Counter(s.stats.wines, pluralStringResource(R.plurals.settings_sync_label_wines, s.stats.wines), Modifier.weight(1f))
                Counter(s.stats.tastings, pluralStringResource(R.plurals.settings_sync_label_tastings, s.stats.tastings), Modifier.weight(1f))
                Counter(s.photosReceived, pluralStringResource(R.plurals.settings_sync_label_photos, s.photosReceived), Modifier.weight(1f))
            }
        }
        PixelButton(stringResource(R.string.sync_again), onAgain, style = PixelButtonStyle.Ghost)
    }
}

/** Riquadro con numero grande ed etichetta; il testo accessibile è il plurale completo. */
@Composable
private fun Counter(n: Int, label: String, modifier: Modifier) {
    val full = "$n $label"
    Column(
        modifier.pixelFrame(Px.Cream).padding(horizontal = 6.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = full },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(n.toString(), style = Px.Number.copy(fontSize = 26.sp, lineHeight = 30.sp), modifier = Modifier.clearAndSetSemantics { })
        CapsText(label, style = Px.Caps.copy(fontSize = 10.sp, lineHeight = 13.sp), modifier = Modifier.clearAndSetSemantics { }, color = Px.Muted)
    }
}

@Composable
private fun FailedCard(s: SyncState.Failed, onAgain: () -> Unit) {
    val reason = when (s.reason) {
        SyncState.Reason.Rejected -> stringResource(R.string.sync_err_rejected)
        SyncState.Reason.ConnectionLost -> stringResource(R.string.sync_err_lost)
        SyncState.Reason.Timeout -> stringResource(R.string.sync_err_timeout)
        SyncState.Reason.Protocol -> stringResource(R.string.sync_err_protocol)
        SyncState.Reason.Nearby -> stringResource(R.string.sync_err_nearby)
    }
    PixelCard(Modifier.fillMaxWidth(), shadowColor = Px.Error, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(36.dp).pixelFrame(Px.Error), contentAlignment = Alignment.Center) {
                PixelIcon(PxIcon.Alert, null, tint = Px.Paper)
            }
            Text(reason, style = Px.ItemTitle.copy(fontSize = 19.sp, lineHeight = 23.sp), modifier = Modifier.weight(1f))
        }
        Text(stringResource(R.string.sync_err_safe), style = Px.BodySmall.copy(fontSize = 15.sp, lineHeight = 22.sp))
        PixelButton(stringResource(R.string.sync_retry), onAgain)
    }
}

@Composable
private fun DuplicateCard(pair: DuplicatePair, onMerge: () -> Unit, onDismiss: () -> Unit) {
    PixelCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(wineLine(pair.keep), style = Px.BodySmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GoldDashes(Modifier.weight(1f))
            CapsText("o", color = Px.GoldText)
            GoldDashes(Modifier.weight(1f))
        }
        Text(wineLine(pair.drop), style = Px.BodySmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            PixelButton(stringResource(R.string.dup_not_same), onDismiss, style = PixelButtonStyle.Ghost)
            PixelButton(stringResource(R.string.dup_merge), onMerge)
        }
    }
}

/** Filo oro tratteggiato (4 dp pieno, 4 dp vuoto). */
@Composable
private fun GoldDashes(modifier: Modifier) {
    Box(
        modifier.height(4.dp).drawBehind {
            val d = 4.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawRect(Px.Gold, Offset(x, 0f), Size(minOf(d, size.width - x), size.height))
                x += d * 2
            }
        },
    )
}

private fun wineLine(w: WineEntity) = listOf(w.producer, w.name, w.denomination).filter { it.isNotBlank() }.joinToString(" · ")

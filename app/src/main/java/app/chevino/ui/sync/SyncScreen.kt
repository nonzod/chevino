package app.chevino.ui.sync

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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

@OptIn(ExperimentalMaterial3Api::class)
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
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sync_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    Text(
                        stringResource(R.string.dup_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        stringResource(R.string.dup_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Outlined.People, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.sync_intro), textAlign = TextAlign.Center)
        Button(onClick = onStart) { Text(stringResource(R.string.sync_start)) }
        Text(
            stringResource(R.string.sync_privacy),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SearchingCard(s: SyncState.Searching, vm: SyncViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.sync_searching))
        }
        Text(
            stringResource(R.string.sync_searching_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        for (peer in s.peers) {
            Card(onClick = { vm.connect(peer) }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    headlineContent = { Text(peer.name) },
                    supportingContent = { Text(stringResource(R.string.sync_tap_to_connect)) },
                    leadingContent = { Icon(Icons.Outlined.PhoneAndroid, null) },
                )
            }
        }
    }
}

@Composable
private fun ConfirmCard(s: SyncState.Confirm, vm: SyncViewModel) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.sync_confirm_title, s.peerName), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(s.code, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.sync_confirm_help), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { vm.reject(s.endpointId) }) { Text(stringResource(R.string.sync_reject)) }
                Button(onClick = { vm.accept(s.endpointId) }) { Text(stringResource(R.string.sync_accept)) }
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label)
        if (s.step == SyncState.Step.Photos && s.photosExpected > 0) {
            LinearProgressIndicator(progress = { s.photosReceived.toFloat() / s.photosExpected }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Text(stringResource(R.string.sync_keep_close), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Progress(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(text)
    }
}

@Composable
private fun DoneCard(s: SyncState.Done, onAgain: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.sync_done, s.peerName), style = MaterialTheme.typography.titleMedium)
            }
            if (s.stats.total == 0 && s.photosReceived == 0) {
                Text(stringResource(R.string.sync_nothing_new))
            } else {
                Text(pluralStringResource(R.plurals.sync_new_wines, s.stats.wines, s.stats.wines))
                Text(pluralStringResource(R.plurals.sync_new_tastings, s.stats.tastings, s.stats.tastings))
                Text(pluralStringResource(R.plurals.sync_new_photos, s.photosReceived, s.photosReceived))
            }
            TextButton(onClick = onAgain) { Text(stringResource(R.string.sync_again)) }
        }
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                Text(reason)
            }
            Text(stringResource(R.string.sync_err_safe), style = MaterialTheme.typography.bodySmall)
            Button(onClick = onAgain) { Text(stringResource(R.string.sync_retry)) }
        }
    }
}

@Composable
private fun DuplicateCard(pair: DuplicatePair, onMerge: () -> Unit, onDismiss: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(wineLine(pair.keep), fontWeight = FontWeight.SemiBold)
            Text(wineLine(pair.drop), fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dup_not_same)) }
                Button(onClick = onMerge) { Text(stringResource(R.string.dup_merge)) }
            }
        }
    }
}

private fun wineLine(w: WineEntity) = listOf(w.producer, w.name, w.denomination).filter { it.isNotBlank() }.joinToString(" · ")

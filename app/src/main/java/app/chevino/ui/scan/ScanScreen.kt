package app.chevino.ui.scan

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.WineEntity
import app.chevino.core.recognition.RecognitionResult
import app.chevino.ui.common.CameraPreview
import app.chevino.ui.common.WithCameraPermission
import app.chevino.ui.wine.WineForm
import coil3.compose.AsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onManual: () -> Unit,
    onSaved: (String) -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.step == ScanStep.Review) R.string.scan_review_title else R.string.scan_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    when (state.step) {
                        ScanStep.Capture -> TextButton(onClick = onManual) { Text(stringResource(R.string.scan_manual)) }
                        ScanStep.Review -> TextButton(enabled = !state.saving, onClick = { viewModel.save(onSaved) }) {
                            Text(stringResource(R.string.save))
                        }
                        ScanStep.Analyzing -> Unit
                    }
                },
            )
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (state.step) {
            ScanStep.Capture -> CaptureStep(state, viewModel, modifier)
            ScanStep.Analyzing -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.scan_analyzing))
                    if (state.aiMayRun) {
                        Text(
                            stringResource(R.string.scan_ai_wait),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 32.dp),
                        )
                        TextButton(onClick = viewModel::cancelAnalysis) { Text(stringResource(R.string.cancel)) }
                    }
                }
            }
            ScanStep.Review -> ReviewStep(state, viewModel, modifier)
        }
    }
}

@Composable
private fun CaptureStep(state: ScanUiState, viewModel: ScanViewModel, modifier: Modifier) {
    val context = LocalContext.current
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ScanViewModel.MAX_SHOTS)) { uris ->
        uris.forEach(viewModel::addShot)
    }

    WithCameraPermission(modifier) {
        Box(modifier.fillMaxSize()) {
            CameraPreview(Modifier.fillMaxSize(), imageCapture = imageCapture)
            Text(
                stringResource(R.string.scan_hint),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.55f)).navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.shots.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.shots.forEachIndexed { i, uri -> ShotThumb(uri, i, onRemove = { viewModel.removeShot(i) }) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Outlined.PhotoLibrary, stringResource(R.string.photo_gallery), tint = Color.White)
                    }
                    Spacer(Modifier.weight(1f))
                    // Pulsante di scatto
                    Box(
                        Modifier.size(72.dp).clip(CircleShape).background(Color.White)
                            .clickable(enabled = state.shots.size < ScanViewModel.MAX_SHOTS) {
                                val file = viewModel.newShotFile()
                                imageCapture.takePicture(
                                    ImageCapture.OutputFileOptions.Builder(file).build(),
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                            viewModel.addShot(Uri.fromFile(file))
                                        }
                                        override fun onError(exception: ImageCaptureException) {
                                            file.delete()
                                        }
                                    },
                                )
                            },
                    )
                    Spacer(Modifier.weight(1f))
                    Button(enabled = state.shots.isNotEmpty(), onClick = viewModel::analyze) {
                        Text(stringResource(R.string.scan_done))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShotThumb(uri: Uri, index: Int, onRemove: () -> Unit) {
    Box {
        AsyncImage(
            model = uri,
            contentDescription = stringResource(if (index == 0) R.string.scan_front else R.string.scan_back),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp)),
        )
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(24.dp)) {
            Icon(
                Icons.Outlined.Close, stringResource(R.string.scan_remove_photo), tint = Color.White,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape),
            )
        }
    }
}

@Composable
private fun ReviewStep(state: ScanUiState, viewModel: ScanViewModel, modifier: Modifier) {
    Column(
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            state.shots.forEach { uri ->
                AsyncImage(
                    model = uri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = viewModel::retake) { Text(stringResource(R.string.scan_retake)) }
        }

        if (state.source == RecognitionResult.Source.AI) {
            InfoCard(Icons.Outlined.AutoAwesome, stringResource(R.string.scan_ai_used))
        } else if (state.lowConfidence) {
            InfoCard(
                Icons.Outlined.Warning,
                stringResource(if (state.aiAvailable) R.string.scan_low_confidence else R.string.scan_low_confidence_no_ai),
            )
        }
        if (state.source == RecognitionResult.Source.OCR && state.aiAvailable) {
            OutlinedButton(onClick = { viewModel.analyze(forceAi = true) }) {
                Icon(Icons.Outlined.AutoAwesome, null)
                Text(stringResource(R.string.scan_try_ai), Modifier.padding(start = 8.dp))
            }
        }

        if (state.matches.isNotEmpty()) {
            Text(stringResource(R.string.scan_matches), style = MaterialTheme.typography.titleMedium)
            Column {
                state.matches.forEach { w -> MatchRow(w, selected = state.selectedMatchId == w.id) { viewModel.selectMatch(w.id) } }
                MatchRow(null, selected = state.selectedMatchId == null) { viewModel.selectMatch(null) }
            }
        }

        val match = state.selectedMatch
        if (match != null) {
            Text(stringResource(R.string.scan_add_to, match.name.ifBlank { match.producer }))
            androidx.compose.material3.OutlinedTextField(
                value = state.year,
                onValueChange = viewModel::onYearChange,
                label = { Text(stringResource(R.string.wine_first_vintage)) },
                singleLine = true,
                isError = state.showErrors && !state.yearValid,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            WineForm(
                draft = state.draft,
                onChange = viewModel::updateDraft,
                showErrors = state.showErrors,
                year = state.year,
                yearValid = state.yearValid,
                onYearChange = viewModel::onYearChange,
            )
        }
    }
}

@Composable
private fun MatchRow(wine: WineEntity?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        if (wine == null) {
            Text(stringResource(R.string.scan_new_wine))
        } else {
            Column {
                Text(wine.name.ifBlank { wine.producer }, style = MaterialTheme.typography.bodyLarge)
                val sub = listOf(wine.producer.takeIf { wine.name.isNotBlank() }.orEmpty(), wine.denomination)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun InfoCard(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Spacer(Modifier.size(8.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

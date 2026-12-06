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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.WineEntity
import app.chevino.core.recognition.RecognitionResult
import app.chevino.ui.common.CameraHint
import app.chevino.ui.common.CameraPreview
import app.chevino.ui.common.DottedDivider
import app.chevino.ui.common.InfoCard
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelButtonStyle
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelIconButton
import app.chevino.ui.common.PixelRadio
import app.chevino.ui.common.PixelTextField
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.SegmentedProgress
import app.chevino.ui.common.ViewfinderCorners
import app.chevino.ui.common.WithCameraPermission
import app.chevino.ui.common.dither
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.theme.Px
import app.chevino.ui.wine.WineForm
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** Ottagono "a gradini" (angoli tagliati a scalini da 1/12 del lato) del pulsante di scatto. */
private val StepShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    val s = w / 12f
    moveTo(2 * s, 0f)
    lineTo(w - 2 * s, 0f); lineTo(w - 2 * s, s); lineTo(w - s, s); lineTo(w - s, 2 * s); lineTo(w, 2 * s)
    lineTo(w, h - 2 * s); lineTo(w - s, h - 2 * s); lineTo(w - s, h - s); lineTo(w - 2 * s, h - s); lineTo(w - 2 * s, h)
    lineTo(2 * s, h); lineTo(2 * s, h - s); lineTo(s, h - s); lineTo(s, h - 2 * s); lineTo(0f, h - 2 * s)
    lineTo(0f, 2 * s); lineTo(s, 2 * s); lineTo(s, s); lineTo(2 * s, s)
    close()
}

private val ShotDark = Color(0xFF120709)

@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onManual: () -> Unit,
    onSaved: (String) -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = if (state.step == ScanStep.Capture) Px.Night else Px.Cream,
        topBar = {
            PixelTopBar(
                title = stringResource(if (state.step == ScanStep.Review) R.string.scan_review_title else R.string.scan_title),
                onBack = onBack,
                dark = state.step == ScanStep.Capture,
                backDescription = stringResource(R.string.back),
                actions = {
                    when (state.step) {
                        ScanStep.Capture -> Text(
                            stringResource(R.string.scan_manual).uppercase(),
                            style = Px.Caps.copy(color = Px.GoldLight),
                            modifier = Modifier
                                .clickable(role = Role.Button, onClick = onManual)
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 4.dp)
                                .wrapContentHeight(Alignment.CenterVertically),
                        )
                        ScanStep.Review -> PixelButton(
                            stringResource(R.string.save), onClick = { viewModel.save(onSaved) },
                            enabled = !state.saving, height = 44.dp,
                        )
                        ScanStep.Analyzing -> Unit
                    }
                },
            )
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (state.step) {
            ScanStep.Capture -> CaptureStep(state, viewModel, modifier)
            ScanStep.Analyzing -> AnalyzingStep(state, viewModel, modifier)
            ScanStep.Review -> ReviewStep(state, viewModel, modifier)
        }
    }
}

@Composable
private fun AnalyzingStep(state: ScanUiState, viewModel: ScanViewModel, modifier: Modifier) {
    // Barra a blocchi: il numero di blocchi pieni cresce e riparte, solo per far vedere che si lavora.
    var filled by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(450)
            filled = (filled + 1) % 9
        }
    }
    Column(modifier.fillMaxSize()) {
        Ornament(Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(start = 32.dp, end = 32.dp, bottom = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        ) {
            Box(
                Modifier
                    .padding(end = 6.dp, bottom = 6.dp)
                    .size(168.dp)
                    .pixelFrame(Px.BordeauxDark, shadow = 6.dp)
                    .dither(Px.GoldLight.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) {
                PixelIcon(PxIcon.Glass, null, size = 96.dp, tint = Px.GoldLight)
                PixelIcon(PxIcon.Sparkle, null, Modifier.align(Alignment.TopEnd).padding(14.dp), tint = Px.Cream)
            }
            SegmentedProgress(total = 8, filled = filled, modifier = Modifier.width(240.dp))
            Text(
                stringResource(R.string.scan_analyzing),
                style = Px.Section.copy(fontSize = 24.sp, lineHeight = 29.sp, textAlign = TextAlign.Center),
            )
            if (state.aiMayRun) {
                Text(
                    stringResource(R.string.scan_ai_wait),
                    style = Px.Body.copy(fontSize = 15.sp, lineHeight = 22.sp, color = Px.Muted, textAlign = TextAlign.Center),
                )
                PixelButton(stringResource(R.string.cancel), onClick = viewModel::cancelAnalysis, style = PixelButtonStyle.Ghost)
            }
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
    val canShoot = state.shots.size < ScanViewModel.MAX_SHOTS

    WithCameraPermission(modifier) {
        Box(modifier.fillMaxSize()) {
            CameraPreview(Modifier.fillMaxSize(), imageCapture = imageCapture)
            CameraHint(
                stringResource(R.string.scan_hint),
                Modifier.align(Alignment.TopCenter).padding(start = 24.dp, end = 24.dp, top = 16.dp),
            )
            ViewfinderCorners(Modifier.align(Alignment.Center).size(width = 230.dp, height = 300.dp))
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(ShotDark.copy(alpha = 0.85f))) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(Px.Gold))
                Column(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        state.shots.forEachIndexed { i, uri -> ShotThumb(uri, i, onRemove = { viewModel.removeShot(i) }) }
                        Box(
                            Modifier.size(64.dp).drawBehind {
                                drawRect(
                                    Px.Cream.copy(alpha = 0.4f),
                                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                                )
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${state.shots.size} / ${ScanViewModel.MAX_SHOTS}",
                                style = Px.Caps.copy(color = Px.Cream.copy(alpha = 0.7f), fontSize = 10.sp),
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        PixelIconButton(
                            PxIcon.Gallery, stringResource(R.string.photo_gallery),
                            onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            background = Color(0xFF2A1218), tint = Px.Cream, border = Px.GoldLight, shadow = 0.dp,
                        )
                        // Pulsante di scatto: ottagono a gradini, crema dentro oro
                        val shootLabel = stringResource(R.string.scan_shoot)
                        Box(
                            Modifier
                                .size(76.dp)
                                .clip(StepShape)
                                .background(if (canShoot) Px.GoldLight else Px.GoldLight.copy(alpha = 0.4f))
                                .clickable(enabled = canShoot, role = Role.Button, onClickLabel = shootLabel) {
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
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(60.dp).clip(StepShape).background(Px.Cream))
                        }
                        PixelButton(
                            stringResource(R.string.scan_done), onClick = viewModel::analyze,
                            style = PixelButtonStyle.Gold, enabled = state.shots.isNotEmpty(), shadow = 0.dp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShotThumb(uri: Uri, index: Int, onRemove: () -> Unit) {
    val label = stringResource(if (index == 0) R.string.scan_front else R.string.scan_back)
    Box(Modifier.size(64.dp)) {
        Box(Modifier.fillMaxSize().pixelFrame(Px.Bordeaux, border = Px.Cream)) {
            AsyncImage(
                model = uri,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().padding(2.dp),
            )
            Text(
                label.uppercase(),
                style = Px.Caps.copy(color = Px.Cream, fontSize = 9.sp, lineHeight = 11.sp),
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).background(ShotDark).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        // La X sporge dall'angolo; l'area toccabile è più grande del riquadro visibile (24 dp).
        Box(
            Modifier.align(Alignment.TopEnd).offset(14.dp, (-14).dp).size(32.dp)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.scan_remove_photo), onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(24.dp).pixelFrame(ShotDark, border = Px.Cream), contentAlignment = Alignment.Center) {
                PixelIcon(PxIcon.Close, stringResource(R.string.scan_remove_photo), size = 12.dp, tint = Px.Cream)
            }
        }
    }
}

@Composable
private fun ReviewStep(state: ScanUiState, viewModel: ScanViewModel, modifier: Modifier) {
    Column(
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            state.shots.forEach { uri ->
                AsyncImage(
                    model = uri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).pixelFrame(Px.Sand).padding(2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.scan_retake).uppercase(),
                style = Px.Caps.copy(color = Px.Bordeaux),
                modifier = Modifier.clickable(role = Role.Button, onClick = viewModel::retake).heightIn(min = 44.dp).padding(horizontal = 4.dp).wrapContentHeight(Alignment.CenterVertically),
            )
        }

        if (state.source == RecognitionResult.Source.AI) {
            InfoCard(PxIcon.Sparkle, stringResource(R.string.scan_ai_used))
        } else if (state.lowConfidence) {
            InfoCard(
                PxIcon.Alert,
                stringResource(if (state.aiAvailable) R.string.scan_low_confidence else R.string.scan_low_confidence_no_ai),
            )
        }

        if (state.matches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.scan_matches), style = Px.Section)
                PixelCard(contentPadding = PaddingValues(0.dp), verticalArrangement = Arrangement.Top) {
                    state.matches.forEach { w ->
                        MatchRow(w, selected = state.selectedMatchId == w.id) { viewModel.selectMatch(w.id) }
                        DottedDivider()
                    }
                    MatchRow(null, selected = state.selectedMatchId == null) { viewModel.selectMatch(null) }
                }
            }
        }

        val match = state.selectedMatch
        if (match != null) {
            Text(stringResource(R.string.scan_add_to, match.name.ifBlank { match.producer }), style = Px.Body)
            PixelTextField(
                value = state.year,
                onValueChange = viewModel::onYearChange,
                label = stringResource(R.string.wine_first_vintage),
                isError = state.showErrors && !state.yearValid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            if (state.aiAvailable) AiValidation(state, viewModel)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.scan_rd_wine_section), style = Px.Section)
                WineForm(
                    draft = state.draft,
                    onChange = viewModel::updateDraft,
                    showErrors = state.showErrors,
                    year = state.year,
                    yearValid = state.yearValid,
                    onYearChange = viewModel::onYearChange,
                    onSwapProducerName = viewModel::swapProducerName,
                )
            }
            RecognizedTexts(state, viewModel)
        }
    }
}

@Composable
private fun MatchRow(wine: WineEntity?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PixelRadio(selected, onClick = null)
        if (wine == null) {
            Text(stringResource(R.string.scan_new_wine), style = Px.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
        } else {
            Column {
                Text(wine.name.ifBlank { wine.producer }, style = Px.ItemTitle.copy(fontSize = 17.sp))
                val sub = listOf(wine.producer.takeIf { wine.name.isNotBlank() }.orEmpty(), wine.denomination)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = Px.Secondary)
            }
        }
    }
}

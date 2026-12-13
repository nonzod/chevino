package app.chevino.ui.scan

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import app.chevino.ui.common.dashedFrame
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
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.Wine
import app.chevino.core.model.WineId
import app.chevino.ui.common.CollectEvents
import app.chevino.ui.common.KeepScreenOn
import app.chevino.core.recognition.RecognitionResult
import app.chevino.ui.common.CameraHint
import app.chevino.ui.common.CameraPreview
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.InfoCard
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppButtonStyle
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppRadio
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.SegmentedProgress
import app.chevino.ui.common.ShrinkText
import app.chevino.ui.common.ViewfinderCorners
import app.chevino.ui.common.WithCameraPermission
import app.chevino.ui.common.texture
import app.chevino.ui.common.frame
import app.chevino.ui.theme.Tokens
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
private val ShutterSize = 76.dp
/** Misura di [AppIconButton] (44 dp, senza ombra). */
private val GalleryButtonSize = 44.dp

@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onManual: () -> Unit,
    onSaved: (WineId) -> Unit,
    viewModel: ScanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEvents(viewModel.saved, onSaved)
    // Lettura dell'etichetta e verifica dell'AI: lo schermo resta acceso finché lavorano.
    KeepScreenOn(state.step == ScanStep.Analyzing || state.validation is Validation.Running)

    Scaffold(
        containerColor = if (state.step == ScanStep.Capture) Tokens.Night else Tokens.Background,
        topBar = {
            AppTopBar(
                title = stringResource(if (state.step == ScanStep.Review) R.string.scan_review_title else R.string.scan_title),
                onBack = onBack,
                dark = state.step == ScanStep.Capture,
                backDescription = stringResource(R.string.back),
                actions = {
                    when (state.step) {
                        // Al più metà dello spazio accanto al titolo: con caratteri grandi va su due righe
                        // e rimpicciolisce invece di schiacciare il titolo.
                        ScanStep.Capture -> ShrinkText(
                            Tokens.label(stringResource(R.string.scan_manual)),
                            style = Tokens.Caps.copy(color = Tokens.AccentOnDark, textAlign = TextAlign.End),
                            maxLines = 2,
                            minFontSize = 8.sp,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clickable(role = Role.Button, onClick = onManual)
                                .heightIn(min = 44.dp)
                                .padding(horizontal = 4.dp)
                                .wrapContentHeight(Alignment.CenterVertically),
                        )
                        ScanStep.Review -> AppButton(
                            stringResource(R.string.save), onClick = viewModel::save,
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
private fun AnalyzingStep(state: ScanUiState, actions: ScanActions, modifier: Modifier) {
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
                    .frame(Tokens.PrimaryDark, shadow = 6.dp)
                    .texture(Tokens.AccentOnDark.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) {
                GlyphIcon(Glyph.Glass, null, size = 96.dp, tint = Tokens.AccentOnDark)
                GlyphIcon(Glyph.Sparkle, null, Modifier.align(Alignment.TopEnd).padding(14.dp), tint = Tokens.OnDark)
            }
            SegmentedProgress(total = 8, filled = filled, modifier = Modifier.width(240.dp))
            Text(
                stringResource(R.string.scan_analyzing),
                style = Tokens.Section.copy(fontSize = 24.sp, lineHeight = 29.sp, textAlign = TextAlign.Center),
            )
            if (state.aiMayRun) {
                Text(
                    stringResource(R.string.scan_ai_wait),
                    style = Tokens.Body.copy(fontSize = 15.sp, lineHeight = 22.sp, color = Tokens.Muted, textAlign = TextAlign.Center),
                )
                AppButton(stringResource(R.string.cancel), onClick = actions::cancelAnalysis, style = AppButtonStyle.Ghost)
            }
        }
    }
}

@Composable
private fun CaptureStep(state: ScanUiState, actions: ScanActions, modifier: Modifier) {
    val context = LocalContext.current
    val imageCapture = remember {
        ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ScanViewModel.MAX_SHOTS)) { uris ->
        uris.forEach(actions::addShot)
    }
    val canShoot = state.shots.size < ScanViewModel.MAX_SHOTS

    WithCameraPermission(modifier) {
        Box(modifier.fillMaxSize()) {
            CameraPreview(Modifier.fillMaxSize(), imageCapture = imageCapture)
            Column(Modifier.fillMaxSize()) {
                // Il pannello coi comandi ha la precedenza: suggerimento e mirino prendono solo l'altezza
                // che avanza (su schermi minuscoli con caratteri enormi il suggerimento viene tagliato).
                Column(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    CameraHint(
                        stringResource(if (state.interrupted) R.string.scan_interrupted else R.string.scan_hint),
                        Modifier.align(Alignment.CenterHorizontally).padding(start = 24.dp, end = 24.dp, top = 16.dp),
                    )
                    // Il mirino occupa lo spazio libero fra suggerimento e pannello, senza finirci sotto:
                    // con schermi bassi o caratteri ingranditi si rimpicciolisce mantenendo le proporzioni.
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        // Se lo spazio è troppo poco gli angoli si accavallerebbero: meglio non disegnarli.
                        if (maxHeight >= 120.dp) {
                            ViewfinderCorners(
                                Modifier.widthIn(max = 260.dp).heightIn(max = 340.dp).aspectRatio(230f / 300f),
                            )
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().background(ShotDark.copy(alpha = 0.85f))) {
                    Box(Modifier.fillMaxWidth().height(2.dp).background(Tokens.Accent))
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        // Miniature e contatore: 64 dp, meno se la riga è stretta (la X sporge di 14 dp a destra).
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val slots = state.shots.size + 1
                            val thumb = minOf(64.dp, (maxWidth - 10.dp * (slots - 1) - 14.dp) / slots)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                state.shots.forEachIndexed { i, uri -> ShotThumb(uri, i, thumb, onRemove = { actions.removeShot(i) }) }
                                Box(
                                    Modifier.size(thumb).dashedFrame(Tokens.OnDark.copy(alpha = 0.4f), dash = 6.dp, gap = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    ShrinkText(
                                        "${state.shots.size} / ${ScanViewModel.MAX_SHOTS}",
                                        style = Tokens.Caps.copy(color = Tokens.OnDark.copy(alpha = 0.7f), fontSize = 10.sp),
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                        minFontSize = 6.sp,
                                    )
                                }
                            }
                        }
                        CaptureControls(
                            canShoot = canShoot,
                            canRead = state.shots.isNotEmpty(),
                            onGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            onShoot = {
                                val file = actions.newShotFile()
                                imageCapture.takePicture(
                                    ImageCapture.OutputFileOptions.Builder(file).build(),
                                    ContextCompat.getMainExecutor(context),
                                    object : ImageCapture.OnImageSavedCallback {
                                        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                                            actions.addShot(Uri.fromFile(file))
                                        }
                                        override fun onError(exception: ImageCaptureException) {
                                            file.delete()
                                        }
                                    },
                                )
                            },
                            onRead = actions::analyze,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Galleria, scatto e "Leggi l'etichetta". Galleria e scatto hanno misure fisse; il pulsante prende il
 * resto della riga e va a capo o rimpicciolisce il testo invece di finire sotto lo scatto. Se nemmeno
 * così ci sta (schermo stretto e caratteri molto grandi) scende su una riga sua, a tutta larghezza.
 */
@Composable
private fun CaptureControls(
    canShoot: Boolean,
    canRead: Boolean,
    onGallery: () -> Unit,
    onShoot: () -> Unit,
    onRead: () -> Unit,
) {
    val readLabel = stringResource(R.string.scan_done)
    val readButton = @Composable { m: Modifier ->
        AppButton(readLabel, onClick = onRead, modifier = m, style = AppButtonStyle.Gold, enabled = canRead, shadow = 0.dp)
    }
    val measurer = rememberTextMeasurer()
    val buttonStyle = Tokens.Button
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stacked = remember(readLabel, buttonStyle, maxWidth, density) {
            // La parola più lunga deve entrare (anche ridotta un po') accanto a galleria e scatto.
            val widestWord = Tokens.label(readLabel).split(' ').maxOf { measurer.measure(it, buttonStyle).size.width }
            val room = maxWidth - GalleryButtonSize - ShutterSize - 24.dp - 32.dp
            with(density) { widestWord.toDp() } * 0.85f > room
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIconButton(
                    Glyph.Gallery, stringResource(R.string.photo_gallery), onClick = onGallery,
                    background = Tokens.NightRaised, tint = Tokens.OnDark, border = Tokens.AccentOnDark, shadow = 0.dp,
                )
                Spacer(Modifier.weight(1f))
                // Pulsante di scatto: ottagono a gradini (pixel) o cerchio, chiaro dentro oro
                val shotShape = if (Tokens.shapes.blocky) StepShape else CircleShape
                Box(
                    Modifier
                        .size(ShutterSize)
                        .clip(shotShape)
                        .background(if (canShoot) Tokens.AccentOnDark else Tokens.AccentOnDark.copy(alpha = 0.4f))
                        .clickable(enabled = canShoot, role = Role.Button, onClickLabel = stringResource(R.string.scan_shoot), onClick = onShoot),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(60.dp).clip(shotShape).background(Tokens.Background))
                }
                Spacer(Modifier.weight(1f))
                // Da solo, a destra resta un vuoto grande quanto la galleria: lo scatto sta al centro.
                if (stacked) Spacer(Modifier.width(GalleryButtonSize)) else readButton(Modifier)
            }
            if (stacked) readButton(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ShotThumb(uri: Uri, index: Int, size: Dp, onRemove: () -> Unit) {
    val label = stringResource(if (index == 0) R.string.scan_front else R.string.scan_back)
    Box(Modifier.size(size)) {
        Box(Modifier.fillMaxSize().frame(Tokens.Primary, border = Tokens.OnDark)) {
            AsyncImage(
                model = uri,
                contentDescription = label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().padding(2.dp),
            )
            ShrinkText(
                Tokens.label(label),
                style = Tokens.Caps.copy(color = Tokens.OnDark, fontSize = 9.sp, lineHeight = 11.sp),
                minFontSize = 6.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 2.dp, end = 2.dp, bottom = 4.dp).background(ShotDark, RoundedCornerShape(Tokens.shapes.smallCorner / 2)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        // La X sporge dall'angolo; l'area toccabile è più grande del riquadro visibile (24 dp).
        Box(
            Modifier.align(Alignment.TopEnd).offset(14.dp, (-14).dp).size(32.dp)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.scan_remove_photo), onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(24.dp).frame(ShotDark, border = Tokens.OnDark), contentAlignment = Alignment.Center) {
                GlyphIcon(Glyph.Close, stringResource(R.string.scan_remove_photo), size = 12.dp, tint = Tokens.OnDark)
            }
        }
    }
}

@Composable
private fun ReviewStep(state: ScanUiState, actions: ScanActions, modifier: Modifier) {
    Column(
        modifier.imePadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            state.shots.forEach { uri ->
                AsyncImage(
                    model = uri, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).frame(Tokens.SurfaceAlt).padding(2.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                Tokens.label(stringResource(R.string.scan_retake)),
                style = Tokens.Caps.copy(color = Tokens.Primary),
                modifier = Modifier.clickable(role = Role.Button, onClick = actions::retake).heightIn(min = 44.dp).padding(horizontal = 4.dp).wrapContentHeight(Alignment.CenterVertically),
            )
        }

        if (state.source == RecognitionResult.Source.AI) {
            InfoCard(Glyph.Sparkle, stringResource(R.string.scan_ai_used))
        } else if (state.lowConfidence) {
            InfoCard(
                Glyph.Alert,
                stringResource(if (state.aiAvailable) R.string.scan_low_confidence else R.string.scan_low_confidence_no_ai),
            )
        }

        if (state.matches.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.scan_matches), style = Tokens.Section)
                AppCard(contentPadding = PaddingValues(0.dp), verticalArrangement = Arrangement.Top) {
                    state.matches.forEach { w ->
                        MatchRow(w, selected = state.selectedMatchId == w.id) { actions.selectMatch(w.id) }
                        AppDivider()
                    }
                    MatchRow(null, selected = state.selectedMatchId == null) { actions.selectMatch(null) }
                }
            }
        }

        val match = state.selectedMatch
        if (match != null) {
            Text(stringResource(R.string.scan_add_to, match.name.ifBlank { match.producer }), style = Tokens.Body)
            AppTextField(
                value = state.year,
                onValueChange = actions::onYearChange,
                label = stringResource(R.string.wine_first_vintage),
                isError = state.showErrors && !state.yearValid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            if (state.aiAvailable) AiValidation(state, actions)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.scan_rd_wine_section), style = Tokens.Section)
                WineForm(
                    draft = state.draft,
                    onChange = actions::updateDraft,
                    showErrors = state.showErrors,
                    year = state.year,
                    yearValid = state.yearValid,
                    onYearChange = actions::onYearChange,
                    onSwapProducerName = actions::swapProducerName,
                )
            }
            RecognizedTexts(state, actions)
        }
    }
}

@Composable
private fun MatchRow(wine: Wine?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AppRadio(selected, onClick = null)
        if (wine == null) {
            Text(stringResource(R.string.scan_new_wine), style = Tokens.Body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
        } else {
            Column {
                Text(wine.name.ifBlank { wine.producer }, style = Tokens.ItemTitle.copy(fontSize = 17.sp))
                val sub = listOf(wine.producer.takeIf { wine.name.isNotBlank() }.orEmpty(), wine.denomination)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (sub.isNotEmpty()) Text(sub, style = Tokens.Secondary)
            }
        }
    }
}

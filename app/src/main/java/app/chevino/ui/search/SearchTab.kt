package app.chevino.ui.search

import app.chevino.ui.common.dashedFrame
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.common.Images
import app.chevino.core.domain.SearchHit
import app.chevino.core.model.WineId
import app.chevino.ui.common.mediumDate
import app.chevino.ui.common.CameraHint
import app.chevino.ui.common.CameraPreview
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.ViewfinderCorners
import app.chevino.ui.common.WithCameraPermission
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Tokens
import java.util.concurrent.Executors

@Composable
fun SearchTab(
    onOpenWine: (WineId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val indexSize by viewModel.indexSize.collectAsStateWithLifecycle()
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::analyzeImage)
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val analysis = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(android.util.Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                    )
                    .build(),
            )
            .build()
            .also { a ->
                a.setAnalyzer(executor) { proxy ->
                    try {
                        if (viewModel.wantsFrame()) {
                            viewModel.analyzeFrame(Images.rotate(proxy.toBitmap(), proxy.imageInfo.rotationDegrees))
                        }
                    } finally {
                        proxy.close()
                    }
                }
            }
    }

    DisposableEffect(analysis) {
        onDispose {
            analysis.clearAnalyzer()
            executor.shutdown()
        }
    }

    WithCameraPermission(modifier) {
        Box(modifier.fillMaxSize().clipToBounds().background(Tokens.Night)) {
            CameraPreview(Modifier.fillMaxSize(), imageAnalysis = analysis)

            Row(
                Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppIconButton(
                    Glyph.Gallery,
                    stringResource(R.string.search_from_gallery),
                    onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                )
                AppIconButton(
                    if (state.paused) Glyph.Play else Glyph.Pause,
                    stringResource(if (state.paused) R.string.search_resume else R.string.search_pause),
                    onClick = viewModel::togglePause,
                )
            }

            // Il mirino sta nello spazio sopra suggerimento o risultati e si rimpicciolisce (o sparisce)
            // quando quelli crescono: su schermi bassi o con caratteri grandi non ci finisce sotto.
            Column(Modifier.fillMaxSize()) {
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 8.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    if (maxHeight >= 100.dp) {
                        ViewfinderCorners(Modifier.widthIn(max = 250.dp).heightIn(max = 210.dp).aspectRatio(250f / 210f))
                    }
                }
                Column(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 8.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when {
                        indexSize == 0 -> CameraHint(stringResource(R.string.search_db_empty), Modifier.align(Alignment.CenterHorizontally))
                        state.hits.isEmpty() -> CameraHint(
                            stringResource(if (state.searched) R.string.search_no_match else R.string.search_live_hint),
                            Modifier.align(Alignment.CenterHorizontally),
                        )
                        else -> Column(
                            Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.hits.forEachIndexed { i, hit -> HitCard(hit, expanded = i == 0, onClick = { onOpenWine(hit.summary.wine.id) }) }
                        }
                    }
                }
            }
        }
    }
}

/** Riga stelline + numero di bevute (o "Mai bevuto"). */
@Composable
private fun RatingLine(hit: SearchHit) {
    val avg = hit.summary.average
    if (avg != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RatingStars(avg, size = 12.dp, showNumber = false)
            CapsText("· " + pluralStringResource(R.plurals.tastings_count, hit.summary.tastingCount, hit.summary.tastingCount))
        }
    } else {
        CapsText(stringResource(R.string.no_tastings))
    }
}

@Composable
private fun HitCard(hit: SearchHit, expanded: Boolean, onClick: () -> Unit) {
    val w = hit.summary.wine
    val sub = listOf(w.producer.takeIf { w.name.isNotBlank() }.orEmpty(), w.denomination).filter { it.isNotBlank() }.joinToString(" · ")
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        shadow = if (expanded) 4.dp else 3.dp,
        shadowColor = if (expanded) Tokens.Accent else Tokens.Ink,
        contentPadding = if (expanded) PaddingValues(14.dp) else PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PhotoThumb(hit.summary.cover, size = if (expanded) 64.dp else 44.dp, color = w.color)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (expanded) CapsText(stringResource(R.string.home_found), color = Tokens.AccentText)
                Text(
                    w.name.ifBlank { w.producer },
                    style = if (expanded) Tokens.Section else Tokens.ItemTitle.copy(fontSize = 17.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sub.isNotEmpty()) Text(sub, style = Tokens.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                RatingLine(hit)
                if (!expanded && hit.bottles > 0) BottlesBox(hit.bottles)
            }
        }
        if (expanded && hit.bottles > 0) BottlesBox(hit.bottles, Modifier.fillMaxWidth())
        if (expanded && hit.latestTastings.isNotEmpty()) {
            AppDivider()
            hit.latestTastings.forEach { t ->
                val date = mediumDate(t.tasting.date)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RatingStars(t.tasting.rating.halves.toDouble(), size = 12.dp, showNumber = false)
                        CapsText(
                            "${t.authorName ?: stringResource(R.string.author_unknown)} · ${yearLabel(t.year)} · $date",
                            maxLines = 1,
                        )
                    }
                    if (t.tasting.review.isNotBlank()) {
                        Text(t.tasting.review, style = Tokens.Review.copy(fontSize = 14.sp, lineHeight = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Riquadro tratteggiato bordeaux "N bottiglie in cantina". */
@Composable
private fun BottlesBox(bottles: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .dashedFrame(Tokens.Primary, dash = 2.dp, gap = 2.dp, background = Tokens.Background)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlyphIcon(Glyph.Bottle, null, size = 12.dp, tint = Tokens.Primary)
        CapsText(
            stringResource(R.string.search_bottles_in_cellar, pluralStringResource(R.plurals.bottles, bottles, bottles)),
            color = Tokens.Primary,
        )
    }
}

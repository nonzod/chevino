package app.chevino.ui.search

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import app.chevino.core.data.search.SearchHit
import app.chevino.ui.common.CameraHint
import app.chevino.ui.common.CameraPreview
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.DottedDivider
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelIconButton
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.ViewfinderCorners
import app.chevino.ui.common.WithCameraPermission
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Px
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.Executors

@Composable
fun SearchTab(
    onOpenWine: (String) -> Unit,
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
                            viewModel.analyzeFrame(SearchViewModel.rotate(proxy.toBitmap(), proxy.imageInfo.rotationDegrees))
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
        Box(modifier.fillMaxSize().background(Px.Night)) {
            CameraPreview(Modifier.fillMaxSize(), imageAnalysis = analysis)
            ViewfinderCorners(Modifier.align(Alignment.TopCenter).padding(top = 40.dp).size(250.dp, 210.dp))

            Row(
                Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PixelIconButton(
                    PxIcon.Gallery,
                    stringResource(R.string.search_from_gallery),
                    onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                )
                PixelIconButton(
                    if (state.paused) PxIcon.Play else PxIcon.Pause,
                    stringResource(if (state.paused) R.string.search_resume else R.string.search_pause),
                    onClick = viewModel::togglePause,
                )
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 12.dp, end = 8.dp, bottom = 8.dp, top = 12.dp),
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

/** Riga stelline + numero di bevute (o "Mai bevuto"). */
@Composable
private fun RatingLine(hit: SearchHit) {
    val avg = hit.summary.avgHalves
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
    PixelCard(
        modifier = Modifier.fillMaxWidth(),
        shadow = if (expanded) 4.dp else 3.dp,
        shadowColor = if (expanded) Px.Gold else Px.Ink,
        contentPadding = if (expanded) PaddingValues(14.dp) else PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        onClick = onClick,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PhotoThumb(hit.summary.coverSha, size = if (expanded) 64.dp else 44.dp, type = w.type)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (expanded) CapsText(stringResource(R.string.home_found), color = Px.GoldText)
                Text(
                    w.name.ifBlank { w.producer },
                    style = if (expanded) Px.Section else Px.ItemTitle.copy(fontSize = 17.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (sub.isNotEmpty()) Text(sub, style = Px.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                RatingLine(hit)
                if (!expanded && hit.bottles > 0) BottlesBox(hit.bottles)
            }
        }
        if (expanded && hit.bottles > 0) BottlesBox(hit.bottles, Modifier.fillMaxWidth())
        if (expanded && hit.latestTastings.isNotEmpty()) {
            DottedDivider()
            hit.latestTastings.forEach { t ->
                val date = LocalDate.ofEpochDay(t.tasting.date).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RatingStars(t.tasting.ratingHalves.toDouble(), size = 12.dp, showNumber = false)
                        CapsText(
                            "${t.authorName ?: stringResource(R.string.author_unknown)} · ${yearLabel(t.vintageYear)} · $date",
                            maxLines = 1,
                        )
                    }
                    if (t.tasting.review.isNotBlank()) {
                        Text(t.tasting.review, style = Px.Review.copy(fontSize = 14.sp, lineHeight = 19.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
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
            .background(Px.Cream)
            .drawBehind {
                val w = 2.dp.toPx()
                drawRect(
                    Px.Bordeaux,
                    topLeft = Offset(w / 2, w / 2),
                    size = Size(size.width - w, size.height - w),
                    style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(w, w))),
                )
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PixelIcon(PxIcon.Bottle, null, size = 12.dp, tint = Px.Bordeaux)
        CapsText(
            stringResource(R.string.search_bottles_in_cellar, pluralStringResource(R.plurals.bottles, bottles, bottles)),
            color = Px.Bordeaux,
        )
    }
}

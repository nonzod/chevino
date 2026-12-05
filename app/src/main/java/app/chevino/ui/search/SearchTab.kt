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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.search.SearchHit
import app.chevino.ui.common.CameraPreview
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.WithCameraPermission
import app.chevino.ui.common.yearLabel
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
        Box(modifier.fillMaxSize()) {
            CameraPreview(Modifier.fillMaxSize(), imageAnalysis = analysis)

            Row(
                Modifier.align(Alignment.TopEnd).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalIconButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Outlined.PhotoLibrary, stringResource(R.string.search_from_gallery))
                }
                FilledTonalIconButton(onClick = viewModel::togglePause) {
                    Icon(
                        if (state.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                        stringResource(if (state.paused) R.string.search_resume else R.string.search_pause),
                    )
                }
            }

            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    indexSize == 0 -> Hint(stringResource(R.string.search_db_empty))
                    state.hits.isEmpty() -> Hint(
                        stringResource(if (state.searched) R.string.search_no_match else R.string.search_live_hint),
                    )
                    else -> Column(
                        Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.hits.forEachIndexed { i, hit -> HitCard(hit, expanded = i == 0, onClick = { onOpenWine(hit.summary.wine.id) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        color = Color.White,
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun HitCard(hit: SearchHit, expanded: Boolean, onClick: () -> Unit) {
    val w = hit.summary.wine
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PhotoThumb(hit.summary.coverSha, size = if (expanded) 64.dp else 44.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(w.name.ifBlank { w.producer }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val sub = listOf(w.producer.takeIf { w.name.isNotBlank() }.orEmpty(), w.denomination).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val avg = hit.summary.avgHalves
                        if (avg != null) {
                            RatingStars(avg, size = 14.dp)
                            Text(
                                "  ·  " + pluralStringResource(R.plurals.tastings_count, hit.summary.tastingCount, hit.summary.tastingCount),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        } else {
                            Text(stringResource(R.string.no_tastings), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (hit.bottles > 0) {
                        Text(
                            stringResource(R.string.search_bottles_in_cellar, pluralStringResource(R.plurals.bottles, hit.bottles, hit.bottles)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (expanded && hit.latestTastings.isNotEmpty()) {
                HorizontalDivider()
                hit.latestTastings.forEach { t ->
                    val date = LocalDate.ofEpochDay(t.tasting.date).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RatingStars(t.tasting.ratingHalves.toDouble(), size = 12.dp)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "${t.authorName ?: stringResource(R.string.author_unknown)} · ${yearLabel(t.vintageYear)} · $date",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (t.tasting.review.isNotBlank()) {
                        Text(t.tasting.review, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

package app.chevino.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.stats.DescriptorCount
import app.chevino.core.data.stats.Stats
import app.chevino.core.model.WineType
import app.chevino.ui.common.formatStars
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.wineTypeLabel
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(onBack: () -> Unit, onOpenWine: (String) -> Unit, viewModel: StatsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        val stats = state.stats
        if (stats == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!state.onlyMine, { viewModel.setOnlyMine(false) }, SegmentedButtonDefaults.itemShape(0, 2)) {
                    Text(stringResource(R.string.stats_everyone))
                }
                SegmentedButton(state.onlyMine, { viewModel.setOnlyMine(true) }, SegmentedButtonDefaults.itemShape(1, 2)) {
                    Text(stringResource(R.string.stats_mine))
                }
            }
            if (stats.isEmpty) {
                Text(stringResource(R.string.stats_empty), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
                return@Column
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile(stringResource(R.string.stats_wines), stats.wines.toString(), Modifier.weight(1f))
                Tile(stringResource(R.string.stats_tastings), stats.tastings.toString(), Modifier.weight(1f))
                Tile(stringResource(R.string.stats_avg), stats.avgHalves?.let { "${formatStars(it / 2)} ★" } ?: "–", Modifier.weight(1f))
            }
            Section(stringResource(R.string.stats_per_month)) { MonthBars(stats) }
            Section(stringResource(R.string.stats_ratings)) { RatingBars(stats) }
            if (stats.topWines.isNotEmpty()) Section(stringResource(R.string.stats_top_wines)) {
                stats.topWines.forEachIndexed { i, t ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenWine(t.wine.id) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${i + 1}.", Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(t.wine.name.ifBlank { t.wine.producer }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            if (t.wine.name.isNotBlank()) Text(t.wine.producer, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                        Text("${formatStars(t.avgHalves / 2)} ★", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (stats.byType.isNotEmpty()) Section(stringResource(R.string.stats_by_type)) { TypeBars(stats.byType) }
            if (stats.topOdors.isNotEmpty()) Section(stringResource(R.string.stats_odors)) { DescriptorBars(stats.topOdors) }
            if (stats.topFlavors.isNotEmpty()) Section(stringResource(R.string.stats_flavors)) { DescriptorBars(stats.topFlavors) }
            if (!state.onlyMine && stats.authors.size > 1) Section(stringResource(R.string.stats_authors)) {
                val max = stats.authors.maxOf { it.tastings }
                for (a in stats.authors) {
                    HBar(
                        label = a.user?.displayName ?: stringResource(R.string.author_unknown),
                        value = a.tastings, max = max,
                        trailing = "${a.tastings} · ${formatStars(a.avgHalves / 2)} ★",
                    )
                }
            }
            if (stats.bottles > 0) Section(stringResource(R.string.stats_cellar, stats.bottles)) {
                TypeBars(stats.bottlesByType)
                if (stats.bottlesByRegion.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    val max = stats.bottlesByRegion.maxOf { it.second }
                    for ((region, n) in stats.bottlesByRegion) {
                        HBar(region.ifBlank { stringResource(R.string.stats_unknown_region) }, n, max)
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Card(modifier) {
        Column(Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

/** Colonne verticali con etichette sotto. */
@Composable
private fun Columns(values: List<Int>, labels: List<String>) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    val bar = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (v > 0) v.toString() else "", style = MaterialTheme.typography.labelSmall)
                Canvas(Modifier.fillMaxWidth().height(96.dp)) {
                    val w = size.width * 0.7f
                    val x = (size.width - w) / 2
                    drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(4f))
                    val h = size.height * v / max
                    if (h > 0) drawRoundRect(bar, Offset(x, size.height - h), Size(w, h), CornerRadius(4f))
                }
                Text(labels[i], style = MaterialTheme.typography.labelSmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MonthBars(stats: Stats) {
    val locale = Locale.getDefault()
    Columns(
        stats.perMonth.map { it.count },
        stats.perMonth.map { it.month.month.getDisplayName(TextStyle.NARROW_STANDALONE, locale) },
    )
}

@Composable
private fun RatingBars(stats: Stats) {
    Columns(stats.ratingDistribution, (2..10).map { formatStars(it / 2.0) })
}

@Composable
private fun TypeBars(counts: Map<WineType?, Int>) {
    val max = counts.values.maxOrNull() ?: return
    for ((type, n) in counts.entries.sortedByDescending { it.value }) {
        HBar(type?.let { wineTypeLabel(it) } ?: stringResource(R.string.stats_unknown_type), n, max)
    }
}

@Composable
private fun DescriptorBars(items: List<DescriptorCount>) {
    val italian = isItalian()
    val max = items.maxOf { it.count }
    for (d in items) HBar(if (italian) d.descriptor.labelIt else d.descriptor.labelEn, d.count, max)
}

@Composable
private fun HBar(label: String, value: Int, max: Int, trailing: String = value.toString()) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trailing, style = MaterialTheme.typography.bodyMedium)
        }
        LinearProgressIndicator(
            progress = { value.toFloat() / max.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            drawStopIndicator = {},
            gapSize = 0.dp,
        )
    }
}

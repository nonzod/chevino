package app.chevino.ui.stats

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.selection.selectable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.stats.DescriptorCount
import app.chevino.core.data.stats.Stats
import app.chevino.core.model.WineColor
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.formatStars
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.LoadingDots
import app.chevino.ui.common.frame
import app.chevino.ui.common.wineColorLabel
import app.chevino.ui.theme.Tokens
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun StatsScreen(onBack: () -> Unit, onOpenWine: (String) -> Unit, viewModel: StatsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = Tokens.Background,
        topBar = { AppTopBar(stringResource(R.string.stats_title), onBack, backDescription = stringResource(R.string.back)) },
    ) { padding ->
        val stats = state.stats
        if (stats == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { LoadingDots() }
            return@Scaffold
        }
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 12.dp, top = 18.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp).frame(Tokens.Surface, border = Color.Transparent, shadow = 3.dp)) {
                Segment(stringResource(R.string.stats_everyone), !state.onlyMine, { viewModel.setOnlyMine(false) }, Modifier.weight(1f))
                Segment(stringResource(R.string.stats_mine), state.onlyMine, { viewModel.setOnlyMine(true) }, Modifier.weight(1f))
            }
            if (stats.isEmpty) {
                Text(stringResource(R.string.stats_empty), style = Tokens.Body, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(32.dp))
                return@Column
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile(stringResource(R.string.stats_wines), stats.wines.toString(), Modifier.weight(1f))
                Tile(stringResource(R.string.stats_tastings), stats.tastings.toString(), Modifier.weight(1f))
                Tile(
                    stringResource(R.string.stats_avg),
                    stats.avgHalves?.let { "${formatStars(it / 2)}\u2605" } ?: "\u2013",
                    Modifier.weight(1f),
                    dark = true,
                )
            }
            Section(stringResource(R.string.stats_per_month)) { MonthBars(stats) }
            Section(stringResource(R.string.stats_ratings)) { RatingBars(stats) }
            if (stats.topWines.isNotEmpty()) Section(stringResource(R.string.stats_top_wines)) {
                stats.topWines.forEachIndexed { i, t ->
                    if (i > 0) AppDivider()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onOpenWine(t.wine.id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val medal = when (i) { 0 -> Tokens.AccentOnDark; 1 -> Tokens.Track; 2 -> Tokens.Bronze; else -> Tokens.SurfaceAlt }
                        Box(Modifier.size(32.dp).frame(medal), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = Tokens.ItemTitle.copy(fontSize = 16.sp, lineHeight = 18.sp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(t.wine.name.ifBlank { t.wine.producer }, style = Tokens.ItemTitle.copy(fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.wine.name.isNotBlank()) Text(t.wine.producer, style = Tokens.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${formatStars(t.avgHalves / 2)} \u2605", style = Tokens.ItemTitle.copy(fontSize = 18.sp, color = Tokens.Primary))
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
                        trailing = "${a.tastings} \u00b7 ${formatStars(a.avgHalves / 2)} \u2605",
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

/** Segmento del selettore Tutti / Solo le mie. */
@Composable
private fun Segment(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Box(
        modifier.heightIn(min = 48.dp)
            .frame(if (selected) Tokens.Primary else Tokens.Surface)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CapsText(text, color = if (selected) Tokens.OnPrimary else Tokens.Ink, style = Tokens.Button)
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier, dark: Boolean = false) {
    AppCard(
        modifier, background = if (dark) Tokens.PrimaryDark else Tokens.Surface,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = Tokens.Number.copy(color = if (dark) Tokens.AccentOnDark else Tokens.Ink), maxLines = 1)
            CapsText(label, color = if (dark) Tokens.OnDarkMuted else Tokens.Muted, style = Tokens.Caps.copy(fontSize = 10.sp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Text(title, style = Tokens.Section.copy(fontSize = 19.sp), modifier = Modifier.padding(bottom = 4.dp))
        content()
    }
}

/** Istogramma a colonne: bordo, binario chiaro quando vuota; nel tema Pixel un riflesso oro in alto. */
@Composable
private fun Columns(values: List<Int>, labels: List<String>, height: androidx.compose.ui.unit.Dp) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                CapsText(if (v > 0) v.toString() else "", color = Tokens.Ink, style = Tokens.Caps.copy(fontSize = 10.sp), maxLines = 1)
                val h = (height * v / max).coerceAtLeast(4.dp)
                Box(Modifier.fillMaxWidth().height(h).frame(if (v > 0) Tokens.Primary else Tokens.SurfaceAlt)) {
                    if (v > 0 && Tokens.shapes.blocky) Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp).padding(top = 2.dp).height(4.dp).background(Tokens.AccentOnDark.copy(alpha = 0.45f)))
                }
                CapsText(labels[i], style = Tokens.Caps.copy(fontSize = 10.sp), maxLines = 1)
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
        90.dp,
    )
}

@Composable
private fun RatingBars(stats: Stats) {
    Columns(stats.ratingDistribution, (2..10).map { formatStars(it / 2.0) }, 80.dp)
}

@Composable
private fun TypeBars(counts: Map<WineColor?, Int>) {
    val max = counts.values.maxOrNull() ?: return
    for ((type, n) in counts.entries.sortedByDescending { it.value }) {
        HBar(type?.let { wineColorLabel(it) } ?: stringResource(R.string.stats_unknown_type), n, max)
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
    Column(Modifier.padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, Modifier.weight(1f), style = Tokens.BodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(trailing, style = Tokens.BodySmall.copy(fontFamily = Tokens.DisplayFont, fontSize = 15.sp))
        }
        val fraction = value.toFloat() / max.coerceAtLeast(1)
        if (!Tokens.shapes.blocky) {
            // Barra continua arrotondata.
            Box(Modifier.fillMaxWidth().height(8.dp).background(Tokens.SurfaceAlt, CircleShape)) {
                if (fraction > 0f) Box(Modifier.fillMaxWidth(fraction).height(8.dp).background(Tokens.Primary, CircleShape))
            }
            return@Column
        }
        // Binario a blocchi da 10 dp separati da 2 dp.
        Canvas(Modifier.fillMaxWidth().height(12.dp).frame(Tokens.Background)) {
            val step = 12.dp.toPx()
            val block = 10.dp.toPx()
            val inset = 2.dp.toPx()
            val w = size.width - 2 * inset
            val filled = w * fraction
            var x = 0f
            while (x < w) {
                val bw = minOf(block, w - x)
                drawRect(if (x < filled) Tokens.Primary else Tokens.SurfaceAlt, Offset(inset + x, inset), Size(bw, size.height - 2 * inset))
                x += step
            }
        }
    }
}

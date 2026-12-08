package app.chevino.ui.cellar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.StockItem
import app.chevino.core.model.WineId
import app.chevino.ui.common.CollectEvents
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.AppChip
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.texture
import app.chevino.ui.common.frame
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Tokens

@Composable
fun CellarTab(
    onOpenWine: (WineId) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CellarViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val takenMessage = stringResource(R.string.slot_taken)
    CollectEvents(viewModel.slotTaken) { android.widget.Toast.makeText(context, takenMessage, android.widget.Toast.LENGTH_SHORT).show() }
    if (state.loading) return

    Column(modifier.fillMaxSize()) {
        if (state.cellars.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    AppChip(
                        text = stringResource(R.string.cellar_all),
                        selected = state.selectedCellarId == null,
                        onClick = { viewModel.select(null) },
                    )
                }
                items(state.cellars, key = { it.id.value }) { c ->
                    AppChip(
                        text = c.name,
                        selected = state.selectedCellarId == c.id,
                        onClick = { viewModel.select(c.id) },
                    )
                }
            }
        }

        if (state.hasRacks) {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppChip(stringResource(R.string.cellar_view_grid), selected = state.showGrid, onClick = { viewModel.setGrid(true) }, small = true)
                AppChip(stringResource(R.string.cellar_view_list), selected = !state.showGrid, onClick = { viewModel.setGrid(false) }, small = true)
            }
        }

        val layout = state.layout
        if (state.showGrid && layout != null) {
            RacksView(
                layout,
                onOpenWine,
                onMove = { vintageId, from, to -> viewModel.moveBottle(layout.cellarId, vintageId, from, to) },
                onPlace = { vintageId, to -> viewModel.placeBottle(layout.cellarId, vintageId, to) },
            )
            return@Column
        }

        if (state.rows.isEmpty()) {
            EmptyCellar()
            return@Column
        }

        TotalPanel(state.totalBottles, cellars = state.rows.map { it.cellarId }.distinct().size, wines = state.rows.map { it.wine.id }.distinct().size)
        val showCellar = state.selectedCellarId == null && state.cellars.size > 1
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(state.rows, key = { it.cellarId.value + it.vintageId.value }) { row ->
                StockRow(row, cellarName = if (showCellar) state.cellarNames[row.cellarId] else null, onClick = { onOpenWine(row.wine.id) })
                AppDivider()
            }
        }
    }
}

/** Riquadro bordeaux scuro con il totale delle bottiglie in grande. */
@Composable
private fun TotalPanel(bottles: Int, cellars: Int, wines: Int) {
    Row(
        Modifier
            .padding(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)
            .fillMaxWidth()
            .frame(Tokens.PrimaryDark, shadow = 4.dp)
            .texture(Tokens.Accent.copy(alpha = 0.3f), step = 6.dp)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(bottles.toString(), style = Tokens.Number.copy(fontSize = 56.sp, lineHeight = 58.sp, color = Tokens.AccentOnDark))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                pluralStringResource(R.plurals.home_bottles_word, bottles),
                style = Tokens.Section.copy(fontSize = 22.sp, color = Tokens.OnDark),
            )
            CapsText(
                stringResource(
                    R.string.home_cellar_summary,
                    pluralStringResource(R.plurals.home_cellars_count, cellars, cellars),
                    pluralStringResource(R.plurals.home_wines_count, wines, wines),
                ),
                color = Tokens.OnDarkMuted,
            )
        }
    }
}

@Composable
private fun StockRow(row: StockItem, cellarName: String?, onClick: () -> Unit) {
    val w = row.wine
    val subtitle = listOfNotNull(
        w.producer.takeIf { w.name.isNotBlank() && it.isNotBlank() },
        cellarName,
    ).joinToString(" · ")
    val year = yearLabel(row.year)
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PhotoThumb(row.cover, size = 56.dp, color = w.color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                buildAnnotatedString {
                    append(w.name.ifBlank { w.producer })
                    withStyle(SpanStyle(color = Tokens.AccentText)) { append(" · $year") }
                },
                style = Tokens.ItemTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) Text(subtitle, style = Tokens.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            Modifier.widthIn(min = 52.dp).heightIn(min = 44.dp).frame(Tokens.Surface).padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("×${row.quantity}", style = Tokens.Number.copy(fontSize = 22.sp, lineHeight = 26.sp))
        }
    }
}

@Composable
private fun EmptyCellar() {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.padding(end = 4.dp, bottom = 4.dp).size(112.dp)
                    .frame(Tokens.PrimaryDark, shadow = 4.dp)
                    .texture(Tokens.AccentOnDark.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Bottle, null, size = 72.dp, tint = Tokens.AccentOnDark) }
            Text(stringResource(R.string.cellar_empty_title), style = Tokens.Section, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.cellar_empty_hint),
                textAlign = TextAlign.Center,
                style = Tokens.Body.copy(color = Tokens.Muted),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

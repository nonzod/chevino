package app.chevino.ui.cellar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Liquor
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.StockRow
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.yearLabel

@Composable
fun CellarTab(
    onOpenWine: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CellarViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.loading) return

    Column(modifier.fillMaxSize()) {
        if (state.cellars.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = state.selectedCellarId == null,
                        onClick = { viewModel.select(null) },
                        label = { Text(stringResource(R.string.cellar_all)) },
                    )
                }
                items(state.cellars, key = { it.id }) { c ->
                    FilterChip(
                        selected = state.selectedCellarId == c.id,
                        onClick = { viewModel.select(c.id) },
                        label = { Text(c.name) },
                    )
                }
            }
        }

        if (state.rows.isEmpty()) {
            EmptyCellar()
            return@Column
        }

        Text(
            pluralStringResource(R.plurals.bottles, state.totalBottles, state.totalBottles),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val showCellar = state.selectedCellarId == null && state.cellars.size > 1
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            items(state.rows, key = { it.cellarId + it.vintageId }) { row ->
                StockItem(row, cellarName = if (showCellar) state.cellarNames[row.cellarId] else null, onClick = { onOpenWine(row.wine.id) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun StockItem(row: StockRow, cellarName: String?, onClick: () -> Unit) {
    val w = row.wine
    val subtitle = listOfNotNull(
        w.producer.takeIf { w.name.isNotBlank() && it.isNotBlank() },
        cellarName,
    ).joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { PhotoThumb(row.coverSha) },
        headlineContent = {
            Text("${w.name.ifBlank { w.producer }} · ${yearLabel(row.year)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        supportingContent = if (subtitle.isNotEmpty()) {
            { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else null,
        trailingContent = {
            Text("× ${row.quantity}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        },
    )
}

@Composable
private fun EmptyCellar() {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Liquor, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.cellar_empty_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.cellar_empty_hint),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

package app.chevino.ui.wines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.WineBar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.WineSummary
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.wineTypeLabel

@Composable
fun WinesTab(
    onOpenWine: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WinesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()

    if (!state.loading && state.wines.isEmpty() && !state.searching && query.isEmpty()) {
        EmptyWines(modifier)
        return
    }

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text(stringResource(R.string.wines_search_hint)) },
            leadingIcon = { Icon(Icons.Outlined.Search, null) },
            trailingIcon = if (query.isNotEmpty()) {
                { IconButton(onClick = { viewModel.onQueryChange("") }) { Icon(Icons.Outlined.Clear, stringResource(R.string.close)) } }
            } else null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (!state.loading && state.wines.isEmpty()) {
            Text(
                stringResource(R.string.wines_no_results),
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
            items(state.wines, key = { it.wine.id }) { s ->
                WineRow(s, onClick = { onOpenWine(s.wine.id) })
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun WineRow(s: WineSummary, onClick: () -> Unit) {
    val w = s.wine
    val title = w.name.ifBlank { w.producer }
    val subtitle = listOfNotNull(
        w.producer.takeIf { w.name.isNotBlank() && it.isNotBlank() },
        w.denomination.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { PhotoThumb(s.coverSha) },
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (subtitle.isNotEmpty()) Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (s.avgHalves != null) {
                        RatingStars(s.avgHalves!!, size = 14.dp)
                        Text(
                            "  ·  " + pluralStringResource(R.plurals.tastings_count, s.tastingCount, s.tastingCount),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    } else {
                        Text(stringResource(R.string.no_tastings), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        trailingContent = w.type?.let { { Text(wineTypeLabel(it), style = MaterialTheme.typography.labelMedium) } },
    )
}

@Composable
private fun EmptyWines(modifier: Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.WineBar, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.wines_empty_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.wines_empty_body),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

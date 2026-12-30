package app.chevino.ui.wines

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.WineId
import app.chevino.core.model.WineSummary
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.texture
import app.chevino.ui.common.frame
import app.chevino.ui.common.wineKindLabel
import app.chevino.ui.theme.Tokens

@Composable
fun WinesTab(
    onOpenWine: (WineId) -> Unit,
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
        AppTextField(
            value = query,
            onValueChange = viewModel::onQueryChange,
            placeholder = stringResource(R.string.wines_search_hint),
            leadingIcon = Glyph.Search,
            trailing = if (query.isNotEmpty()) {
                {
                    Box(
                        Modifier.size(28.dp).clickable { viewModel.onQueryChange("") },
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(Glyph.Close, stringResource(R.string.close), size = 12.dp, tint = Tokens.Ink) }
                }
            } else null,
            shadow = 3.dp,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 13.dp, top = 14.dp, bottom = 2.dp),
        )
        if (!state.loading && state.wines.isEmpty()) {
            Text(
                stringResource(R.string.wines_no_results),
                modifier = Modifier.fillMaxWidth().padding(32.dp),
                textAlign = TextAlign.Center,
                style = Tokens.Secondary,
            )
        }
        LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 88.dp)) {
            items(state.wines, key = { it.wine.id.value }) { s ->
                WineRow(s, onClick = { onOpenWine(s.wine.id) })
                AppDivider()
            }
        }
    }
}

/** Un vino in un elenco: copertina, nome, voto medio e tipo. */
@Composable
internal fun WineRow(s: WineSummary, onClick: () -> Unit) {
    val w = s.wine
    val title = w.name.ifBlank { w.producer }
    val subtitle = listOfNotNull(
        w.producer.takeIf { w.name.isNotBlank() && it.isNotBlank() },
        w.denomination.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PhotoThumb(s.cover, size = 56.dp, color = w.color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = Tokens.ItemTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, style = Tokens.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val avg = s.average
            if (avg != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RatingStars(avg, size = 12.dp, showNumber = false)
                    CapsText("· " + pluralStringResource(R.plurals.tastings_count, s.tastingCount, s.tastingCount))
                }
            } else {
                CapsText(stringResource(R.string.no_tastings))
            }
        }
        val kind = wineKindLabel(w.color, w.style)
        if (kind.isNotEmpty()) {
            Box(Modifier.frame(Tokens.Surface).padding(horizontal = 6.dp, vertical = 3.dp)) {
                CapsText(kind, color = Tokens.Ink, style = Tokens.Caps.copy(fontSize = 10.sp))
            }
        }
    }
}

@Composable
private fun EmptyWines(modifier: Modifier) {
    // Centrato nello spazio libero, ma scorrevole e con margine sotto per il pulsante "Scansiona":
    // con schermi bassi e caratteri grandi il testo non finisce dietro il pulsante.
    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).fillMaxWidth()
                .padding(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            Box(
                Modifier.padding(end = 4.dp, bottom = 4.dp).size(112.dp)
                    .frame(Tokens.PrimaryDark, shadow = 4.dp)
                    .texture(Tokens.AccentOnDark.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Glass, null, size = 72.dp, tint = Tokens.AccentOnDark) }
            Text(stringResource(R.string.wines_empty_title), style = Tokens.Section, textAlign = TextAlign.Center)
            Text(
                stringResource(R.string.home_wines_empty_body),
                textAlign = TextAlign.Center,
                style = Tokens.Body.copy(color = Tokens.Muted),
            )
        }
    }
}

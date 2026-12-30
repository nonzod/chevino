package app.chevino.ui.wine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.Wine
import app.chevino.core.model.WineId
import app.chevino.core.model.WineSummary
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.AppRadio
import app.chevino.ui.common.AppSnackbarHost
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.CollectEvents
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.wineKindLabel
import app.chevino.ui.theme.Tokens
import app.chevino.ui.wines.WineRow

/** Unisce il vino aperto a un altro della lista: si sceglie l'altro, poi quale scheda tenere. */
@Composable
fun MergeWineScreen(onBack: () -> Unit, onMerged: (WineId) -> Unit, viewModel: MergeWineViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failed = stringResource(R.string.merge_failed)
    var other by remember { mutableStateOf<Wine?>(null) }
    var merged by remember { mutableStateOf(false) }

    CollectEvents(viewModel.events) { e ->
        when (e) {
            is MergeWineEvent.Merged -> { merged = true; onMerged(e.id) }
            MergeWineEvent.Failed -> snackbar.showSnackbar(failed)
        }
    }

    Scaffold(
        containerColor = Tokens.Background,
        topBar = { AppTopBar(stringResource(R.string.merge_title), onBack, subtitle = state.wine?.title, backDescription = stringResource(R.string.back)) },
        snackbarHost = { AppSnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Text(
                stringResource(R.string.merge_help),
                style = Tokens.BodySmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp),
            )
            AppTextField(
                value = query,
                onValueChange = viewModel::onQueryChange,
                placeholder = stringResource(R.string.wines_search_hint),
                leadingIcon = Glyph.Search,
                shadow = 3.dp,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 13.dp, top = 12.dp, bottom = 2.dp),
            )
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp + padding.calculateBottomPadding()),
            ) {
                if (!state.loading && state.similar.isEmpty() && state.others.isEmpty()) {
                    item {
                        Text(
                            stringResource(if (query.isBlank()) R.string.merge_none else R.string.wines_no_results),
                            style = Tokens.Secondary,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                wines(R.string.merge_similar, state.similar) { other = it }
                wines(R.string.merge_all.takeIf { state.similar.isNotEmpty() }, state.others) { other = it }
            }
        }
    }

    val wine = state.wine
    val chosen = other
    if (wine != null && chosen != null && !merged) {
        MergeDialog(
            current = wine,
            other = chosen,
            onConfirm = { keep, drop -> other = null; viewModel.merge(keep.id, drop.id) },
            onDismiss = { other = null },
        )
    }
}

private fun LazyListScope.wines(title: Int?, list: List<WineSummary>, onClick: (Wine) -> Unit) {
    if (list.isEmpty()) return
    if (title != null) {
        item(key = "title-$title") {
            CapsText(stringResource(title), color = Tokens.AccentText, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp))
        }
    }
    items(list, key = { it.wine.id.value }) { s ->
        WineRow(s, onClick = { onClick(s.wine) })
        AppDivider()
    }
}

@Composable
private fun MergeDialog(current: Wine, other: Wine, onConfirm: (keep: Wine, drop: Wine) -> Unit, onDismiss: () -> Unit) {
    var keepCurrent by remember(other.id) { mutableStateOf(true) }
    AppDialog(
        title = stringResource(R.string.merge_confirm_title),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.dup_merge),
        onConfirm = { if (keepCurrent) onConfirm(current, other) else onConfirm(other, current) },
        dismissLabel = stringResource(R.string.cancel),
        icon = Glyph.Swap,
    ) {
        Text(stringResource(R.string.merge_choose), style = Tokens.Body)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            WineOption(current, keepCurrent) { keepCurrent = true }
            WineOption(other, !keepCurrent) { keepCurrent = false }
        }
        Text(stringResource(R.string.merge_irreversible), style = Tokens.Secondary)
    }
}

@Composable
private fun WineOption(wine: Wine, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AppRadio(selected, onClick = null)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(wine.title, style = Tokens.ItemTitle)
            val details = listOf(wine.denomination, wine.region, wineKindLabel(wine.color, wine.style)).filter { it.isNotBlank() }.joinToString(" · ")
            if (details.isNotEmpty()) Text(details, style = Tokens.Secondary)
        }
    }
}

package app.chevino.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Liquor
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WineBar
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.chevino.R
import app.chevino.ui.cellar.CellarTab
import app.chevino.ui.wines.WinesTab

private enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Wines(R.string.tab_wines, Icons.Outlined.WineBar),
    Cellar(R.string.tab_cellar, Icons.Outlined.Liquor),
    Search(R.string.tab_search, Icons.Outlined.Search),
    More(R.string.tab_more, Icons.Outlined.MoreHoriz),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenProfile: () -> Unit,
    onOpenWine: (String) -> Unit,
    onAddWine: () -> Unit,
    onManageCellars: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Wines) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(tab.label)) },
                actions = {
                    if (tab == Tab.Cellar) {
                        IconButton(onClick = onManageCellars) {
                            Icon(Icons.Outlined.Settings, stringResource(R.string.cellar_manage))
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { tab = t },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(stringResource(t.label)) },
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.Wines) {
                FloatingActionButton(onClick = onAddWine) { Icon(Icons.Outlined.Add, stringResource(R.string.wine_add)) }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (tab) {
            Tab.Wines -> WinesTab(onOpenWine = onOpenWine, modifier = modifier)
            Tab.Cellar -> CellarTab(onOpenWine = onOpenWine, modifier = modifier)
            Tab.Search -> EmptyState(Icons.Outlined.Search, R.string.search_empty_title, R.string.search_empty_body, modifier)
            Tab.More -> MoreTab(onOpenProfile, modifier)
        }
    }
}

@Composable
private fun EmptyState(icon: ImageVector, @StringRes title: Int, @StringRes body: Int, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MoreTab(onOpenProfile: () -> Unit, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState())) {
        MoreItem(Icons.Outlined.Person, R.string.more_profile, onClick = onOpenProfile)
        MoreItem(Icons.Outlined.People, R.string.more_sync)
        MoreItem(Icons.AutoMirrored.Outlined.ShowChart, R.string.more_stats)
        MoreItem(Icons.Outlined.Save, R.string.more_backup)
        MoreItem(Icons.Outlined.AutoAwesome, R.string.more_ai_model)
    }
}

/** Le voci senza [onClick] sono funzioni delle prossime milestone. */
@Composable
private fun MoreItem(icon: ImageVector, @StringRes label: Int, onClick: (() -> Unit)? = null) {
    ListItem(
        headlineContent = { Text(stringResource(label)) },
        supportingContent = if (onClick == null) {
            { Text(stringResource(R.string.coming_soon)) }
        } else null,
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

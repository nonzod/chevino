package app.chevino.ui.home

import app.chevino.ui.common.AppRule
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.WineId
import app.chevino.ui.cellar.CellarTab
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.HomeHeader
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppTab
import app.chevino.ui.common.AppTabBar
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.frame
import app.chevino.ui.search.SearchTab
import app.chevino.ui.theme.Tokens
import app.chevino.ui.wines.WinesTab
import app.chevino.ui.wines.WinesViewModel

private enum class Tab(@StringRes val label: Int, val icon: Glyph) {
    Wines(R.string.tab_wines, Glyph.Glass),
    Cellar(R.string.tab_cellar, Glyph.Bottle),
    Search(R.string.tab_search, Glyph.Search),
    More(R.string.tab_more, Glyph.More),
}

@Composable
fun HomeScreen(
    onOpenProfile: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAiModel: () -> Unit,
    onOpenWine: (WineId) -> Unit,
    onAddWine: () -> Unit,
    onManageCellars: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Wines) }
    // Stesso ViewModel di WinesTab (stesso owner): serve solo per il conteggio nell'intestazione.
    val winesVm: WinesViewModel = hiltViewModel()
    val winesState by winesVm.state.collectAsStateWithLifecycle()
    val winesQuery by winesVm.query.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = Tokens.Background,
        // L'intestazione e la barra delle schede gestiscono già status bar e navigation bar.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AppTabBar(
                tabs = Tab.entries.map { AppTab(it.icon, stringResource(it.label)) },
                selected = tab.ordinal,
                onSelect = { tab = Tab.entries[it] },
            )
        },
        floatingActionButton = {
            if (tab == Tab.Wines) {
                AppButton(
                    text = stringResource(R.string.home_scan),
                    onClick = onAddWine,
                    icon = Glyph.Plus,
                    height = 56.dp,
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            HomeHeader(tab.icon, stringResource(tab.label), trailing = {
                when (tab) {
                    Tab.Cellar -> AppIconButton(Glyph.Gear, stringResource(R.string.cellar_manage), onManageCellars)
                    Tab.Wines -> if (!winesState.loading && winesQuery.isEmpty() && winesState.wines.isNotEmpty()) {
                        val n = winesState.wines.size
                        CapsText(pluralStringResource(R.plurals.home_wines_count, n, n))
                    }
                    else -> Unit
                }
            })
            val modifier = Modifier.weight(1f).fillMaxWidth()
            when (tab) {
                Tab.Wines -> WinesTab(onOpenWine = onOpenWine, modifier = modifier)
                Tab.Cellar -> CellarTab(onOpenWine = onOpenWine, modifier = modifier)
                Tab.Search -> {
                    Spacer(Modifier.height(12.dp))
                    AppRule()
                    SearchTab(onOpenWine = onOpenWine, modifier = modifier)
                }
                Tab.More -> MoreTab(onOpenProfile, onOpenTheme, onOpenSync, onOpenStats, onOpenBackup, onOpenAiModel, modifier)
            }
        }
    }
}

@Composable
private fun MoreTab(
    onOpenProfile: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAiModel: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MoreGroup(R.string.home_group_you) {
            MoreItem(Glyph.User, R.string.more_profile, R.string.home_more_profile_desc, onOpenProfile)
            AppDivider()
            MoreItem(Glyph.Grape, R.string.more_theme, R.string.home_more_theme_desc, onOpenTheme)
        }
        MoreGroup(R.string.home_group_friends, topGap = true) {
            MoreItem(Glyph.People, R.string.more_sync, R.string.home_more_sync_desc, onOpenSync)
        }
        MoreGroup(R.string.home_group_data, topGap = true) {
            MoreItem(Glyph.Chart, R.string.more_stats, R.string.home_more_stats_desc, onOpenStats)
            AppDivider()
            MoreItem(Glyph.Save, R.string.more_backup, R.string.home_more_backup_desc, onOpenBackup)
        }
        MoreGroup(R.string.home_group_recognition, topGap = true) {
            MoreItem(Glyph.Sparkle, R.string.more_ai_model, R.string.home_more_ai_desc, onOpenAiModel)
        }
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphIcon(Glyph.Grape, null, size = 12.dp, tint = Tokens.AccentText)
            CapsText(stringResource(R.string.home_footer_private), color = Tokens.AccentText)
            GlyphIcon(Glyph.Grape, null, size = 12.dp, tint = Tokens.AccentText)
        }
    }
}

/** Etichetta di gruppo + riquadro con le voci. */
@Composable
private fun MoreGroup(@StringRes label: Int, topGap: Boolean = false, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CapsText(stringResource(label), Modifier.padding(start = 16.dp, end = 16.dp, top = if (topGap) 8.dp else 0.dp))
        Column(Modifier.padding(start = 16.dp, end = 20.dp, bottom = 4.dp).fillMaxWidth().frame(Tokens.Surface, shadow = 4.dp)) {
            content()
        }
    }
}

@Composable
private fun MoreItem(icon: Glyph, @StringRes label: Int, @StringRes description: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(40.dp).frame(Tokens.Background), contentAlignment = Alignment.Center) {
            GlyphIcon(icon, null, tint = Tokens.Primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(label), style = Tokens.ItemTitle)
            Text(stringResource(description), style = Tokens.Secondary)
        }
        GlyphIcon(Glyph.ChevRight, null, size = 12.dp, tint = Tokens.Ink)
    }
}

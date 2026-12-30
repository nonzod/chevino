package app.chevino.ui.wine

import app.chevino.ui.common.wineColors
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.TastingId
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineId
import app.chevino.ui.common.CollectEvents
import app.chevino.core.model.Wine
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.LightStatusBarIcons
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppButtonStyle
import app.chevino.ui.common.AppSnackbarHost
import app.chevino.ui.common.AppTag
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.YearDialog
import app.chevino.ui.common.wineColorLabel
import app.chevino.ui.common.wineStyleLabel
import app.chevino.ui.scan.AiReadingRow
import app.chevino.ui.scan.SuggestionsCard
import app.chevino.ui.theme.Tokens

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WineDetailScreen(
    onBack: () -> Unit,
    onEdit: (WineId) -> Unit,
    onAddTasting: (wineId: WineId, vintageId: VintageId?) -> Unit,
    onOpenTasting: (wineId: WineId, tastingId: TastingId) -> Unit,
    onOpenPhoto: (PhotoHash) -> Unit,
    onMerge: (WineId) -> Unit,
    viewModel: WineDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val photoError = stringResource(R.string.photo_error)
    val slotTaken = stringResource(R.string.slot_taken)
    val vintageExists = stringResource(R.string.vintage_exists)
    val noBrowser = stringResource(R.string.price_no_browser)
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDeleteWine by rememberSaveable { mutableStateOf(false) }
    var showYearDialog by rememberSaveable { mutableStateOf(false) }

    CollectEvents(viewModel.events) { e ->
        when (e) {
            WineDetailEvent.PhotoError -> snackbar.showSnackbar(photoError)
            WineDetailEvent.SlotTaken -> snackbar.showSnackbar(slotTaken)
            WineDetailEvent.VintageExists -> snackbar.showSnackbar(vintageExists)
        }
    }
    // Vino eliminato (da qui o altrove) o id non valido: si torna indietro una sola volta.
    var left by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.loading, state.wine) {
        if (!state.loading && state.wine == null && !left) {
            left = true
            onBack()
        }
    }
    val wine = state.wine ?: return

    // Icone della status bar chiare finché sotto c'è una copertina scura, scure quando è chiara
    // (tipi chiari) o quando è scorsa via.
    val listState = rememberLazyListState()
    val overCover by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val atEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount > 0 && info.visibleItemsInfo.lastOrNull()?.index == info.totalItemsCount - 1
        }
    }
    val darkCover = !Tokens.shapes.typedCover || wineColors(state.wine?.color).top.luminance() < 0.5f
    LightStatusBarIcons(overCover && darkCover)

    Scaffold(
        containerColor = Tokens.Background,
        // La copertina arriva sotto la status bar: gli inset in alto li gestisce lei.
        contentWindowInsets = WindowInsets.navigationBars,
        floatingActionButton = {
            // In fondo alla lista ogni annata ha già il suo "Aggiungi bevuta": il pulsante
            // flottante sparirebbe comunque sopra "Aggiungi annata", quindi si nasconde.
            AnimatedVisibility(visible = !atEnd || state.vintages.isEmpty(), enter = fadeIn(), exit = fadeOut()) {
                AppButton(
                    text = stringResource(R.string.tasting_add),
                    onClick = { onAddTasting(wine.id, state.vintages.firstOrNull()?.vintage?.id) },
                    icon = Glyph.Glass,
                    height = 56.dp,
                    shadow = 4.dp,
                )
            }
        },
        snackbarHost = { AppSnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = 96.dp + padding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                WineCover(
                    wine = wine,
                    state = state,
                    menuOpen = menuOpen,
                    onMenuOpen = { menuOpen = it },
                    onBack = onBack,
                    onEdit = { onEdit(wine.id) },
                    onMerge = { onMerge(wine.id) },
                    onDelete = { confirmDeleteWine = true },
                    onOpenPhoto = onOpenPhoto,
                )
            }
            item { WineHeader(wine, state, Modifier.padding(horizontal = 16.dp)) }
            when (val r = state.labelReview) {
                null -> Unit
                LabelReviewUi.Reading -> item {
                    AiReadingRow(stringResource(R.string.label_reading_wine), Modifier.padding(horizontal = 16.dp))
                }
                is LabelReviewUi.ToConfirm -> item {
                    SuggestionsCard(
                        r.changes,
                        onToggle = viewModel::toggleCorrection,
                        onApply = { viewModel.applyCorrections() },
                        onIgnore = { viewModel.ignoreCorrections() },
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            if (state.winePhotos.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CapsText(stringResource(R.string.detail_wine_photos))
                        PhotoRow(state.winePhotos, wine.color, onOpenPhoto, onDelete = viewModel::deletePhoto, onAdd = null)
                    }
                }
            }
            item { Ornament(Modifier.padding(horizontal = 16.dp)) }
            if (state.vintages.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.vintage_none),
                        style = Tokens.Body.copy(color = Tokens.Muted),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            items(state.vintages, key = { it.vintage.id.value }) { v ->
                VintageCard(
                    v = v,
                    color = wine.color,
                    cellars = state.cellars,
                    layouts = state.layouts,
                    onAddBottles = { cellarId, qty, price, slots -> viewModel.addBottles(cellarId, v.vintage.id, qty, price, slots) },
                    onRemoveBottle = { cellarId -> viewModel.removeBottle(cellarId, v.vintage.id) },
                    descriptors = state.descriptors,
                    onOpenPhoto = onOpenPhoto,
                    onAddPhoto = { uri -> viewModel.addPhoto(v.vintage.id, uri) },
                    onDeletePhoto = viewModel::deletePhoto,
                    onDeleteVintage = { viewModel.deleteVintage(v.vintage.id) },
                    onAddTasting = { onAddTasting(wine.id, v.vintage.id) },
                    onOpenTasting = { onOpenTasting(wine.id, it) },
                    wine = wine,
                    onPriceSearchFailed = { scope.launch { snackbar.showSnackbar(noBrowser) } },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item {
                AppButton(
                    text = stringResource(R.string.vintage_add),
                    onClick = { showYearDialog = true },
                    icon = Glyph.Plus,
                    style = AppButtonStyle.Ghost,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }

    if (confirmDeleteWine) {
        ConfirmDialog(
            title = stringResource(R.string.wine_delete_title),
            text = stringResource(R.string.wine_delete_body),
            onConfirm = viewModel::deleteWine,
            onDismiss = { confirmDeleteWine = false },
        )
    }
    if (showYearDialog) {
        YearDialog(onConfirm = { viewModel.addVintage(it) }, onDismiss = { showYearDialog = false })
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WineHeader(wine: Wine, state: WineDetailUiState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (wine.name.isNotBlank() && wine.producer.isNotBlank()) {
            CapsText(wine.producer, color = Tokens.AccentText, style = Tokens.Caps.copy(fontSize = 12.sp))
        }
        Text(
            wine.name.ifBlank { wine.producer },
            style = Tokens.TitleLarge.copy(fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
        )
        val place = listOf(wine.denomination, wine.region, wine.country).filter { it.isNotBlank() }.joinToString(" · ")
        if (place.isNotEmpty()) Text(place, style = Tokens.Body.copy(fontSize = 15.sp, lineHeight = 22.sp))
        val grapes = wine.grapeList
        if (wine.color != null || wine.style != null || grapes.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                wine.color?.let { AppTag(wineColorLabel(it)) }
                wine.style?.let { AppTag(wineStyleLabel(it)) }
                grapes.forEach { AppTag(it) }
            }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val average = state.average
            if (average != null) {
                RatingStars(average, size = 24.dp)
                CapsText("· " + pluralStringResource(R.plurals.tastings_count, state.tastingCount, state.tastingCount))
            } else {
                CapsText(stringResource(R.string.no_tastings))
            }
        }
        if (wine.notes.isNotBlank()) {
            Text(wine.notes, style = Tokens.Review.copy(fontSize = 15.sp, lineHeight = 22.sp), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

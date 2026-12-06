package app.chevino.ui.wine

import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.TastingWithContext
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.data.repo.CellarRepository
import app.chevino.core.model.WineType
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.LightStatusBarIcons
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.DottedDivider
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PhotoSourceMenu
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelButtonStyle
import app.chevino.ui.common.PixelCard
import app.chevino.ui.common.PixelDialog
import app.chevino.ui.common.PixelDropdownMenu
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelIconButton
import app.chevino.ui.common.PixelMenuItem
import app.chevino.ui.common.PixelSnackbarHost
import app.chevino.ui.common.PixelTag
import app.chevino.ui.common.PixelTextButton
import app.chevino.ui.common.PixelTextField
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.YearDialog
import app.chevino.ui.common.dither
import app.chevino.ui.common.formatStars
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.common.rememberPhotoPicker
import app.chevino.ui.common.wineTypeLabel
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Px
import coil3.compose.AsyncImage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WineDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onAddTasting: (wineId: String, vintageId: String?) -> Unit,
    onOpenTasting: (wineId: String, tastingId: String) -> Unit,
    onOpenPhoto: (String) -> Unit,
    viewModel: WineDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val photoError = stringResource(R.string.photo_error)
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDeleteWine by rememberSaveable { mutableStateOf(false) }
    var showYearDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { e ->
            when (e) {
                WineDetailEvent.PhotoError -> snackbar.showSnackbar(photoError)
            }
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

    // Icone della status bar chiare finché la copertina bordeaux è sotto, scure quando è scorsa via.
    val listState = rememberLazyListState()
    val overCover by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    LightStatusBarIcons(overCover)

    Scaffold(
        containerColor = Px.Cream,
        // La copertina arriva sotto la status bar: gli inset in alto li gestisce lei.
        contentWindowInsets = WindowInsets.navigationBars,
        floatingActionButton = {
            PixelButton(
                text = stringResource(R.string.tasting_add),
                onClick = { onAddTasting(wine.id, state.vintages.firstOrNull()?.vintage?.id) },
                icon = PxIcon.Glass,
                height = 56.dp,
                shadow = 4.dp,
            )
        },
        snackbarHost = { PixelSnackbarHost(snackbar) },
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
                    onDelete = { confirmDeleteWine = true },
                    onOpenPhoto = onOpenPhoto,
                )
            }
            item { WineHeader(wine, state, Modifier.padding(horizontal = 16.dp)) }
            if (state.winePhotos.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CapsText(stringResource(R.string.detail_wine_photos))
                        PhotoRow(state.winePhotos, wine.type, onOpenPhoto, onDelete = viewModel::deletePhoto, onAdd = null)
                    }
                }
            }
            item { Ornament(Modifier.padding(horizontal = 16.dp)) }
            if (state.vintages.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.vintage_none),
                        style = Px.Body.copy(color = Px.Muted),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
            items(state.vintages, key = { it.vintage.id }) { v ->
                VintageCard(
                    v = v,
                    type = wine.type,
                    cellars = state.cellars,
                    onAddBottles = { cellarId, qty, price -> viewModel.addBottles(cellarId, v.vintage.id, qty, price) },
                    onRemoveBottle = { cellarId -> viewModel.removeBottle(cellarId, v.vintage.id) },
                    descriptors = state.descriptors,
                    onOpenPhoto = onOpenPhoto,
                    onAddPhoto = { uri -> viewModel.addPhoto(v.vintage.id, uri) },
                    onDeletePhoto = viewModel::deletePhoto,
                    onDeleteVintage = { viewModel.deleteVintage(v.vintage.id) },
                    onAddTasting = { onAddTasting(wine.id, v.vintage.id) },
                    onOpenTasting = { onOpenTasting(wine.id, it) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            item {
                PixelButton(
                    text = stringResource(R.string.vintage_add),
                    onClick = { showYearDialog = true },
                    icon = PxIcon.Plus,
                    style = PixelButtonStyle.Ghost,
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

/**
 * Copertina bordeaux con retino: la prima foto presente (o un "cartellino" crema con nome e anno)
 * e, sopra, i pulsanti Indietro, Modifica e Altro.
 */
@Composable
private fun WineCover(
    wine: WineEntity,
    state: WineDetailUiState,
    menuOpen: Boolean,
    onMenuOpen: (Boolean) -> Unit,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenPhoto: (String) -> Unit,
) {
    val context = LocalContext.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val firstPhoto = state.winePhotos.firstOrNull() ?: state.vintages.firstNotNullOfOrNull { it.photos.firstOrNull() }
    Box(
        Modifier
            .fillMaxWidth()
            .height(230.dp + topInset)
            .background(Px.Bordeaux)
            .dither(Px.GoldLight.copy(alpha = 0.25f)),
    ) {
        Box(Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(top = 30.dp, end = 6.dp, bottom = 6.dp)) {
                if (firstPhoto != null) {
                    Box(
                        Modifier
                            .size(120.dp, 160.dp)
                            .pixelFrame(Px.Paper, shadow = 6.dp)
                            .clickable { onOpenPhoto(firstPhoto.sha256) }
                            .padding(2.dp),
                    ) {
                        AsyncImage(
                            model = PhotoStore.file(context, firstPhoto.sha256),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    Column(
                        Modifier.size(120.dp, 160.dp).pixelFrame(Px.Cream, shadow = 6.dp).padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        PixelIcon(PxIcon.Grape, null, size = 36.dp, tint = Px.Bordeaux)
                        val year = state.vintages.firstNotNullOfOrNull { it.vintage.year }
                        Text(
                            (wine.name.ifBlank { wine.producer } + (year?.let { "\n$it" } ?: "")).uppercase(),
                            style = Px.ItemTitle.copy(fontSize = 13.sp, lineHeight = 14.sp, color = Px.Bordeaux, textAlign = TextAlign.Center),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        CapsText(
                            stringResource(R.string.detail_cover_hint),
                            color = Px.Ink,
                            style = Px.Caps.copy(fontSize = 8.sp, lineHeight = 10.sp, textAlign = TextAlign.Center),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PixelIconButton(PxIcon.Back, stringResource(R.string.back), onBack)
            Spacer(Modifier.weight(1f))
            PixelIconButton(PxIcon.Edit, stringResource(R.string.edit), onEdit)
            Box {
                PixelIconButton(PxIcon.More, stringResource(R.string.detail_more), { onMenuOpen(true) })
                PixelDropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpen(false) }) {
                    PixelMenuItem(stringResource(R.string.delete), icon = PxIcon.Trash, onClick = { onMenuOpen(false); onDelete() })
                }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(Px.Ink))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WineHeader(wine: WineEntity, state: WineDetailUiState, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (wine.name.isNotBlank() && wine.producer.isNotBlank()) {
            CapsText(wine.producer, color = Px.GoldText, style = Px.Caps.copy(fontSize = 12.sp))
        }
        Text(
            wine.name.ifBlank { wine.producer },
            style = Px.TitleLarge.copy(fontSize = 34.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
        )
        val place = listOf(wine.denomination, wine.region, wine.country).filter { it.isNotBlank() }.joinToString(" · ")
        if (place.isNotEmpty()) Text(place, style = Px.Body.copy(fontSize = 15.sp, lineHeight = 22.sp))
        val grapes = wine.grapes.split(',', ';', '/').map { it.trim() }.filter { it.isNotEmpty() }
        if (wine.type != null || grapes.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                wine.type?.let { PixelTag(wineTypeLabel(it)) }
                grapes.forEach { PixelTag(it) }
            }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.avgHalves != null) {
                RatingStars(state.avgHalves, size = 24.dp)
                CapsText("· " + pluralStringResource(R.plurals.tastings_count, state.tastingCount, state.tastingCount))
            } else {
                CapsText(stringResource(R.string.no_tastings))
            }
        }
        if (wine.notes.isNotBlank()) {
            Text(wine.notes, style = Px.Review.copy(fontSize = 15.sp, lineHeight = 22.sp), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VintageCard(
    v: VintageUi,
    type: WineType?,
    cellars: List<CellarEntity>,
    onAddBottles: (cellarId: String, quantity: Int, unitPriceCents: Long?) -> Unit,
    onRemoveBottle: (String) -> Unit,
    descriptors: Map<String, DescriptorEntity>,
    onOpenPhoto: (String) -> Unit,
    onAddPhoto: (android.net.Uri) -> Unit,
    onDeletePhoto: (String) -> Unit,
    onDeleteVintage: () -> Unit,
    onAddTasting: () -> Unit,
    onOpenTasting: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showBottles by rememberSaveable { mutableStateOf(false) }
    val year = yearLabel(v.vintage.year)
    PixelCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        // Testata bordeaux scuro: anno in oro, media, cestino.
        Row(
            Modifier.fillMaxWidth().background(Px.BordeauxDark).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(year, style = Px.Number.copy(fontSize = 30.sp, lineHeight = 34.sp, color = Px.GoldLight))
            Box(Modifier.weight(1f)) {
                v.avgHalves?.let {
                    CapsText(
                        stringResource(R.string.detail_average, formatStars(it / 2.0)),
                        color = Px.CreamDim,
                    )
                }
            }
            PixelIconButton(PxIcon.Trash, stringResource(R.string.delete), { confirmDelete = true }, shadow = 0.dp)
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Px.Ink))
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PhotoRow(v.photos, type, onOpenPhoto, onDeletePhoto, onAdd = onAddPhoto)
            BottlesRow(v.totalBottles, onClick = { showBottles = true })
            v.tastings.forEachIndexed { i, t ->
                if (i > 0) DottedDivider()
                TastingItem(t, descriptors, onClick = { onOpenTasting(t.tasting.id) })
            }
            PixelTextButton(stringResource(R.string.tasting_add), onClick = onAddTasting, icon = PxIcon.Plus)
        }
    }
    if (showBottles) {
        BottlesDialog(
            title = stringResource(R.string.bottles_title, year),
            cellars = cellars,
            bottles = v.bottles,
            onAdd = onAddBottles,
            onRemove = onRemoveBottle,
            onDismiss = { showBottles = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.vintage_delete_title, year),
            text = stringResource(R.string.vintage_delete_body),
            onConfirm = onDeleteVintage,
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun BottlesRow(total: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .pixelFrame(Px.Cream)
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PixelIcon(PxIcon.Bottle, null, tint = Px.Bordeaux)
        Text(
            stringResource(R.string.cellar_in_cellar),
            style = Px.ItemTitle.copy(fontSize = 17.sp),
            modifier = Modifier.weight(1f),
        )
        if (total > 0) {
            Text(
                pluralStringResource(R.plurals.bottles, total, total),
                style = Px.ItemTitle.copy(fontSize = 17.sp, color = Px.Bordeaux),
            )
        } else {
            Text(stringResource(R.string.cellar_none_here), style = Px.BodySmall.copy(color = Px.Muted))
        }
        PixelIcon(PxIcon.ChevRight, null, size = 12.dp, tint = Px.Ink)
    }
}

/** Quadrato crema con sola icona, senza ombra: i pulsanti − e + dei dialoghi. */
@Composable
private fun StepButton(icon: PxIcon, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    PixelIconButton(icon, description, onClick, background = Px.Cream, shadow = 0.dp, iconSize = 12.dp, enabled = enabled)
}

/**
 * Uno stepper − / + per ogni cantina: il − toglie subito una bottiglia, il + apre [AddBottlesDialog]
 * per indicare quante bottiglie si caricano e quanto sono costate.
 */
@Composable
private fun BottlesDialog(
    title: String,
    cellars: List<CellarEntity>,
    bottles: Map<String, Int>,
    onAdd: (cellarId: String, quantity: Int, unitPriceCents: Long?) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var addingTo by rememberSaveable { mutableStateOf<String?>(null) }
    PixelDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.ok),
        onConfirm = onDismiss,
    ) {
        cellars.forEachIndexed { i, c ->
            val qty = bottles[c.id] ?: 0
            if (i > 0) DottedDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(c.name, style = Px.Body, modifier = Modifier.weight(1f))
                StepButton(PxIcon.Minus, stringResource(R.string.bottles_remove), enabled = qty > 0) { onRemove(c.id) }
                Text("$qty", style = Px.Number.copy(fontSize = 22.sp, lineHeight = 26.sp, textAlign = TextAlign.Center), modifier = Modifier.width(28.dp))
                StepButton(PxIcon.Plus, stringResource(R.string.bottles_add)) { addingTo = c.id }
            }
        }
    }
    val target = cellars.firstOrNull { it.id == addingTo }
    if (target != null) {
        AddBottlesDialog(
            cellarName = target.name,
            onConfirm = { qty, price -> onAdd(target.id, qty, price) },
            onDismiss = { addingTo = null },
        )
    }
}

/** Carico di bottiglie: quantità (predefinita 1) e prezzo facoltativo per bottiglia. */
@Composable
private fun AddBottlesDialog(
    cellarName: String,
    onConfirm: (quantity: Int, unitPriceCents: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var quantity by rememberSaveable { mutableStateOf(1) }
    var priceText by rememberSaveable { mutableStateOf("") }
    val price = parsePriceCents(priceText)
    val priceValid = priceText.isBlank() || price != null
    PixelDialog(
        title = stringResource(R.string.bottles_add_title, cellarName),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.bottles_add_confirm),
        onConfirm = { onConfirm(quantity, price); onDismiss() },
        confirmEnabled = priceValid,
        dismissLabel = stringResource(R.string.cancel),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CapsText(stringResource(R.string.bottles_quantity), color = Px.Ink, modifier = Modifier.weight(1f))
            StepButton(PxIcon.Minus, stringResource(R.string.bottles_less), enabled = quantity > 1) { quantity-- }
            Text("$quantity", style = Px.Number.copy(fontSize = 26.sp, lineHeight = 30.sp, textAlign = TextAlign.Center), modifier = Modifier.width(36.dp))
            StepButton(PxIcon.Plus, stringResource(R.string.bottles_more), enabled = quantity < CellarRepository.MAX_ADD) { quantity++ }
        }
        PixelTextField(
            value = priceText,
            onValueChange = { v -> priceText = v.filter { it.isDigit() || it == ',' || it == '.' }.take(9) },
            label = stringResource(R.string.bottles_price),
            suffix = "€",
            isError = !priceValid,
            supportingText = stringResource(if (priceValid) R.string.bottles_price_help else R.string.bottles_price_invalid),
            background = Color.White,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        // Qui in futuro: posizione in cantina (CellarMovementEntity.location).
    }
}

/** "12", "12,5", "12.50" → centesimi; null se vuoto o non valido (al massimo due decimali). */
internal fun parsePriceCents(text: String): Long? {
    val t = text.trim().replace(',', '.')
    if (!Regex("""\d{1,6}(\.\d{0,2})?""").matches(t)) return null
    val (whole, frac) = t.split('.').let { it[0] to it.getOrElse(1) { "" } }
    return whole.toLong() * 100 + frac.padEnd(2, '0').toLong()
}

@Composable
private fun PhotoRow(
    photos: List<PhotoEntity>,
    type: WineType?,
    onOpenPhoto: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: ((android.net.Uri) -> Unit)?,
) {
    var toDelete by remember { mutableStateOf<String?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(photos, key = { it.id }) { p ->
            PhotoThumb(p.sha256, size = 88.dp, type = type, onClick = { onOpenPhoto(p.sha256) }, onLongClick = { toDelete = p.id })
        }
        if (onAdd != null) item { AddPhotoButton(onAdd) }
    }
    toDelete?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.photo_delete_title),
            onConfirm = { onDelete(id) },
            onDismiss = { toDelete = null },
        )
    }
}

/** Riquadro tratteggiato "Aggiungi foto": apre il menu fotocamera / galleria. */
@Composable
private fun AddPhotoButton(onPicked: (android.net.Uri) -> Unit) {
    val picker = rememberPhotoPicker(onPicked)
    var open by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .size(88.dp)
                .background(Px.Cream)
                .drawBehind {
                    val w = 2.dp.toPx()
                    drawRect(
                        Px.Ink,
                        topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
                        size = Size(size.width - w, size.height - w),
                        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                    )
                }
                .clickable { open = true },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            PixelIcon(PxIcon.Camera, null, tint = Px.Bordeaux)
            CapsText(
                stringResource(R.string.photo_add),
                color = Px.Bordeaux,
                style = Px.Caps.copy(fontSize = 9.sp, lineHeight = 11.sp, textAlign = TextAlign.Center),
                maxLines = 2,
            )
        }
        PhotoSourceMenu(open, picker, onDismiss = { open = false })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TastingItem(t: TastingWithContext, descriptors: Map<String, DescriptorEntity>, onClick: () -> Unit) {
    val it = isItalian()
    val date = remember(t.tasting.date) {
        LocalDate.ofEpochDay(t.tasting.date).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
    val author = t.authorName ?: stringResource(R.string.author_unknown)
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RatingStars(t.tasting.ratingHalves.toDouble())
            Spacer(Modifier.weight(1f))
            CapsText(stringResource(R.string.tasting_by, author, date), maxLines = 1)
        }
        val labels = t.tasting.descriptorIds.mapNotNull { id -> descriptors[id]?.let { d -> if (it) d.labelIt else d.labelEn } }
        if (labels.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.forEach { l -> PixelTag(l) }
            }
        }
        if (t.tasting.review.isNotBlank()) Text(t.tasting.review, style = Px.Body.copy(fontSize = 15.sp, lineHeight = 22.sp))
        if (t.tasting.place.isNotBlank()) CapsText(t.tasting.place)
    }
}


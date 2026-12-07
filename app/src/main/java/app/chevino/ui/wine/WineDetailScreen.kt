package app.chevino.ui.wine

import androidx.compose.foundation.background
import app.chevino.ui.common.wineColors
import app.chevino.core.data.repo.CellarLayout
import app.chevino.core.data.repo.Slot
import app.chevino.ui.cellar.SlotPickerDialog
import app.chevino.ui.cellar.slotLabel
import app.chevino.ui.common.AppRule
import app.chevino.ui.common.dashedFrame
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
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
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.LightStatusBarIcons
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PhotoSourceMenu
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppButtonStyle
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.AppDropdownMenu
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppMenuItem
import app.chevino.ui.common.AppSnackbarHost
import app.chevino.ui.common.AppTag
import app.chevino.ui.common.AppTextButton
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.YearDialog
import app.chevino.ui.common.texture
import app.chevino.ui.common.formatStars
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.frame
import app.chevino.ui.common.rememberPhotoPicker
import app.chevino.ui.common.wineColorLabel
import app.chevino.ui.common.wineStyleLabel
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Tokens
import app.chevino.ui.theme.WineTypeColors
import kotlin.math.floor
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
    val slotTaken = stringResource(R.string.slot_taken)
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDeleteWine by rememberSaveable { mutableStateOf(false) }
    var showYearDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { e ->
            when (e) {
                WineDetailEvent.PhotoError -> snackbar.showSnackbar(photoError)
                WineDetailEvent.SlotTaken -> snackbar.showSnackbar(slotTaken)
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

    // Icone della status bar chiare finché sotto c'è una copertina scura, scure quando è chiara
    // (tipi chiari) o quando è scorsa via.
    val listState = rememberLazyListState()
    val overCover by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }
    val darkCover = !Tokens.shapes.typedCover || wineColors(state.wine?.color).top.luminance() < 0.5f
    LightStatusBarIcons(overCover && darkCover)

    Scaffold(
        containerColor = Tokens.Background,
        // La copertina arriva sotto la status bar: gli inset in alto li gestisce lei.
        contentWindowInsets = WindowInsets.navigationBars,
        floatingActionButton = {
            AppButton(
                text = stringResource(R.string.tasting_add),
                onClick = { onAddTasting(wine.id, state.vintages.firstOrNull()?.vintage?.id) },
                icon = Glyph.Glass,
                height = 56.dp,
                shadow = 4.dp,
            )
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
                    onDelete = { confirmDeleteWine = true },
                    onOpenPhoto = onOpenPhoto,
                )
            }
            item { WineHeader(wine, state, Modifier.padding(horizontal = 16.dp)) }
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
            items(state.vintages, key = { it.vintage.id }) { v ->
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

/**
 * Copertina: la prima foto presente (o un "cartellino" con nome e anno) e, sopra, i pulsanti
 * Indietro, Modifica e Altro. Se il tema lo prevede ([app.chevino.ui.theme.ThemeShapes.typedCover])
 * il fondo prende il colore del tipo di vino, altrimenti è bordeaux. Nei temi a blocchi
 * ([app.chevino.ui.theme.ThemeShapes.blocky]) il fondo è piatto con retino e linea d'inchiostro in
 * basso; negli altri è una sfumatura con il contenuto su un foglio dagli angoli arrotondati.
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
    val typed = Tokens.shapes.typedCover
    // Copertina "morbida": sfumatura, pulsanti su vetro, foglio arrotondato in basso.
    val soft = typed && !Tokens.shapes.blocky
    val tc = wineColors(wine.color)
    val coverBg = when {
        soft -> Modifier.background(tc.brush)
        // Fondo piatto del tipo, retino nel colore dei suoi decori (oro chiaro sui tipi scuri).
        typed -> Modifier.background(tc.top).texture(tc.accent.copy(alpha = 0.25f))
        else -> Modifier.background(Tokens.Primary).texture(Tokens.AccentOnDark.copy(alpha = 0.25f))
    }
    // Pulsanti su "vetro" chiaro: si leggono su ogni colore di copertina. A blocchi: pieni, bordo inchiostro.
    val buttonBg = if (soft) Tokens.Surface.copy(alpha = 0.9f) else Tokens.Surface
    val buttonBorder = if (soft) Tokens.Ink.copy(alpha = 0.08f) else Tokens.Outline
    Box(
        Modifier
            .fillMaxWidth()
            .height((if (soft) 260.dp else 230.dp) + topInset)
            .then(coverBg),
    ) {
        // Fondo per colore, bollicine per tipologia: poche e piccole sul frizzante, fitte sullo spumante.
        val bubbles = wine.style?.takeIf { typed && it.sparkling }
        if (bubbles != null) {
            if (soft) Perlage(bubbles, tc, Modifier.fillMaxSize()) else PixelPerlage(bubbles, tc, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(top = 30.dp, end = 6.dp, bottom = 6.dp)) {
                if (firstPhoto != null) {
                    Box(
                        Modifier
                            .size(120.dp, 160.dp)
                            .frame(Tokens.Surface, shadow = 6.dp)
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
                        Modifier.size(120.dp, 160.dp).frame(Tokens.Background, shadow = 6.dp)
                            .then(
                                if (soft) {
                                    Modifier.padding(5.dp).border(1.dp, Tokens.Accent.copy(alpha = 0.6f), RoundedCornerShape(Tokens.shapes.smallCorner - 2.dp))
                                } else Modifier,
                            )
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        GlyphIcon(Glyph.Grape, null, size = 36.dp, tint = Tokens.Primary)
                        val year = state.vintages.firstNotNullOfOrNull { it.vintage.year }
                        Text(
                            (wine.name.ifBlank { wine.producer } + (year?.let { "\n$it" } ?: "")).uppercase(),
                            style = Tokens.ItemTitle.copy(fontSize = 13.sp, lineHeight = 14.sp, color = Tokens.Primary, textAlign = TextAlign.Center),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        CapsText(
                            stringResource(R.string.detail_cover_hint),
                            color = Tokens.Ink,
                            style = Tokens.Caps.copy(fontSize = 8.sp, lineHeight = 10.sp, textAlign = TextAlign.Center),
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
            AppIconButton(Glyph.Back, stringResource(R.string.back), onBack, background = buttonBg, border = buttonBorder)
            Spacer(Modifier.weight(1f))
            AppIconButton(Glyph.Edit, stringResource(R.string.edit), onEdit, background = buttonBg, border = buttonBorder)
            Box {
                AppIconButton(Glyph.More, stringResource(R.string.detail_more), { onMenuOpen(true) }, background = buttonBg, border = buttonBorder)
                AppDropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpen(false) }) {
                    AppMenuItem(stringResource(R.string.delete), icon = Glyph.Trash, onClick = { onMenuOpen(false); onDelete() })
                }
            }
        }
        if (soft) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                    .background(Tokens.Background, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
            )
        } else {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(Tokens.Ink))
        }
    }
}

/**
 * Una bollicina della copertina: posizione in frazioni della copertina, raggio in dp per la copertina
 * morbida, lato in "pixel" da 2 dp per quella a pixel. [fizz]: c'è anche sul frizzante.
 * Restano ai lati, lontane dalla foto al centro e dai pulsanti in alto.
 */
private class Bubble(val x: Float, val y: Float, val radius: Float, val pixels: Int, val fizz: Boolean = false)

private val Bubbles = listOf(
    Bubble(0.09f, 0.70f, 5f, 3), Bubble(0.15f, 0.50f, 3f, 2, fizz = true), Bubble(0.18f, 0.80f, 7f, 4, fizz = true),
    Bubble(0.10f, 0.33f, 2.5f, 1), Bubble(0.25f, 0.65f, 2f, 1, fizz = true), Bubble(0.77f, 0.40f, 4f, 2),
    Bubble(0.85f, 0.67f, 6f, 4, fizz = true), Bubble(0.80f, 0.83f, 3f, 2, fizz = true), Bubble(0.90f, 0.53f, 2.5f, 1, fizz = true),
    Bubble(0.73f, 0.75f, 2f, 1),
    // Solo spumante: catene di bollicine più fitte che salgono ai lati.
    Bubble(0.12f, 0.58f, 2f, 1), Bubble(0.16f, 0.40f, 3.5f, 2), Bubble(0.20f, 0.30f, 2f, 1), Bubble(0.06f, 0.48f, 1.5f, 1),
    Bubble(0.82f, 0.47f, 2.5f, 1), Bubble(0.88f, 0.34f, 3.5f, 2), Bubble(0.92f, 0.75f, 2f, 1), Bubble(0.70f, 0.58f, 1.5f, 1),
)

/** Frizzante: poche bollicine, più piccole. Spumante: tutte. */
private fun bubblesFor(style: WineStyle): List<Pair<Bubble, Float>> =
    if (style == WineStyle.FRIZZANTE) Bubbles.filter { it.fizz }.map { it to 0.6f } else Bubbles.map { it to 1f }

/** Bollicine leggere sulla copertina morbida: bianche sui colori scuri, nel colore dei decori sui chiari. */
@Composable
private fun Perlage(style: WineStyle, tc: WineTypeColors, modifier: Modifier) {
    val light = tc.top.luminance() >= 0.5f
    val fill = if (light) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.18f)
    val ring = if (light) tc.accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.75f)
    Canvas(modifier) {
        for ((b, scale) in bubblesFor(style)) {
            val c = Offset(size.width * b.x, size.height * b.y)
            val rp = (b.radius * scale).dp.toPx().coerceAtLeast(1.5.dp.toPx())
            drawCircle(fill, rp, c)
            drawCircle(ring, rp, c, style = Stroke(1.dp.toPx()))
        }
    }
}

/**
 * Perlage a pixel per la copertina piatta: bollicine come anelli squadrati e quadratini pieni,
 * allineati a una griglia di 2 dp. Stesse posizioni di [Perlage].
 */
@Composable
private fun PixelPerlage(style: WineStyle, tc: WineTypeColors, modifier: Modifier) {
    Canvas(modifier) {
        // Lato in "pixel" da 2 dp: 1-2 = quadratino pieno, 3 o più = anello senza angoli (cerchio pixel).
        val px = floor(2.dp.toPx()).coerceAtLeast(1f)
        val ring = tc.accent.copy(alpha = 0.55f)
        val shine = Color.White.copy(alpha = 0.45f)
        for ((b, scale) in bubblesFor(style)) {
            val n = if (scale < 1f) minOf(b.pixels, 2) else b.pixels
            val side = n * px
            val left = floor(size.width * b.x / px) * px - floor(n / 2f) * px
            val top = floor(size.height * b.y / px) * px - floor(n / 2f) * px
            if (n <= 2) {
                drawRect(ring, Offset(left, top), Size(side, side))
            } else {
                // Interno appena più chiaro, anello in quattro lati, riflesso in alto a sinistra.
                drawRect(shine.copy(alpha = 0.25f), Offset(left + px, top + px), Size(side - 2 * px, side - 2 * px))
                drawRect(ring, Offset(left + px, top), Size(side - 2 * px, px))
                drawRect(ring, Offset(left + px, top + side - px), Size(side - 2 * px, px))
                drawRect(ring, Offset(left, top + px), Size(px, side - 2 * px))
                drawRect(ring, Offset(left + side - px, top + px), Size(px, side - 2 * px))
                drawRect(shine, Offset(left + px, top + px), Size(px, px))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WineHeader(wine: WineEntity, state: WineDetailUiState, modifier: Modifier = Modifier) {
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
        val grapes = wine.grapes.split(',', ';', '/').map { it.trim() }.filter { it.isNotEmpty() }
        if (wine.color != null || wine.style != null || grapes.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                wine.color?.let { AppTag(wineColorLabel(it)) }
                wine.style?.let { AppTag(wineStyleLabel(it)) }
                grapes.forEach { AppTag(it) }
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
            Text(wine.notes, style = Tokens.Review.copy(fontSize = 15.sp, lineHeight = 22.sp), modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VintageCard(
    v: VintageUi,
    color: WineColor?,
    cellars: List<CellarEntity>,
    layouts: Map<String, CellarLayout>,
    onAddBottles: (cellarId: String, quantity: Int, unitPriceCents: Long?, slots: List<Slot>) -> Unit,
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
    AppCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(2.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        // Testata bordeaux scuro: anno in oro, media, cestino.
        Row(
            Modifier.fillMaxWidth().background(Tokens.PrimaryDark).padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(year, style = Tokens.Number.copy(fontSize = 30.sp, lineHeight = 34.sp, color = Tokens.AccentOnDark))
            Box(Modifier.weight(1f)) {
                v.avgHalves?.let {
                    CapsText(
                        stringResource(R.string.detail_average, formatStars(it / 2.0)),
                        color = Tokens.OnDarkMuted,
                    )
                }
            }
            AppIconButton(Glyph.Trash, stringResource(R.string.delete), { confirmDelete = true }, shadow = 0.dp)
        }
        AppRule()
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            PhotoRow(v.photos, color, onOpenPhoto, onDeletePhoto, onAdd = onAddPhoto)
            BottlesRow(v.totalBottles, onClick = { showBottles = true })
            v.tastings.forEachIndexed { i, t ->
                if (i > 0) AppDivider()
                TastingItem(t, descriptors, onClick = { onOpenTasting(t.tasting.id) })
            }
            AppTextButton(stringResource(R.string.tasting_add), onClick = onAddTasting, icon = Glyph.Plus)
        }
    }
    if (showBottles) {
        BottlesDialog(
            title = stringResource(R.string.bottles_title, year),
            cellars = cellars,
            bottles = v.bottles,
            layouts = layouts,
            vintageId = v.vintage.id,
            color = color,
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
            .frame(Tokens.Background)
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlyphIcon(Glyph.Bottle, null, tint = Tokens.Primary)
        Text(
            stringResource(R.string.cellar_in_cellar),
            style = Tokens.ItemTitle.copy(fontSize = 17.sp),
            modifier = Modifier.weight(1f),
        )
        if (total > 0) {
            Text(
                pluralStringResource(R.plurals.bottles, total, total),
                style = Tokens.ItemTitle.copy(fontSize = 17.sp, color = Tokens.Primary),
            )
        } else {
            Text(stringResource(R.string.cellar_none_here), style = Tokens.BodySmall.copy(color = Tokens.Muted))
        }
        GlyphIcon(Glyph.ChevRight, null, size = 12.dp, tint = Tokens.Ink)
    }
}

/** Quadrato crema con sola icona, senza ombra: i pulsanti − e + dei dialoghi. */
@Composable
private fun StepButton(icon: Glyph, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    AppIconButton(icon, description, onClick, background = Tokens.Background, shadow = 0.dp, iconSize = 12.dp, enabled = enabled)
}

/**
 * Uno stepper − / + per ogni cantina: il − toglie subito una bottiglia (se era in un portabottiglie
 * la casella si libera da sola), il + apre [AddBottlesDialog] per indicare quante bottiglie si
 * caricano e quanto sono costate e, se la cantina ha portabottiglie, poi [SlotPickerDialog] per
 * scegliere le caselle. Sotto ogni cantina, le caselle occupate da questa annata.
 */
@Composable
private fun BottlesDialog(
    title: String,
    cellars: List<CellarEntity>,
    bottles: Map<String, Int>,
    layouts: Map<String, CellarLayout>,
    vintageId: String,
    color: WineColor?,
    onAdd: (cellarId: String, quantity: Int, unitPriceCents: Long?, slots: List<Slot>) -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var addingTo by rememberSaveable { mutableStateOf<String?>(null) }
    // Carico in attesa della scelta delle caselle: cantina, quantità, prezzo.
    var pending by remember { mutableStateOf<Triple<String, Int, Long?>?>(null) }
    AppDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.ok),
        onConfirm = onDismiss,
    ) {
        cellars.forEachIndexed { i, c ->
            val qty = bottles[c.id] ?: 0
            if (i > 0) AppDivider()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(c.name, style = Tokens.Body)
                    layouts[c.id]?.let { layout -> PositionsText(layout, vintageId) }
                }
                StepButton(Glyph.Minus, stringResource(R.string.bottles_remove), enabled = qty > 0) { onRemove(c.id) }
                Text("$qty", style = Tokens.Number.copy(fontSize = 22.sp, lineHeight = 26.sp, textAlign = TextAlign.Center), modifier = Modifier.width(28.dp))
                StepButton(Glyph.Plus, stringResource(R.string.bottles_add)) { addingTo = c.id }
            }
        }
    }
    val target = cellars.firstOrNull { it.id == addingTo }
    if (target != null) {
        val layout = layouts[target.id]
        val withRacks = layout != null && layout.racks.any { layout.freeSlots(it.id) > 0 }
        AddBottlesDialog(
            cellarName = target.name,
            choosePosition = withRacks,
            onConfirm = { qty, price -> if (withRacks) pending = Triple(target.id, qty, price) else onAdd(target.id, qty, price, emptyList()) },
            onDismiss = { addingTo = null },
        )
    }
    pending?.let { (cellarId, qty, price) ->
        val layout = layouts[cellarId]
        if (layout != null) {
            SlotPickerDialog(
                layout = layout,
                count = qty,
                color = color,
                confirmLabel = stringResource(R.string.bottles_add_confirm),
                onConfirm = { slots -> onAdd(cellarId, qty, price, slots) },
                onDismiss = { pending = null },
            )
        }
    }
}

/** "Scaffale · R2 C5, R3 C1 · 1 senza posizione": dove stanno le bottiglie di un'annata in una cantina. */
@Composable
private fun PositionsText(layout: CellarLayout, vintageId: String) {
    if (layout.racks.isEmpty()) return
    val slots = layout.slotsOf(vintageId).sortedWith(compareBy({ s -> layout.racks.indexOfFirst { it.id == s.rackId } }, { it.row }, { it.col }))
    val parts = slots.groupBy { it.rackId }.map { (rackId, list) ->
        (layout.rack(rackId)?.name ?: "") + " · " + list.map { slotLabel(it) }.joinToString(", ")
    }.toMutableList()
    val loose = layout.unplaced[vintageId] ?: 0
    if (loose > 0) parts += pluralStringResource(R.plurals.unplaced_count, loose, loose)
    if (parts.isNotEmpty()) Text(parts.joinToString(" — "), style = Tokens.Secondary)
}

/** Carico di bottiglie: quantità (predefinita 1) e prezzo facoltativo per bottiglia. */
@Composable
private fun AddBottlesDialog(
    cellarName: String,
    choosePosition: Boolean,
    onConfirm: (quantity: Int, unitPriceCents: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    var quantity by rememberSaveable { mutableStateOf(1) }
    var priceText by rememberSaveable { mutableStateOf("") }
    val price = parsePriceCents(priceText)
    val priceValid = priceText.isBlank() || price != null
    AppDialog(
        title = stringResource(R.string.bottles_add_title, cellarName),
        onDismiss = onDismiss,
        confirmLabel = stringResource(if (choosePosition) R.string.slot_next else R.string.bottles_add_confirm),
        onConfirm = { onConfirm(quantity, price); onDismiss() },
        confirmEnabled = priceValid,
        dismissLabel = stringResource(R.string.cancel),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CapsText(stringResource(R.string.bottles_quantity), color = Tokens.Ink, modifier = Modifier.weight(1f))
            StepButton(Glyph.Minus, stringResource(R.string.bottles_less), enabled = quantity > 1) { quantity-- }
            Text("$quantity", style = Tokens.Number.copy(fontSize = 26.sp, lineHeight = 30.sp, textAlign = TextAlign.Center), modifier = Modifier.width(36.dp))
            StepButton(Glyph.Plus, stringResource(R.string.bottles_more), enabled = quantity < CellarRepository.MAX_ADD) { quantity++ }
        }
        AppTextField(
            value = priceText,
            onValueChange = { v -> priceText = v.filter { it.isDigit() || it == ',' || it == '.' }.take(9) },
            label = stringResource(R.string.bottles_price),
            suffix = "€",
            isError = !priceValid,
            supportingText = stringResource(if (priceValid) R.string.bottles_price_help else R.string.bottles_price_invalid),
            background = Tokens.Field,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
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
    color: WineColor?,
    onOpenPhoto: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: ((android.net.Uri) -> Unit)?,
) {
    var toDelete by remember { mutableStateOf<String?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(photos, key = { it.id }) { p ->
            PhotoThumb(p.sha256, size = 88.dp, color = color, onClick = { onOpenPhoto(p.sha256) }, onLongClick = { toDelete = p.id })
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
                .dashedFrame(Tokens.Ink, dash = 4.dp, gap = 3.dp, background = Tokens.Background)
                .clickable { open = true },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            GlyphIcon(Glyph.Camera, null, tint = Tokens.Primary)
            CapsText(
                stringResource(R.string.photo_add),
                color = Tokens.Primary,
                style = Tokens.Caps.copy(fontSize = 9.sp, lineHeight = 11.sp, textAlign = TextAlign.Center),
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
                labels.forEach { l -> AppTag(l) }
            }
        }
        if (t.tasting.review.isNotBlank()) Text(t.tasting.review, style = Tokens.Body.copy(fontSize = 15.sp, lineHeight = 22.sp))
        if (t.tasting.place.isNotBlank()) CapsText(t.tasting.place)
    }
}


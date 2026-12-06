package app.chevino.ui.wine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Liquor
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.WineBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.data.db.CellarEntity
import app.chevino.core.data.db.DescriptorEntity
import app.chevino.core.data.db.PhotoEntity
import app.chevino.core.data.db.TastingWithContext
import app.chevino.core.data.db.WineEntity
import app.chevino.core.data.repo.CellarRepository
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.PhotoSourceMenu
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.YearDialog
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.rememberPhotoPicker
import app.chevino.ui.common.wineTypeLabel
import app.chevino.ui.common.yearLabel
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    IconButton(onClick = { onEdit(wine.id) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit)) }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Outlined.MoreVert, null) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.delete)) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                                onClick = { menuOpen = false; confirmDeleteWine = true },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onAddTasting(wine.id, state.vintages.firstOrNull()?.vintage?.id) },
                icon = { Icon(Icons.Outlined.WineBar, null) },
                text = { Text(stringResource(R.string.tasting_add)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { WineHeader(wine, state) }
            if (state.winePhotos.isNotEmpty()) {
                item {
                    PhotoRow(state.winePhotos, onOpenPhoto, onDelete = viewModel::deletePhoto, onAdd = null)
                }
            }
            if (state.vintages.isEmpty()) {
                item {
                    Text(stringResource(R.string.vintage_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(state.vintages, key = { it.vintage.id }) { v ->
                VintageCard(
                    v = v,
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
                )
            }
            item {
                OutlinedButton(onClick = { showYearDialog = true }) { Text(stringResource(R.string.vintage_add)) }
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
private fun WineHeader(wine: WineEntity, state: WineDetailUiState) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (wine.name.isNotBlank() && wine.producer.isNotBlank()) {
            Text(wine.producer, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Text(wine.name.ifBlank { wine.producer }, style = MaterialTheme.typography.headlineMedium)
        val place = listOf(wine.denomination, wine.region, wine.country).filter { it.isNotBlank() }.joinToString(" · ")
        if (place.isNotEmpty()) Text(place, style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            wine.type?.let { SuggestionChip(onClick = {}, label = { Text(wineTypeLabel(it)) }) }
            if (wine.grapes.isNotBlank()) SuggestionChip(onClick = {}, label = { Text(wine.grapes) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.avgHalves != null) {
                RatingStars(state.avgHalves, size = 20.dp)
                Text(
                    "  ·  " + pluralStringResource(R.plurals.tastings_count, state.tastingCount, state.tastingCount),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(stringResource(R.string.no_tastings), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (wine.notes.isNotBlank()) Text(wine.notes, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun VintageCard(
    v: VintageUi,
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
) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showBottles by rememberSaveable { mutableStateOf(false) }
    val year = yearLabel(v.vintage.year)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(year, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.size(12.dp))
                v.avgHalves?.let { RatingStars(it) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
            }
            PhotoRow(v.photos, onOpenPhoto, onDeletePhoto, onAdd = onAddPhoto)
            BottlesRow(v.totalBottles, onClick = { showBottles = true })
            if (v.tastings.isNotEmpty()) {
                v.tastings.forEachIndexed { i, t ->
                    if (i > 0) HorizontalDivider()
                    TastingItem(t, descriptors, onClick = { onOpenTasting(t.tasting.id) })
                }
            }
            TextButton(onClick = onAddTasting) { Text(stringResource(R.string.tasting_add)) }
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Liquor, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(8.dp))
        Text(stringResource(R.string.cellar_in_cellar), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            if (total > 0) pluralStringResource(R.plurals.bottles, total, total) else stringResource(R.string.cellar_none_here),
            style = MaterialTheme.typography.bodyMedium,
            color = if (total > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                cellars.forEach { c ->
                    val qty = bottles[c.id] ?: 0
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.name, modifier = Modifier.weight(1f))
                        IconButton(enabled = qty > 0, onClick = { onRemove(c.id) }) {
                            Icon(Icons.Outlined.Remove, stringResource(R.string.bottles_remove))
                        }
                        Text("$qty", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { addingTo = c.id }) {
                            Icon(Icons.Outlined.Add, stringResource(R.string.bottles_add))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok)) } },
    )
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bottles_add_title, cellarName)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.bottles_quantity), modifier = Modifier.weight(1f))
                    IconButton(enabled = quantity > 1, onClick = { quantity-- }) {
                        Icon(Icons.Outlined.Remove, stringResource(R.string.bottles_less))
                    }
                    Text("$quantity", style = MaterialTheme.typography.titleMedium)
                    IconButton(enabled = quantity < CellarRepository.MAX_ADD, onClick = { quantity++ }) {
                        Icon(Icons.Outlined.Add, stringResource(R.string.bottles_more))
                    }
                }
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { v -> priceText = v.filter { it.isDigit() || it == ',' || it == '.' }.take(9) },
                    label = { Text(stringResource(R.string.bottles_price)) },
                    suffix = { Text("€") },
                    singleLine = true,
                    isError = !priceValid,
                    supportingText = {
                        Text(stringResource(if (priceValid) R.string.bottles_price_help else R.string.bottles_price_invalid))
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                // Qui in futuro: posizione in cantina (CellarMovementEntity.location).
            }
        },
        confirmButton = {
            TextButton(enabled = priceValid, onClick = { onConfirm(quantity, price); onDismiss() }) {
                Text(stringResource(R.string.bottles_add_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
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
    onOpenPhoto: (String) -> Unit,
    onDelete: (String) -> Unit,
    onAdd: ((android.net.Uri) -> Unit)?,
) {
    var toDelete by remember { mutableStateOf<String?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(photos, key = { it.id }) { p ->
            PhotoThumb(p.sha256, size = 88.dp, onClick = { onOpenPhoto(p.sha256) }, onLongClick = { toDelete = p.id })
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

@Composable
private fun AddPhotoButton(onPicked: (android.net.Uri) -> Unit) {
    val picker = rememberPhotoPicker(onPicked)
    var open by remember { mutableStateOf(false) }
    Box {
        Card(
            onClick = { open = true },
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.size(88.dp),
        ) {
            Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AddAPhoto, stringResource(R.string.photo_add))
            }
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RatingStars(t.tasting.ratingHalves.toDouble())
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.tasting_by, author, date),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val labels = t.tasting.descriptorIds.mapNotNull { id -> descriptors[id]?.let { d -> if (it) d.labelIt else d.labelEn } }
        if (labels.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.forEach { l -> AssistChip(onClick = onClick, label = { Text(l, style = MaterialTheme.typography.labelSmall) }) }
            }
        }
        if (t.tasting.review.isNotBlank()) Text(t.tasting.review, style = MaterialTheme.typography.bodyMedium)
        if (t.tasting.place.isNotBlank()) {
            Text(t.tasting.place, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

package app.chevino.ui.wine

import androidx.compose.foundation.background
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Slot
import app.chevino.ui.common.AppRule
import app.chevino.ui.common.dashedFrame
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.ui.common.mediumDate
import app.chevino.core.model.TastingId
import app.chevino.core.model.Price
import app.chevino.core.model.PhotoId
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.DescriptorId
import app.chevino.core.model.CellarId
import app.chevino.core.model.Cellar
import app.chevino.core.model.Descriptor
import app.chevino.core.model.Photo
import app.chevino.core.model.TastingEntry
import app.chevino.core.model.WineColor
import app.chevino.core.model.Wine
import app.chevino.ui.common.AppDropdownMenu
import app.chevino.ui.common.AppMenuItem
import androidx.compose.ui.platform.LocalContext
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.ConfirmDialog
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.PhotoSourceMenu
import app.chevino.ui.common.PhotoThumb
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppTag
import app.chevino.ui.common.AppTextButton
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.RatingStars
import app.chevino.ui.common.formatStars
import app.chevino.ui.common.isItalian
import app.chevino.ui.common.frame
import app.chevino.ui.common.rememberPhotoPicker
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Tokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VintageCard(
    v: VintageUi,
    color: WineColor?,
    cellars: List<Cellar>,
    layouts: Map<CellarId, CellarLayout>,
    onAddBottles: (cellarId: CellarId, quantity: Int, price: Price?, slots: List<Slot>) -> Unit,
    onRemoveBottle: (CellarId) -> Unit,
    descriptors: Map<DescriptorId, Descriptor>,
    onOpenPhoto: (PhotoHash) -> Unit,
    onAddPhoto: (android.net.Uri) -> Unit,
    onDeletePhoto: (PhotoId) -> Unit,
    onDeleteVintage: () -> Unit,
    onAddTasting: () -> Unit,
    onOpenTasting: (TastingId) -> Unit,
    wine: Wine,
    onPriceSearchFailed: () -> Unit,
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
                v.average?.let {
                    CapsText(
                        stringResource(R.string.detail_average, formatStars(it.stars)),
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
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AppTextButton(stringResource(R.string.tasting_add), onClick = onAddTasting, icon = Glyph.Plus)
                PriceSearchButton(wine, v.vintage.year, onPriceSearchFailed)
            }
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
internal fun BottlesRow(total: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .frame(Tokens.Background)
            .clickable(onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlyphIcon(Glyph.Bottle, null, tint = Tokens.Primary)
        // Il titolo resta su una riga; con caratteri grandi va a capo il testo a destra.
        Text(
            stringResource(R.string.cellar_in_cellar),
            style = Tokens.ItemTitle.copy(fontSize = 17.sp),
            maxLines = 1,
            softWrap = false,
        )
        if (total > 0) {
            Text(
                pluralStringResource(R.plurals.bottles, total, total),
                style = Tokens.ItemTitle.copy(fontSize = 17.sp, color = Tokens.Primary, textAlign = TextAlign.End),
                modifier = Modifier.weight(1f),
            )
        } else {
            Text(
                stringResource(R.string.cellar_none_here),
                style = Tokens.BodySmall.copy(color = Tokens.Muted, textAlign = TextAlign.End),
                modifier = Modifier.weight(1f),
            )
        }
        GlyphIcon(Glyph.ChevRight, null, size = 12.dp, tint = Tokens.Ink)
    }
}

/** Quadrato crema con sola icona, senza ombra: i pulsanti − e + dei dialoghi. */
@Composable
internal fun StepButton(icon: Glyph, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    AppIconButton(icon, description, onClick, background = Tokens.Background, shadow = 0.dp, iconSize = 12.dp, enabled = enabled)
}


@Composable
internal fun PhotoRow(
    photos: List<Photo>,
    color: WineColor?,
    onOpenPhoto: (PhotoHash) -> Unit,
    onDelete: (PhotoId) -> Unit,
    onAdd: ((android.net.Uri) -> Unit)?,
) {
    var toDelete by remember { mutableStateOf<PhotoId?>(null) }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(photos, key = { it.id.value }) { p ->
            PhotoThumb(p.hash, size = 88.dp, color = color, onClick = { onOpenPhoto(p.hash) }, onLongClick = { toDelete = p.id })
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
internal fun AddPhotoButton(onPicked: (android.net.Uri) -> Unit) {
    val picker = rememberPhotoPicker(onPicked)
    var open by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .size(88.dp)
                .dashedFrame(Tokens.Ink, dash = 4.dp, gap = 3.dp, background = Tokens.Background)
                .clickable { open = true }
                // Margine interno: la scritta va a capo invece di toccare il tratteggio.
                .padding(horizontal = 6.dp),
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
internal fun TastingItem(t: TastingEntry, descriptors: Map<DescriptorId, Descriptor>, onClick: () -> Unit) {
    val it = isItalian()
    val date = mediumDate(t.tasting.date)
    val author = t.authorName ?: stringResource(R.string.author_unknown)
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RatingStars(t.tasting.rating.halves.toDouble())
            Spacer(Modifier.weight(1f))
            CapsText(stringResource(R.string.tasting_by, author, date), maxLines = 1)
        }
        val labels = t.tasting.descriptorIds.mapNotNull { id -> descriptors[id]?.label(it) }
        if (labels.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                labels.forEach { l -> AppTag(l) }
            }
        }
        if (t.tasting.review.isNotBlank()) Text(t.tasting.review, style = Tokens.Body.copy(fontSize = 15.sp, lineHeight = 22.sp))
        if (t.tasting.place.isNotBlank()) CapsText(t.tasting.place)
    }
}

/** "Cerca prezzo": un menu di siti; quello scelto si apre nel browser con vino e annata. */
@Composable
private fun PriceSearchButton(wine: Wine, year: Int?, onFailed: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Box {
        AppTextButton(stringResource(R.string.price_search), onClick = { open = true }, icon = Glyph.Tag)
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            PriceSite.entries.forEach { site ->
                AppMenuItem(site.label, onClick = {
                    open = false
                    if (!openInBrowser(context, site.url(wine, year))) onFailed()
                })
            }
        }
    }
}

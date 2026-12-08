package app.chevino.ui.cellar

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Slot
import app.chevino.core.model.SlotStock
import app.chevino.core.model.VintageId
import app.chevino.core.model.WineId
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.AppTextButton
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.InfoCard
import app.chevino.ui.common.frame
import app.chevino.ui.common.yearLabel
import app.chevino.ui.theme.Tokens

/** Nome del vino e annata di una riga di giacenza. */
@Composable
private fun wineTitle(r: SlotStock): String = r.name.ifBlank { r.producer } + " · " + yearLabel(r.year)

/**
 * I portabottiglie di una cantina disegnati come griglie. Toccando una bottiglia compare la sua
 * scheda (apri il vino, sposta, togli dalla griglia); le bottiglie senza posizione si collocano dal
 * riquadro in cima.
 */
@Composable
internal fun RacksView(
    layout: CellarLayout,
    onOpenWine: (WineId) -> Unit,
    onMove: (vintageId: VintageId, from: Slot, to: Slot?) -> Unit,
    onPlace: (vintageId: VintageId, to: Slot) -> Unit,
) {
    var focused by remember { mutableStateOf<Slot?>(null) }
    var moving by remember { mutableStateOf<Pair<Slot, SlotStock>?>(null) }
    var placing by remember { mutableStateOf<VintageId?>(null) }
    var showUnplaced by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (layout.unplacedTotal > 0) {
            item(key = "unplaced") {
                Row(
                    Modifier.fillMaxWidth().frame(Tokens.SurfaceAlt).clickable { showUnplaced = true }.heightIn(min = 52.dp).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlyphIcon(Glyph.Bottle, null, tint = Tokens.Primary)
                    Text(
                        pluralStringResource(R.plurals.unplaced_count, layout.unplacedTotal, layout.unplacedTotal),
                        style = Tokens.BodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    CapsText(stringResource(R.string.slot_place), color = Tokens.Primary)
                    GlyphIcon(Glyph.ChevRight, null, size = 12.dp, tint = Tokens.Ink)
                }
            }
        }
        items(layout.racks, key = { it.id.value }) { rack ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(rack.name, style = Tokens.Section.copy(fontSize = 19.sp), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val total = rack.rows * rack.cols
                    CapsText(stringResource(R.string.rack_fill, total - layout.freeSlots(rack.id), total))
                }
                RackGrid(
                    rack = rack,
                    layout = layout,
                    focused = focused?.takeIf { it.rackId == rack.id },
                    onSlotClick = { s -> focused = if (focused == s || layout.occupants[s].isNullOrEmpty()) null else s },
                )
                val slot = focused?.takeIf { it.rackId == rack.id }
                val occupants = slot?.let { layout.occupants[it] }.orEmpty()
                if (slot != null && occupants.isNotEmpty()) {
                    SlotPanel(
                        slot = slot,
                        occupants = occupants,
                        conflict = layout.isConflict(slot),
                        onOpen = { onOpenWine(it.wineId) },
                        onMove = { moving = slot to it },
                        onUnplace = {
                            onMove(it.vintageId, slot, null)
                            focused = null
                        },
                    )
                }
            }
        }
    }

    if (showUnplaced) {
        AppDialog(
            title = stringResource(R.string.unplaced_title),
            onDismiss = { showUnplaced = false },
            confirmLabel = stringResource(R.string.ok),
            onConfirm = { showUnplaced = false },
        ) {
            layout.unplaced.entries.forEachIndexed { i, (vintageId, n) ->
                val info = layout.vintageInfo[vintageId] ?: return@forEachIndexed
                if (i > 0) AppDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(wineTitle(info), style = Tokens.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("×$n", style = Tokens.Secondary)
                    }
                    AppTextButton(stringResource(R.string.slot_place), onClick = { placing = vintageId }, enabled = layout.racks.any { layout.freeSlots(it.id) > 0 })
                }
            }
        }
    }
    placing?.let { vintageId ->
        SlotPickerDialog(
            layout = layout,
            count = 1,
            color = layout.vintageInfo[vintageId]?.color,
            confirmLabel = stringResource(R.string.slot_place),
            requireAll = true,
            onConfirm = { picked -> picked.firstOrNull()?.let { onPlace(vintageId, it) } },
            onDismiss = { placing = null },
        )
    }
    moving?.let { (from, row) ->
        SlotPickerDialog(
            layout = layout,
            count = 1,
            color = row.color,
            confirmLabel = stringResource(R.string.slot_move),
            requireAll = true,
            from = from,
            onConfirm = { picked ->
                picked.firstOrNull()?.let {
                    onMove(row.vintageId, from, it)
                    focused = it
                }
            },
            onDismiss = { moving = null },
        )
    }
}

/** Scheda della casella toccata: vino (o vini, se in conflitto) e azioni. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SlotPanel(
    slot: Slot,
    occupants: List<SlotStock>,
    conflict: Boolean,
    onOpen: (SlotStock) -> Unit,
    onMove: (SlotStock) -> Unit,
    onUnplace: (SlotStock) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().frame(Tokens.Surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CapsText(slotLabel(slot), color = Tokens.AccentText)
        if (conflict) InfoCard(Glyph.Alert, stringResource(R.string.slot_conflict), iconTint = Tokens.Error)
        occupants.forEachIndexed { i, r ->
            if (i > 0) AppDivider()
            Text(wineTitle(r), style = Tokens.ItemTitle.copy(fontSize = 18.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (r.name.isNotBlank() && r.producer.isNotBlank()) Text(r.producer, style = Tokens.Secondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AppTextButton(stringResource(R.string.slot_open), onClick = { onOpen(r) }, icon = Glyph.ChevRight)
                AppTextButton(stringResource(R.string.slot_move), onClick = { onMove(r) }, icon = Glyph.Swap)
                AppTextButton(stringResource(R.string.slot_unplace), onClick = { onUnplace(r) }, icon = Glyph.Minus)
            }
        }
    }
}

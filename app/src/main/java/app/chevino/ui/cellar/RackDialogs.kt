package app.chevino.ui.cellar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.Cellar
import app.chevino.core.model.CellarId
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Rack
import app.chevino.core.model.RackId
import app.chevino.core.model.Slot
import app.chevino.core.model.WineColor
import app.chevino.ui.common.AppChip
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.Glyph
import app.chevino.ui.theme.Tokens

/** Etichetta di una casella per l'utente: "R2 C5" (righe e colonne contate da 1). */
@Composable
fun slotLabel(slot: Slot): String = stringResource(R.string.slot_label, slot.row + 1, slot.col + 1)

/** "Scaffale · R2 C5" */
@Composable
fun slotFullLabel(layout: CellarLayout, slot: Slot): String =
    listOfNotNull(layout.rack(slot.rackId)?.name, slotLabel(slot)).joinToString(" · ")

/** − valore + (quadrati crema senza ombra, come nei dialoghi delle bottiglie). */
@Composable
fun Stepper(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
    min: Int,
    max: Int,
    lessDescription: String,
    moreDescription: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CapsText(label, color = Tokens.Ink, modifier = Modifier.weight(1f))
        AppIconButton(Glyph.Minus, lessDescription, { onChange(value - 1) }, background = Tokens.Background, shadow = 0.dp, iconSize = 12.dp, enabled = value > min)
        Text(
            "$value",
            style = Tokens.Number.copy(fontSize = 24.sp, lineHeight = 28.sp, textAlign = TextAlign.Center),
            modifier = Modifier.width(36.dp),
        )
        AppIconButton(Glyph.Plus, moreDescription, { onChange(value + 1) }, background = Tokens.Background, shadow = 0.dp, iconSize = 12.dp, enabled = value < max)
    }
}

/**
 * Scelta grafica delle caselle libere. [count] = quante bottiglie collocare al massimo.
 * Con [requireAll] (spostare o collocare una bottiglia) bisogna sceglierle tutte; altrimenti
 * (carico) quelle non scelte restano senza posizione.
 */
@Composable
fun SlotPickerDialog(
    layout: CellarLayout,
    count: Int,
    color: WineColor?,
    confirmLabel: String,
    onConfirm: (List<Slot>) -> Unit,
    onDismiss: () -> Unit,
    requireAll: Boolean = false,
    /** Casella di partenza (spostamento): resta evidenziata. */
    from: Slot? = null,
) {
    val racks = layout.racks
    // Si salva l'id come testo: una value class non entra nel Bundle dello stato salvato.
    var rackKey by rememberSaveable { mutableStateOf((racks.firstOrNull { layout.freeSlots(it.id) > 0 } ?: racks.firstOrNull())?.id?.value) }
    var picked by remember { mutableStateOf(listOf<Slot>()) }
    val rack = racks.firstOrNull { it.id.value == rackKey } ?: racks.firstOrNull()
    val one = count == 1

    AppDialog(
        title = stringResource(if (one) R.string.slot_pick_one_title else R.string.slot_pick_title),
        onDismiss = onDismiss,
        confirmLabel = confirmLabel,
        onConfirm = { onConfirm(picked); onDismiss() },
        confirmEnabled = !requireAll || picked.size == count,
        dismissLabel = stringResource(R.string.cancel),
    ) {
        Text(
            stringResource(if (one) R.string.slot_pick_one_help else R.string.slot_pick_help),
            style = Tokens.Secondary,
        )
        if (racks.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(racks, key = { it.id.value }) { r ->
                    val n = picked.count { it.rackId == r.id }
                    AppChip(
                        text = if (n > 0) "${r.name} · $n" else r.name,
                        selected = r.id == rack?.id,
                        onClick = { rackKey = r.id.value },
                        small = true,
                    )
                }
            }
        }
        if (rack != null) {
            Box(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                RackGrid(
                    rack = rack,
                    layout = layout,
                    selected = picked.toSet(),
                    selectedColor = color,
                    focused = from?.takeIf { it.rackId == rack.id },
                    freeTappable = true,
                    onSlotClick = { s ->
                        picked = when {
                            s in picked -> picked - s
                            !layout.isFree(s) -> picked
                            one -> listOf(s)
                            picked.size < count -> picked + s
                            else -> picked
                        }
                    },
                )
            }
            if (layout.freeSlots(rack.id) == 0) {
                Text(stringResource(R.string.slot_full), style = Tokens.Secondary.copy(color = Tokens.Error))
            }
        }
        if (!one) {
            CapsText(stringResource(R.string.slot_picked, picked.size, count), color = Tokens.AccentText)
        }
    }
}

/**
 * Nuovo portabottiglie ([rack] null) o modifica: nome, righe e colonne con anteprima. Non si può
 * scendere sotto le bottiglie già collocate ([layout]).
 */
@Composable
fun RackDialog(
    cellarId: CellarId,
    rack: Rack?,
    layout: CellarLayout,
    defaultName: String,
    onConfirm: (name: String, rows: Int, cols: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(rack?.name ?: defaultName) }
    var rows by rememberSaveable { mutableStateOf(rack?.rows ?: 4) }
    var cols by rememberSaveable { mutableStateOf(rack?.cols ?: 6) }
    val (minRows, minCols) = if (rack != null) layout.minSize(rack.id) else 1 to 1
    val preview = (rack ?: Rack(RackId("preview"), cellarId, name, rows, cols))
        .copy(name = name, rows = rows, cols = cols)
    val max = Rack.MAX_SIDE

    AppDialog(
        title = stringResource(if (rack == null) R.string.rack_new else R.string.rack_edit),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.save),
        onConfirm = { onConfirm(name, rows, cols); onDismiss() },
        confirmEnabled = name.isNotBlank(),
        dismissLabel = stringResource(R.string.cancel),
    ) {
        AppTextField(
            value = name,
            onValueChange = { name = it.take(Cellar.MAX_NAME) },
            label = stringResource(R.string.rack_name),
            background = Tokens.Field,
            modifier = Modifier.fillMaxWidth(),
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Stepper(stringResource(R.string.rack_rows), rows, { rows = it }, minRows, max, stringResource(R.string.rack_less), stringResource(R.string.rack_more))
            Stepper(stringResource(R.string.rack_cols), cols, { cols = it }, minCols, max, stringResource(R.string.rack_less), stringResource(R.string.rack_more))
        }
        if (rack != null && (minRows > 1 || minCols > 1)) {
            Text(stringResource(R.string.rack_min_size), style = Tokens.Secondary)
        }
        Box(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            RackGrid(preview, layout, maxCell = 32.dp, minCell = 24.dp)
        }
    }
}

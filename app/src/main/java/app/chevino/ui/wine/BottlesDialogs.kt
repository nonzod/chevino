package app.chevino.ui.wine

import androidx.compose.foundation.background
import app.chevino.core.model.CellarLayout
import app.chevino.core.model.Slot
import app.chevino.ui.cellar.SlotPickerDialog
import app.chevino.ui.cellar.slotLabel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.VintageId
import app.chevino.core.model.Price
import app.chevino.core.model.CellarId
import app.chevino.core.model.Bottles
import app.chevino.core.model.Cellar
import app.chevino.core.model.WineColor
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.Glyph
import app.chevino.ui.theme.Tokens

/**
 * Uno stepper − / + per ogni cantina: il − toglie subito una bottiglia (se era in un portabottiglie
 * la casella si libera da sola), il + apre [AddBottlesDialog] per indicare quante bottiglie si
 * caricano e quanto sono costate e, se la cantina ha portabottiglie, poi [SlotPickerDialog] per
 * scegliere le caselle. Sotto ogni cantina, le caselle occupate da questa annata.
 */
@Composable
internal fun BottlesDialog(
    title: String,
    cellars: List<Cellar>,
    bottles: Map<CellarId, Int>,
    layouts: Map<CellarId, CellarLayout>,
    vintageId: VintageId,
    color: WineColor?,
    onAdd: (cellarId: CellarId, quantity: Int, price: Price?, slots: List<Slot>) -> Unit,
    onRemove: (CellarId) -> Unit,
    onDismiss: () -> Unit,
) {
    // Id come testo: una value class non entra nel Bundle dello stato salvato.
    var addingTo by rememberSaveable { mutableStateOf<String?>(null) }
    // Carico in attesa della scelta delle caselle: cantina, quantità, prezzo.
    var pending by remember { mutableStateOf<Triple<CellarId, Int, Price?>?>(null) }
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
                StepButton(Glyph.Plus, stringResource(R.string.bottles_add)) { addingTo = c.id.value }
            }
        }
    }
    val target = cellars.firstOrNull { it.id.value == addingTo }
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
internal fun PositionsText(layout: CellarLayout, vintageId: VintageId) {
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
internal fun AddBottlesDialog(
    cellarName: String,
    choosePosition: Boolean,
    onConfirm: (quantity: Int, price: Price?) -> Unit,
    onDismiss: () -> Unit,
) {
    var quantity by rememberSaveable { mutableStateOf(1) }
    var priceText by rememberSaveable { mutableStateOf("") }
    val price = remember(priceText) { Price.parse(priceText) }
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
            StepButton(Glyph.Plus, stringResource(R.string.bottles_more), enabled = quantity < Bottles.MAX_ADD) { quantity++ }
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

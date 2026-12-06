package app.chevino.ui.scan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import app.chevino.R
import app.chevino.core.model.WineType
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.DottedDivider
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelButtonStyle
import app.chevino.ui.common.PixelCheckbox
import app.chevino.ui.common.PixelDropdownMenu
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelMenuItem
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.common.wineTypeLabel
import app.chevino.ui.theme.Px
import kotlinx.coroutines.delay

@Composable
fun fieldLabel(field: DraftField): String = stringResource(
    when (field) {
        DraftField.PRODUCER -> R.string.wine_producer
        DraftField.NAME -> R.string.wine_name
        DraftField.DENOMINATION -> R.string.field_denomination
        DraftField.REGION -> R.string.wine_region
        DraftField.COUNTRY -> R.string.wine_country
        DraftField.TYPE -> R.string.wine_type
        DraftField.GRAPES -> R.string.wine_grapes
        DraftField.YEAR -> R.string.field_vintage
        DraftField.NOTES -> R.string.wine_notes
    },
)

@Composable
private fun displayValue(field: DraftField, value: String): String = when {
    value.isBlank() -> stringResource(R.string.scan_empty_value)
    field == DraftField.TYPE -> runCatching { WineType.valueOf(value) }.getOrNull()?.let { wineTypeLabel(it) } ?: value
    else -> value
}

/** Pulsante "Verifica con l'AI" e, dopo la verifica, le correzioni proposte da accettare campo per campo. */
@Composable
fun AiValidation(state: ScanUiState, viewModel: ScanViewModel) {
    when (val v = state.validation) {
        Validation.Idle, Validation.Failed, Validation.Confirmed -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PixelButton(stringResource(R.string.scan_validate_ai), onClick = viewModel::validateWithAi, icon = PxIcon.Sparkle, style = PixelButtonStyle.Ghost)
            val note = when (v) {
                Validation.Failed -> stringResource(R.string.scan_validate_failed)
                Validation.Confirmed -> stringResource(R.string.scan_validate_confirmed)
                else -> stringResource(R.string.scan_validate_help)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (v == Validation.Confirmed) PixelIcon(PxIcon.Check, null, size = 12.dp, tint = Px.Bordeaux)
                if (v == Validation.Failed) PixelIcon(PxIcon.Alert, null, size = 12.dp, tint = Px.Error)
                Text(note, style = Px.Secondary.copy(color = if (v == Validation.Failed) Px.Error else Px.Muted))
            }
        }
        Validation.Running -> Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BlocksSpinner()
            Text(stringResource(R.string.scan_validating), Modifier.weight(1f), style = Px.Body)
            PixelButton(stringResource(R.string.cancel), onClick = viewModel::cancelValidation, style = PixelButtonStyle.Ghost, height = 44.dp)
        }
        is Validation.Suggestions -> Column(
            Modifier.padding(end = 4.dp, bottom = 4.dp).fillMaxWidth()
                .pixelFrame(Px.Sand, shadow = 4.dp, shadowColor = Px.Bordeaux).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelIcon(PxIcon.Sparkle, null, size = 12.dp, tint = Px.Bordeaux)
                Text(stringResource(R.string.scan_validate_suggestions), style = Px.ItemTitle.copy(fontSize = 17.sp), modifier = Modifier.weight(1f))
            }
            for (c in v.changes) {
                DottedDivider(color = Color(0xFFB9A27E))
                Row(
                    Modifier.fillMaxWidth().toggleable(c.accepted, role = Role.Checkbox) { viewModel.toggleChange(c.field) },
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PixelCheckbox(c.accepted, null)
                    Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        CapsText(fieldLabel(c.field), color = Px.Ink)
                        Text(
                            displayValue(c.field, c.old),
                            style = Px.BodySmall.copy(color = Px.Muted),
                            textDecoration = if (c.old.isNotBlank()) TextDecoration.LineThrough else null,
                        )
                        Text(displayValue(c.field, c.new), style = Px.Body.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                PixelButton(stringResource(R.string.scan_validate_ignore), onClick = viewModel::dismissChanges, style = PixelButtonStyle.Ghost, height = 44.dp)
                PixelButton(
                    stringResource(R.string.scan_validate_apply), onClick = viewModel::applyChanges,
                    enabled = v.changes.any { it.accepted }, height = 44.dp,
                )
            }
        }
    }
}

/** Indicatore "in corso" a quadratini: uno alla volta si accende. */
@Composable
private fun BlocksSpinner() {
    var on by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            on = (on + 1) % 4
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(4) { i -> Box(Modifier.size(10.dp).pixelFrame(if (i == on) Px.Bordeaux else Px.Paper, borderWidth = 2.dp)) }
    }
}

private val moveTargets = listOf(
    DraftField.PRODUCER, DraftField.NAME, DraftField.DENOMINATION, DraftField.REGION,
    DraftField.COUNTRY, DraftField.GRAPES, DraftField.YEAR, DraftField.NOTES,
)

/** Testi letti sull'etichetta: toccandone uno lo si mette nel campo scelto. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecognizedTexts(state: ScanUiState, viewModel: ScanViewModel) {
    val texts = state.recognizedTexts
    if (texts.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Ornament()
        Text(stringResource(R.string.scan_texts_title), style = Px.Section, modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.scan_texts_help), style = Px.Secondary.copy(fontSize = 14.sp))
        FlowRow(
            Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (t in texts) TextChip(t, usedIn = DraftField.entries.firstOrNull { f -> state.valueOf(f).trim().equals(t, true) }) { target ->
                viewModel.moveText(t, target)
            }
        }
    }
}

@Composable
private fun TextChip(text: String, usedIn: DraftField?, onMove: (DraftField) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val yearLike = remember(text) { Regex("(1[89]|20)\\d{2}").containsMatchIn(text) }
    Box {
        Column(
            Modifier
                .pixelFrame(if (usedIn != null) Px.Cream else Px.Paper, border = if (usedIn != null) Px.Bordeaux else Px.Ink)
                .clickable(role = Role.Button) { open = true }
                .heightIn(min = 44.dp)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(text, style = Px.BodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (usedIn != null) CapsText(fieldLabel(usedIn), color = Px.Bordeaux, style = Px.Caps.copy(fontSize = 9.sp, lineHeight = 11.sp), maxLines = 1)
        }
        PixelDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CapsText(
                stringResource(R.string.scan_move_to),
                color = Px.Ink,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            DottedDivider()
            for (f in moveTargets) {
                if (f == DraftField.YEAR && !yearLike) continue
                PixelMenuItem(fieldLabel(f), onClick = { open = false; onMove(f) }, enabled = f != usedIn)
            }
        }
    }
}

package app.chevino.ui.scan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.chevino.R
import app.chevino.core.model.WineType
import app.chevino.ui.common.wineTypeLabel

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
        Validation.Idle, Validation.Failed, Validation.Confirmed -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedButton(onClick = viewModel::validateWithAi) {
                Icon(Icons.Outlined.AutoAwesome, null)
                Text(stringResource(R.string.scan_validate_ai), Modifier.padding(start = 8.dp))
            }
            val note = when (v) {
                Validation.Failed -> stringResource(R.string.scan_validate_failed)
                Validation.Confirmed -> stringResource(R.string.scan_validate_confirmed)
                else -> stringResource(R.string.scan_validate_help)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (v == Validation.Confirmed) Icon(Icons.Outlined.CheckCircle, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Validation.Running -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(R.string.scan_validating), Modifier.weight(1f))
            TextButton(onClick = viewModel::cancelValidation) { Text(stringResource(R.string.cancel)) }
        }
        is Validation.Suggestions -> Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.scan_validate_suggestions), style = MaterialTheme.typography.titleSmall)
                for (c in v.changes) {
                    Row(
                        Modifier.fillMaxWidth().clickable { viewModel.toggleChange(c.field) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(c.accepted, { viewModel.toggleChange(c.field) })
                        Column(Modifier.weight(1f)) {
                            Text(fieldLabel(c.field), style = MaterialTheme.typography.labelMedium)
                            Text(
                                displayValue(c.field, c.old),
                                style = MaterialTheme.typography.bodySmall,
                                textDecoration = if (c.old.isNotBlank()) TextDecoration.LineThrough else null,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(displayValue(c.field, c.new), fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = viewModel::dismissChanges) { Text(stringResource(R.string.scan_validate_ignore)) }
                    Button(onClick = viewModel::applyChanges, enabled = v.changes.any { it.accepted }) {
                        Text(stringResource(R.string.scan_validate_apply))
                    }
                }
            }
        }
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.scan_texts_title), style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.scan_texts_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
        AssistChip(
            onClick = { open = true },
            label = {
                Column {
                    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (usedIn != null) Text(fieldLabel(usedIn), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(
                stringResource(R.string.scan_move_to),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            for (f in moveTargets) {
                if (f == DraftField.YEAR && !yearLike) continue
                DropdownMenuItem(
                    text = { Text(fieldLabel(f)) },
                    onClick = { open = false; onMove(f) },
                    enabled = f != usedIn,
                )
            }
        }
    }
}

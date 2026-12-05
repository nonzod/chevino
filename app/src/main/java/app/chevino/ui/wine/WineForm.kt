package app.chevino.ui.wine

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.chevino.R
import app.chevino.core.data.repo.WineDraft
import app.chevino.core.model.WineType
import app.chevino.ui.common.wineTypeLabel

/**
 * Campi di un vino, usati sia in "Modifica vino" sia nella conferma dopo la scansione.
 * [year] / [onYearChange]: campo annata facoltativo (solo dove ha senso).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WineForm(
    draft: WineDraft,
    onChange: ((WineDraft) -> WineDraft) -> Unit,
    showErrors: Boolean,
    modifier: Modifier = Modifier,
    year: String? = null,
    yearValid: Boolean = true,
    onYearChange: (String) -> Unit = {},
    /** Se presente, mostra il pulsante per scambiare produttore e nome (utile dopo la scansione). */
    onSwapProducerName: (() -> Unit)? = null,
) {
    val nameError = showErrors && !draft.isValid
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(draft.producer, { v -> onChange { it.copy(producer = v) } }, R.string.wine_producer, isError = nameError)
        if (onSwapProducerName != null) {
            androidx.compose.material3.TextButton(onClick = onSwapProducerName, modifier = Modifier.padding(vertical = 0.dp)) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.SwapVert, null)
                Text(stringResource(R.string.scan_swap_producer_name), Modifier.padding(start = 8.dp))
            }
        }
        Field(draft.name, { v -> onChange { it.copy(name = v) } }, R.string.wine_name, isError = nameError)
        if (nameError) {
            Text(stringResource(R.string.wine_need_name), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Field(draft.denomination, { v -> onChange { it.copy(denomination = v) } }, R.string.wine_denomination)
        if (year != null) {
            OutlinedTextField(
                value = year,
                onValueChange = onYearChange,
                label = { Text(stringResource(R.string.wine_first_vintage)) },
                singleLine = true,
                isError = showErrors && !yearValid,
                supportingText = if (showErrors && !yearValid) {
                    { Text(stringResource(R.string.vintage_invalid)) }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text(stringResource(R.string.wine_type), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WineType.entries.forEach { t ->
                FilterChip(
                    selected = draft.type == t,
                    onClick = { onChange { it.copy(type = if (it.type == t) null else t) } },
                    label = { Text(wineTypeLabel(t)) },
                )
            }
        }

        Field(draft.grapes, { v -> onChange { it.copy(grapes = v) } }, R.string.wine_grapes)
        Field(draft.region, { v -> onChange { it.copy(region = v) } }, R.string.wine_region)
        Field(draft.country, { v -> onChange { it.copy(country = v) } }, R.string.wine_country)
        OutlinedTextField(
            value = draft.notes,
            onValueChange = { v -> onChange { it.copy(notes = v) } },
            label = { Text(stringResource(R.string.wine_notes)) },
            minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, isError: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth(),
    )
}

package app.chevino.ui.wine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.data.repo.WineDraft
import app.chevino.core.model.WineType
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.AppChip
import app.chevino.ui.common.AppTextButton
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.wineTypeLabel
import app.chevino.ui.theme.Tokens

/**
 * Campi di un vino, usati sia in "Modifica vino" sia nella conferma dopo la scansione.
 * [year] / [onYearChange]: campo annata facoltativo (solo dove ha senso).
 * [grouped]: i campi sono raccolti in quattro card titolate (Identità, Tipo, Origine, Note) con fondo bianco;
 * altrimenti sono un semplice elenco.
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
    grouped: Boolean = false,
) {
    val nameError = showErrors && !draft.isValid
    val fieldBg = if (grouped) Tokens.Field else Tokens.Surface
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (grouped) 20.dp else 12.dp)) {
        FormGroup(stringResource(R.string.scan_rd_group_identity), grouped) {
            Field(draft.producer, { v -> onChange { it.copy(producer = v) } }, R.string.wine_producer, fieldBg, isError = nameError)
            if (onSwapProducerName != null) {
                AppTextButton(
                    stringResource(R.string.scan_swap_producer_name), onClick = onSwapProducerName,
                    icon = Glyph.Swap, modifier = Modifier.offset(y = (-8).dp),
                )
            }
            Field(draft.name, { v -> onChange { it.copy(name = v) } }, R.string.wine_name, fieldBg, isError = nameError)
            if (nameError) {
                Text(stringResource(R.string.wine_need_name), style = Tokens.Secondary.copy(color = Tokens.Error))
            }
            Field(draft.denomination, { v -> onChange { it.copy(denomination = v) } }, R.string.wine_denomination, fieldBg)
            if (year != null) {
                AppTextField(
                    value = year,
                    onValueChange = onYearChange,
                    label = stringResource(R.string.wine_first_vintage),
                    isError = showErrors && !yearValid,
                    supportingText = if (showErrors && !yearValid) stringResource(R.string.vintage_invalid) else null,
                    background = fieldBg,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        FormGroup(stringResource(R.string.wine_type), grouped) {
            if (!grouped) CapsText(stringResource(R.string.wine_type), color = Tokens.Ink)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WineType.entries.forEach { t ->
                    AppChip(
                        text = wineTypeLabel(t),
                        selected = draft.type == t,
                        onClick = { onChange { it.copy(type = if (it.type == t) null else t) } },
                    )
                }
            }
        }

        FormGroup(stringResource(R.string.scan_rd_group_origin), grouped) {
            Field(draft.grapes, { v -> onChange { it.copy(grapes = v) } }, R.string.wine_grapes, fieldBg)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(draft.region, { v -> onChange { it.copy(region = v) } }, R.string.wine_region, fieldBg, Modifier.weight(1f))
                Field(draft.country, { v -> onChange { it.copy(country = v) } }, R.string.wine_country, fieldBg, Modifier.weight(1f))
            }
        }

        FormGroup(stringResource(R.string.wine_notes), grouped) {
            AppTextField(
                value = draft.notes,
                onValueChange = { v -> onChange { it.copy(notes = v) } },
                label = stringResource(R.string.wine_notes),
                singleLine = false,
                minLines = 3,
                background = fieldBg,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Gruppo di campi: card titolata se [grouped], altrimenti i campi in colonna senza cornice. */
@Composable
private fun FormGroup(title: String, grouped: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (grouped) {
        AppCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = Tokens.Section.copy(fontSize = 18.sp, lineHeight = 22.sp))
            content()
        }
    } else {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: Int, background: Color, modifier: Modifier = Modifier, isError: Boolean = false) {
    AppTextField(
        value = value,
        onValueChange = onChange,
        label = stringResource(label),
        isError = isError,
        background = background,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        modifier = modifier.fillMaxWidth(),
    )
}

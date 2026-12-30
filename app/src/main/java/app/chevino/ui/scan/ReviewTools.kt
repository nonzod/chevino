package app.chevino.ui.scan

import app.chevino.ui.common.LoadingDots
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
import app.chevino.core.model.WineColor
import app.chevino.core.model.WineStyle
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.AppDivider
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppButtonStyle
import app.chevino.ui.common.AppCheckbox
import app.chevino.ui.common.AppDropdownMenu
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppMenuItem
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.frame
import app.chevino.ui.common.wineColorLabel
import app.chevino.ui.common.wineStyleLabel
import app.chevino.ui.theme.Tokens
import kotlinx.coroutines.delay

@Composable
fun fieldLabel(field: DraftField): String = stringResource(
    when (field) {
        DraftField.PRODUCER -> R.string.wine_producer
        DraftField.NAME -> R.string.wine_name
        DraftField.DENOMINATION -> R.string.field_denomination
        DraftField.REGION -> R.string.wine_region
        DraftField.COUNTRY -> R.string.wine_country
        DraftField.COLOR -> R.string.wine_color
        DraftField.STYLE -> R.string.wine_style
        DraftField.GRAPES -> R.string.wine_grapes
        DraftField.YEAR -> R.string.field_vintage
        DraftField.NOTES -> R.string.wine_notes
    },
)

@Composable
private fun displayValue(field: DraftField, value: String): String = when {
    value.isBlank() -> stringResource(R.string.scan_empty_value)
    field == DraftField.COLOR -> WineColor.entries.firstOrNull { it.name == value }?.let { wineColorLabel(it) } ?: value
    field == DraftField.STYLE -> WineStyle.entries.firstOrNull { it.name == value }?.let { wineStyleLabel(it) } ?: value
    else -> value
}

/** Pulsante "Verifica con l'AI" e, dopo la verifica, le correzioni proposte da accettare campo per campo. */
@Composable
fun AiValidation(state: ScanUiState, actions: ScanActions) {
    when (val v = state.validation) {
        Validation.Idle, Validation.Failed, Validation.Confirmed -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AppButton(stringResource(R.string.scan_validate_ai), onClick = actions::validateWithAi, icon = Glyph.Sparkle, style = AppButtonStyle.Ghost)
            val note = when (v) {
                Validation.Failed -> stringResource(R.string.scan_validate_failed)
                Validation.Confirmed -> stringResource(R.string.scan_validate_confirmed)
                else -> stringResource(R.string.scan_validate_help)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (v == Validation.Confirmed) GlyphIcon(Glyph.Check, null, size = 12.dp, tint = Tokens.Primary)
                if (v == Validation.Failed) GlyphIcon(Glyph.Alert, null, size = 12.dp, tint = Tokens.Error)
                Text(note, style = Tokens.Secondary.copy(color = if (v == Validation.Failed) Tokens.Error else Tokens.Muted))
            }
        }
        Validation.Running -> AiReadingRow(stringResource(if (state.continuesInBackground) R.string.scan_validating else R.string.scan_checking)) {
            AppButton(stringResource(R.string.cancel), onClick = actions::cancelValidation, style = AppButtonStyle.Ghost, height = 44.dp)
        }
        is Validation.Suggestions ->
            SuggestionsCard(v.changes, onToggle = actions::toggleChange, onApply = actions::applyChanges, onIgnore = actions::dismissChanges)
    }
}

/** L'AI sta leggendo un'etichetta: [action] è l'eventuale pulsante a destra. */
@Composable
fun AiReadingRow(text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BlocksSpinner()
        Text(text, Modifier.weight(1f), style = Tokens.Body)
        action()
    }
}

/** Correzioni proposte dall'AI, da accettare campo per campo. */
@Composable
fun SuggestionsCard(
    changes: List<FieldChange>,
    onToggle: (DraftField) -> Unit,
    onApply: () -> Unit,
    onIgnore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(end = 4.dp, bottom = 4.dp).fillMaxWidth()
            .frame(Tokens.SurfaceAlt, shadow = 4.dp, shadowColor = Tokens.Primary).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlyphIcon(Glyph.Sparkle, null, size = 12.dp, tint = Tokens.Primary)
            Text(stringResource(R.string.scan_validate_suggestions), style = Tokens.ItemTitle.copy(fontSize = 17.sp), modifier = Modifier.weight(1f))
        }
        for (c in changes) {
            AppDivider(color = Color(0xFFB9A27E))
            Row(
                Modifier.fillMaxWidth().toggleable(c.accepted, role = Role.Checkbox) { onToggle(c.field) },
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AppCheckbox(c.accepted, null)
                Column(Modifier.weight(1f).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CapsText(fieldLabel(c.field), color = Tokens.Ink)
                    Text(
                        displayValue(c.field, c.old),
                        style = Tokens.BodySmall.copy(color = Tokens.Muted),
                        textDecoration = if (c.old.isNotBlank()) TextDecoration.LineThrough else null,
                    )
                    Text(displayValue(c.field, c.new), style = Tokens.Body.copy(fontWeight = FontWeight.SemiBold))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            AppButton(stringResource(R.string.scan_validate_ignore), onClick = onIgnore, style = AppButtonStyle.Ghost, height = 44.dp)
            AppButton(
                stringResource(R.string.scan_validate_apply), onClick = onApply,
                enabled = changes.any { it.accepted }, height = 44.dp,
            )
        }
    }
}

/** Indicatore "in corso" a quadratini: uno alla volta si accende. */
@Composable
private fun BlocksSpinner() {
    if (!Tokens.shapes.blocky) {
        LoadingDots()
        return
    }
    var on by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            on = (on + 1) % 4
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(4) { i -> Box(Modifier.size(10.dp).frame(if (i == on) Tokens.Primary else Tokens.Surface, borderWidth = 2.dp)) }
    }
}

private val moveTargets = listOf(
    DraftField.PRODUCER, DraftField.NAME, DraftField.DENOMINATION, DraftField.REGION,
    DraftField.COUNTRY, DraftField.GRAPES, DraftField.YEAR, DraftField.NOTES,
)

/** Testi letti sull'etichetta: toccandone uno lo si mette nel campo scelto. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecognizedTexts(state: ScanUiState, actions: ScanActions) {
    val texts = state.recognizedTexts
    if (texts.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Ornament()
        Text(stringResource(R.string.scan_texts_title), style = Tokens.Section, modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.scan_texts_help), style = Tokens.Secondary.copy(fontSize = 14.sp))
        FlowRow(
            Modifier.padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (t in texts) TextChip(t, usedIn = DraftField.entries.firstOrNull { f -> state.valueOf(f).trim().equals(t, true) }) { target ->
                actions.moveText(t, target)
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
                .frame(if (usedIn != null) Tokens.Background else Tokens.Surface, border = if (usedIn != null) Tokens.Primary else Tokens.Outline)
                .clickable(role = Role.Button) { open = true }
                .heightIn(min = 44.dp)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Text(text, style = Tokens.BodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (usedIn != null) CapsText(fieldLabel(usedIn), color = Tokens.Primary, style = Tokens.Caps.copy(fontSize = 9.sp, lineHeight = 11.sp), maxLines = 1)
        }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CapsText(
                stringResource(R.string.scan_move_to),
                color = Tokens.Ink,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
            AppDivider()
            for (f in moveTargets) {
                if (f == DraftField.YEAR && !yearLike) continue
                AppMenuItem(fieldLabel(f), onClick = { open = false; onMove(f) }, enabled = f != usedIn)
            }
        }
    }
}

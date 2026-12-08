package app.chevino.ui.wine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppButtonStyle
import app.chevino.ui.common.AppCard
import app.chevino.ui.common.AppTextButton
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.CollectEvents
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.KeepScreenOn
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.LoadingDots
import app.chevino.ui.theme.Tokens

@Composable
fun WineEditScreen(
    onBack: () -> Unit,
    onSaved: (WineSaved) -> Unit,
    viewModel: WineEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEvents(viewModel.savedEvents, onSaved)
    KeepScreenOn(state.reread is Reread.Running)

    Scaffold(
        containerColor = Tokens.Background,
        topBar = {
            AppTopBar(
                title = stringResource(if (state.isNew) R.string.wine_new_title else R.string.wine_edit_title),
                onBack = onBack,
                backDescription = stringResource(R.string.back),
                actions = {
                    AppButton(
                        stringResource(R.string.save),
                        onClick = viewModel::save,
                        enabled = state.loaded && !state.saving && state.reread !is Reread.Running,
                        height = 44.dp,
                    )
                },
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (!state.isNew && state.reread !is Reread.NoPhotos) {
                RereadCard(state.reread, onReread = viewModel::reread, onCancel = viewModel::cancelReread, onUndo = viewModel::undoReread)
            }
            WineForm(
                draft = state.draft,
                onChange = viewModel::update,
                showErrors = state.showErrors,
                year = if (state.isNew) state.firstYear else null,
                yearValid = state.yearValid,
                onYearChange = viewModel::onYearChange,
                grouped = true,
            )
            if (state.vintages.isNotEmpty()) {
                VintagesCard(state, onYearChange = viewModel::onVintageYearChange)
            }
        }
    }
}

/** Rileggere l'etichetta dalle foto già salvate: con l'AI se installata, altrimenti col solo testo. */
@Composable
private fun RereadCard(reread: Reread, onReread: () -> Unit, onCancel: () -> Unit, onUndo: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlyphIcon(Glyph.Sparkle, null, size = 24.dp, tint = Tokens.Primary)
            Text(stringResource(R.string.reread_title), style = Tokens.Section.copy(fontSize = 18.sp, lineHeight = 22.sp))
        }
        when (reread) {
            is Reread.Ready -> {
                Text(
                    stringResource(if (reread.aiAvailable) R.string.reread_help_ai else R.string.reread_help_no_ai),
                    style = Tokens.Secondary,
                )
                AppButton(
                    stringResource(if (reread.aiAvailable) R.string.reread_ai else R.string.reread_text),
                    onClick = onReread,
                    icon = Glyph.Sparkle,
                    style = AppButtonStyle.Ghost,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is Reread.Running -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoadingDots()
                    Text(
                        stringResource(if (reread.ai) R.string.reread_running_ai else R.string.reread_running),
                        style = Tokens.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                AppTextButton(stringResource(R.string.cancel), onClick = onCancel)
            }
            is Reread.Done -> {
                Text(
                    if (reread.changedFields == 0) {
                        stringResource(R.string.reread_nothing_new)
                    } else {
                        pluralStringResource(R.plurals.reread_done, reread.changedFields, reread.changedFields)
                    },
                    style = Tokens.Secondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (reread.changedFields > 0) AppTextButton(stringResource(R.string.reread_undo), onClick = onUndo)
                    AppTextButton(stringResource(R.string.reread_again), onClick = onReread)
                }
            }
            Reread.Failed -> {
                Text(stringResource(R.string.reread_failed), style = Tokens.Secondary.copy(color = Tokens.Error))
                AppTextButton(stringResource(R.string.reread_again), onClick = onReread)
            }
            Reread.NoPhotos -> Unit
        }
    }
}

/** Le annate del vino, con l'anno modificabile (vuoto = senza annata). */
@Composable
private fun VintagesCard(state: WineEditUiState, onYearChange: (app.chevino.core.model.VintageId, String) -> Unit) {
    val repeated = state.repeatedYears
    AppCard(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.wine_vintages), style = Tokens.Section.copy(fontSize = 18.sp, lineHeight = 22.sp))
        Text(stringResource(R.string.wine_vintages_help), style = Tokens.Secondary)
        state.vintages.forEach { v ->
            val savedClash = (state.duplicateYear != null && v.changed && v.year == state.duplicateYear) ||
                (state.duplicateNv && v.changed && v.year == null)
            val error = when {
                state.showErrors && !v.valid -> stringResource(R.string.vintage_invalid)
                v.valid && v.year in repeated -> stringResource(R.string.vintage_repeated)
                savedClash -> stringResource(R.string.vintage_exists)
                else -> null
            }
            AppTextField(
                value = v.text,
                onValueChange = { onYearChange(v.id, it) },
                label = stringResource(R.string.vintage_year),
                placeholder = stringResource(R.string.vintage_nv),
                isError = error != null,
                supportingText = error,
                background = Tokens.Field,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

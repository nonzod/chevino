package app.chevino.ui.wine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.core.model.WineType
import app.chevino.ui.common.wineTypeLabel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WineEditScreen(
    onBack: () -> Unit,
    onSaved: (wineId: String, isNew: Boolean) -> Unit,
    viewModel: WineEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val d = state.draft
    val nameError = state.showErrors && !d.isValid

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isNew) R.string.wine_new_title else R.string.wine_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    TextButton(
                        enabled = state.loaded && !state.saving,
                        onClick = { viewModel.save { id -> onSaved(id, state.isNew) } },
                    ) { Text(stringResource(R.string.save)) }
                },
            )
        },
    ) { padding ->
        if (!state.loaded) return@Scaffold
        Column(
            Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Field(d.producer, { v -> viewModel.update { it.copy(producer = v) } }, R.string.wine_producer, isError = nameError)
            Field(d.name, { v -> viewModel.update { it.copy(name = v) } }, R.string.wine_name, isError = nameError)
            if (nameError) {
                Text(stringResource(R.string.wine_need_name), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Field(d.denomination, { v -> viewModel.update { it.copy(denomination = v) } }, R.string.wine_denomination)

            Text(stringResource(R.string.wine_type), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WineType.entries.forEach { t ->
                    FilterChip(
                        selected = d.type == t,
                        onClick = { viewModel.update { it.copy(type = if (it.type == t) null else t) } },
                        label = { Text(wineTypeLabel(t)) },
                    )
                }
            }

            Field(d.grapes, { v -> viewModel.update { it.copy(grapes = v) } }, R.string.wine_grapes)
            Field(d.region, { v -> viewModel.update { it.copy(region = v) } }, R.string.wine_region)
            Field(d.country, { v -> viewModel.update { it.copy(country = v) } }, R.string.wine_country)
            if (state.isNew) {
                OutlinedTextField(
                    value = state.firstYear,
                    onValueChange = viewModel::onYearChange,
                    label = { Text(stringResource(R.string.wine_first_vintage)) },
                    singleLine = true,
                    isError = state.showErrors && !state.yearValid,
                    supportingText = if (state.showErrors && !state.yearValid) {
                        { Text(stringResource(R.string.vintage_invalid)) }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = d.notes,
                onValueChange = { v -> viewModel.update { it.copy(notes = v) } },
                label = { Text(stringResource(R.string.wine_notes)) },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        }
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

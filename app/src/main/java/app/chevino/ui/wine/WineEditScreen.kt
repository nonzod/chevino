package app.chevino.ui.wine

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WineEditScreen(
    onBack: () -> Unit,
    onSaved: (wineId: String, isNew: Boolean) -> Unit,
    viewModel: WineEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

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
        WineForm(
            draft = state.draft,
            onChange = viewModel::update,
            showErrors = state.showErrors,
            year = if (state.isNew) state.firstYear else null,
            yearValid = state.yearValid,
            onYearChange = viewModel::onYearChange,
            modifier = Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        )
    }
}

package app.chevino.ui.wine

import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.CollectEvents
import app.chevino.ui.theme.Tokens

@Composable
fun WineEditScreen(
    onBack: () -> Unit,
    onSaved: (WineSaved) -> Unit,
    viewModel: WineEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEvents(viewModel.savedEvents, onSaved)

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
                        enabled = state.loaded && !state.saving,
                        height = 44.dp,
                    )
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
            grouped = true,
            modifier = Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 40.dp),
        )
    }
}

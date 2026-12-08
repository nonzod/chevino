package app.chevino.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.chevino.R
import app.chevino.ui.common.CollectEvents
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.AppButton
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppSnackbarHost
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.AppTopBar
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.texture
import app.chevino.ui.common.frame
import app.chevino.ui.theme.Tokens

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val savedMessage = stringResource(R.string.profile_saved)

    CollectEvents(viewModel.savedEvents) { snackbar.showSnackbar(savedMessage) }

    Scaffold(
        containerColor = Tokens.Background,
        topBar = { AppTopBar(stringResource(R.string.profile_title), onBack, backDescription = stringResource(R.string.back)) },
        snackbarHost = { AppSnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.padding(end = 6.dp, bottom = 6.dp).size(104.dp)
                        .frame(Tokens.Primary, shadow = 6.dp)
                        .texture(Tokens.AccentOnDark.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) { GlyphIcon(Glyph.User, null, size = 72.dp, tint = Tokens.AccentOnDark) }
                if (state.name.isNotBlank()) {
                    Text(state.name, style = Tokens.TitleLarge.copy(fontSize = 26.sp), maxLines = 1)
                }
            }
            AppTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = stringResource(R.string.profile_name),
                modifier = Modifier.fillMaxWidth(),
            )
            AppButton(stringResource(R.string.profile_save), viewModel::save, enabled = state.canSave)
            Ornament()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CapsText(stringResource(R.string.profile_id))
                SelectionContainer {
                    Text(
                        state.userId,
                        style = Tokens.BodySmall.copy(fontFamily = FontFamily.Monospace, color = Tokens.AccentOnDark, lineHeight = 20.sp),
                        modifier = Modifier.fillMaxWidth().frame(Tokens.Ink).padding(12.dp),
                    )
                }
                Text(stringResource(R.string.profile_id_help), style = Tokens.BodySmall.copy(color = Tokens.Muted))
            }
        }
    }
}


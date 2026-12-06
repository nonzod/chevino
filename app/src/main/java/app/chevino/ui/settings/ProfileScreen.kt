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
import app.chevino.ui.common.CapsText
import app.chevino.ui.common.Ornament
import app.chevino.ui.common.PixelButton
import app.chevino.ui.common.PixelIcon
import app.chevino.ui.common.PixelSnackbarHost
import app.chevino.ui.common.PixelTextField
import app.chevino.ui.common.PixelTopBar
import app.chevino.ui.common.PxIcon
import app.chevino.ui.common.dither
import app.chevino.ui.common.pixelFrame
import app.chevino.ui.theme.Px

@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val savedMessage = stringResource(R.string.profile_saved)

    LaunchedEffect(Unit) {
        viewModel.saved.collect { snackbar.showSnackbar(savedMessage) }
    }

    Scaffold(
        containerColor = Px.Cream,
        topBar = { PixelTopBar(stringResource(R.string.profile_title), onBack, backDescription = stringResource(R.string.back)) },
        snackbarHost = { PixelSnackbarHost(snackbar) },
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
                        .pixelFrame(Px.Bordeaux, shadow = 6.dp)
                        .dither(Px.GoldLight.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) { PixelIcon(PxIcon.User, null, size = 72.dp, tint = Px.GoldLight) }
                if (state.name.isNotBlank()) {
                    Text(state.name, style = Px.TitleLarge.copy(fontSize = 26.sp), maxLines = 1)
                }
            }
            PixelTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = stringResource(R.string.profile_name),
                modifier = Modifier.fillMaxWidth(),
            )
            PixelButton(stringResource(R.string.profile_save), viewModel::save, enabled = state.canSave)
            Ornament()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CapsText(stringResource(R.string.profile_id))
                SelectionContainer {
                    Text(
                        state.userId,
                        style = Px.BodySmall.copy(fontFamily = FontFamily.Monospace, color = Px.GoldLight, lineHeight = 20.sp),
                        modifier = Modifier.fillMaxWidth().pixelFrame(Px.Ink).padding(12.dp),
                    )
                }
                Text(stringResource(R.string.profile_id_help), style = Px.BodySmall.copy(color = Px.Muted))
            }
        }
    }
}

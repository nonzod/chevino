package app.chevino.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import app.chevino.ui.common.AppTextField
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.texture
import app.chevino.ui.theme.Tokens

@Composable
fun OnboardingScreen(
    onDone: () -> Unit,
    viewModel: OnboardingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEvents(viewModel.doneEvents) { onDone() }

    Column(
        Modifier
            .fillMaxSize()
            .background(Tokens.Background)
            .imePadding()
            .verticalScroll(rememberScrollState()),
    ) {
        // Pannello superiore: sale sotto la status bar, il contenuto no.
        Box(
            Modifier
                .fillMaxWidth()
                .background(Tokens.PrimaryDark)
                .texture(Tokens.AccentOnDark.copy(alpha = 0.22f), step = 6.dp)
                .statusBarsPadding()
                .height(270.dp),
        ) {
            GlyphIcon(Glyph.Grape, null, Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 28.dp), size = 36.dp, tint = Tokens.AccentOnDark)
            GlyphIcon(Glyph.Sparkle, null, Modifier.align(Alignment.TopEnd).padding(end = 28.dp, top = 56.dp), size = 24.dp, tint = Tokens.wineColor(app.chevino.core.model.WineColor.ROSATO).top)
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GlyphIcon(Glyph.Bottle, null, size = 96.dp, tint = Tokens.OnDark)
                GlyphIcon(Glyph.Glass, null, size = 72.dp, tint = Tokens.AccentOnDark)
            }
            CapsText(
                stringResource(R.string.home_onboarding_tagline),
                Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                color = Tokens.OnDarkMuted,
                style = Tokens.Caps.copy(letterSpacing = 2.sp),
            )
        }
        Box(Modifier.fillMaxWidth().height(4.dp).background(Tokens.Accent))

        Column(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(stringResource(R.string.onboarding_title), style = Tokens.TitleLarge)
            Ornament(Modifier.width(96.dp))
            Text(stringResource(R.string.onboarding_body), style = Tokens.Body)
            AppTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = stringResource(R.string.onboarding_name_label),
                textStyle = Tokens.Body.copy(fontSize = 17.sp),
                shadow = 3.dp,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            AppButton(
                text = stringResource(R.string.onboarding_continue),
                onClick = viewModel::submit,
                enabled = state.canContinue,
                height = 52.dp,
                shadow = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                GlyphIcon(Glyph.Lock, null, Modifier.padding(top = 2.dp), size = 12.dp, tint = Tokens.AccentText)
                Text(stringResource(R.string.onboarding_privacy), style = Tokens.Secondary)
            }
        }
    }
}

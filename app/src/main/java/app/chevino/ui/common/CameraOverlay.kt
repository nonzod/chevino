package app.chevino.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.chevino.ui.theme.Tokens

// ---------------------------------------------------------------------------------------------
// Fotocamera
// ---------------------------------------------------------------------------------------------

/** Etichetta chiara su fondo scuro semitrasparente, sopra l'anteprima della fotocamera. */
@Composable
fun CameraHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Tokens.BodySmall.copy(color = Tokens.OnDark, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        // Se l'altezza non basta (schermi bassi, caratteri grandi) finisce con "…" invece di tagliarsi a metà riga.
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier
            .frame(Tokens.Night.copy(alpha = 0.78f), border = Tokens.AccentOnDark.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** Finché è nella composizione, le icone della status bar sono chiare (per i fondi scuri). */
@Composable
fun LightStatusBarIcons(enabled: Boolean = true) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(enabled) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !enabled
        onDispose { controller?.isAppearanceLightStatusBars = true }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

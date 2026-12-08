package app.chevino.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * Finché [active], il display non si spegne da solo. Serve durante i lavori lunghi del modello AI:
 * con lo schermo spento l'app passa in background, Android la congela e, se manca memoria, la chiude
 * per prima perché è il processo più pesante.
 */
@Composable
fun KeepScreenOn(active: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, active) {
        if (active) view.keepScreenOn = true
        onDispose { if (active) view.keepScreenOn = false }
    }
}

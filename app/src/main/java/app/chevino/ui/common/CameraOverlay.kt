package app.chevino.ui.common

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Canvas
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

/** Quattro angoli d'accento che inquadrano l'etichetta (squadrati o arrotondati secondo il tema). */
@Composable
fun ViewfinderCorners(modifier: Modifier = Modifier, color: Color = Tokens.AccentOnDark) {
    if (!Tokens.shapes.blocky) {
        Canvas(modifier) {
            val l = 32.dp.toPx()
            val t = 3.dp.toPx()
            val r = 14.dp.toPx()
            val h = t / 2
            val w = size.width
            val ht = size.height
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(h, l); lineTo(h, h + r); quadraticTo(h, h, h + r, h); lineTo(l, h)
                moveTo(w - l, h); lineTo(w - h - r, h); quadraticTo(w - h, h, w - h, h + r); lineTo(w - h, l)
                moveTo(w - h, ht - l); lineTo(w - h, ht - h - r); quadraticTo(w - h, ht - h, w - h - r, ht - h); lineTo(w - l, ht - h)
                moveTo(l, ht - h); lineTo(h + r, ht - h); quadraticTo(h, ht - h, h, ht - h - r); lineTo(h, ht - l)
            }
            drawPath(path, color, style = Stroke(t, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        return
    }
    Canvas(modifier) {
        val l = 32.dp.toPx()
        val t = 4.dp.toPx()
        val w = size.width
        val h = size.height
        // alto sinistra
        drawRect(color, Offset(0f, 0f), Size(l, t)); drawRect(color, Offset(0f, 0f), Size(t, l))
        // alto destra
        drawRect(color, Offset(w - l, 0f), Size(l, t)); drawRect(color, Offset(w - t, 0f), Size(t, l))
        // basso sinistra
        drawRect(color, Offset(0f, h - t), Size(l, t)); drawRect(color, Offset(0f, h - l), Size(t, l))
        // basso destra
        drawRect(color, Offset(w - l, h - t), Size(l, t)); drawRect(color, Offset(w - t, h - l), Size(t, l))
    }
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

package app.chevino.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.chevino.ui.theme.Tokens

// ---------------------------------------------------------------------------------------------
// Contenitori
// ---------------------------------------------------------------------------------------------

/** Card (superficie, bordo, ombra da 4 dp). Lascia spazio a destra/sotto per l'ombra. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    background: Color = Tokens.Surface,
    shadow: Dp = 4.dp,
    shadowColor: Color = Tokens.Ink,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var m = modifier.padding(end = shadow, bottom = shadow).frame(background, shadow = shadow, shadowColor = shadowColor)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(contentPadding), verticalArrangement = verticalArrangement, content = content)
}

/** Riquadro informativo (icona + testo): AI usata, lettura parziale, sola lettura… */
@Composable
fun InfoCard(icon: Glyph, text: String, modifier: Modifier = Modifier, background: Color = Tokens.SurfaceAlt, iconTint: Color = Tokens.Primary) {
    Row(
        modifier.fillMaxWidth().frame(background).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        GlyphIcon(icon, null, size = 24.dp, tint = iconTint)
        Text(text, style = Tokens.BodySmall, modifier = Modifier.weight(1f))
    }
}

/** Esito (spunta o errore) + testo. */
@Composable
fun StatusNote(ok: Boolean, text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).frame(if (ok) Tokens.Primary else if (warning) Tokens.AccentText else Tokens.Error, border = Color.Transparent),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(if (ok) Glyph.Check else Glyph.Alert, null, size = 12.dp, tint = Tokens.OnPrimary) }
        Text(text, style = Tokens.BodySmall, modifier = Modifier.weight(1f))
    }
}

/** Avanzamento a blocchi. */
@Composable
fun SegmentedProgress(total: Int, filled: Int, modifier: Modifier = Modifier, segmentHeight: Dp = 16.dp, gap: Dp = 4.dp) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        repeat(total) { i ->
            Box(Modifier.weight(1f).height(segmentHeight).frame(if (i < filled) Tokens.Primary else Tokens.Surface))
        }
    }
}


// ---------------------------------------------------------------------------------------------
// Dialoghi
// ---------------------------------------------------------------------------------------------

/**
 * Dialogo: superficie con ombra scura, titolo, contenuto, azioni a destra
 * ([dismissLabel] testuale, [confirmLabel] pieno).
 */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    dismissLabel: String? = null,
    icon: Glyph? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(end = 6.dp, bottom = 6.dp)
                .fillMaxWidth()
                .frame(Tokens.Surface, shadow = 6.dp, shadowColor = Tokens.Night)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) {
                    Box(Modifier.size(40.dp).frame(Tokens.Primary), contentAlignment = Alignment.Center) {
                        GlyphIcon(icon, null, tint = Tokens.OnPrimary)
                    }
                }
                Text(title, style = Tokens.TitleBar, modifier = Modifier.weight(1f))
            }
            content?.invoke(this)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (dismissLabel != null) AppTextButton(dismissLabel, onDismiss)
                Spacer(Modifier.width(8.dp))
                AppButton(confirmLabel, onConfirm, enabled = confirmEnabled, height = 44.dp)
            }
        }
    }
}

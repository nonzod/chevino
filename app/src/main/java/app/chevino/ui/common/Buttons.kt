package app.chevino.ui.common

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.ui.theme.Tokens

// ---------------------------------------------------------------------------------------------
// Pulsanti
// ---------------------------------------------------------------------------------------------

enum class AppButtonStyle { Primary, Ghost, Gold }

/**
 * Pulsante: testo etichetta, bordo e ombra. Nel tema Pixel, premuto, "scende" sull'ombra.
 */
@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Glyph? = null,
    style: AppButtonStyle = AppButtonStyle.Primary,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    shadow: Dp = 3.dp,
) {
    val (bg, fg) = when (style) {
        AppButtonStyle.Primary -> Tokens.Primary to Tokens.OnPrimary
        AppButtonStyle.Ghost -> Tokens.Surface to Tokens.Ink
        AppButtonStyle.Gold -> Tokens.AccentOnDark to Tokens.Ink
    }
    val pressShift = Tokens.shapes.pressShift
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sh = if ((pressed && pressShift) || !enabled) 0.dp else shadow
    val shift = if (pressed && pressShift) shadow else 0.dp
    Box(
        modifier
            .padding(end = shadow, bottom = shadow)
            .offset(shift, shift)
            .alpha(if (enabled) 1f else 0.45f)
            .frame(bg, shadow = sh)
            .clickable(interaction, indication = if (pressShift) null else LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = height)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) GlyphIcon(icon, null, size = 12.dp, tint = fg)
            ShrinkText(Tokens.label(text), style = Tokens.Button.copy(color = fg), maxLines = 2, minFontSize = 9.sp)
        }
    }
}

/** Pulsante solo testo (colore del marchio), per azioni secondarie nei dialoghi e nelle liste. */
@Composable
fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Glyph? = null,
    enabled: Boolean = true,
    color: Color = Tokens.Primary,
) {
    Row(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) GlyphIcon(icon, null, size = 12.dp, tint = color)
        Text(Tokens.label(text), style = Tokens.Button.copy(color = color, fontSize = Tokens.Caps.fontSize.times(1.1f)))
    }
}

/** Pulsante quadrato con sola icona (44 dp). */
@Composable
fun AppIconButton(
    icon: Glyph,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Tokens.Surface,
    tint: Color = Tokens.Ink,
    border: Color = Tokens.Outline,
    shadow: Dp = 3.dp,
    size: Dp = 44.dp,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .padding(end = shadow, bottom = shadow)
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .frame(background, border = border, shadow = shadow)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { GlyphIcon(icon, contentDescription, size = iconSize, tint = tint) }
}

package app.chevino.ui.common

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.chevino.core.model.WineColor
import app.chevino.ui.theme.LineKind
import app.chevino.ui.theme.ShadowKind
import app.chevino.ui.theme.Tokens
import app.chevino.ui.theme.WineTypeColors
import kotlinx.coroutines.delay

/*
 * Componenti condivisi. Non contengono valori grafici fissi: colori, testi, angoli, bordi, ombre
 * e decori arrivano dal tema corrente ([Tokens]), così le schermate cambiano aspetto col tema.
 */

// ---------------------------------------------------------------------------------------------
// Modificatori
// ---------------------------------------------------------------------------------------------

/** Raggio degli angoli per un riquadro di queste dimensioni: i riquadri piccoli usano lo smallCorner. */
private fun Density.cornerFor(size: Size, corner: Dp = Tokens.shapes.corner, smallCorner: Dp = Tokens.shapes.smallCorner): Float {
    val min = minOf(size.width, size.height)
    val r = (if (min < 64.dp.toPx()) smallCorner else corner).toPx()
    return r.coerceAtMost(min / 2f)
}

/** La forma dei riquadri: rettangolo, o rettangolo arrotondato ([smallCorner] sotto i 64 dp). */
data class FrameShape(val corner: Dp, val smallCorner: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = density.cornerFor(size, corner, smallCorner)
        val rect = androidx.compose.ui.geometry.Rect(Offset.Zero, size)
        return if (r <= 0f) Outline.Rectangle(rect) else Outline.Rounded(RoundRect(rect, CornerRadius(r)))
    }
}

/**
 * Riquadro del tema: fondo pieno, bordo e (facoltativa) ombra. Nel tema Pixel l'ombra è piena in
 * basso a destra e disegnata fuori dai limiti: lascia almeno [shadow] di spazio a destra e sotto.
 * Con angoli arrotondati il contenuto viene ritagliato sulla forma.
 */
fun Modifier.frame(
    background: Color = Tokens.Surface,
    border: Color = Tokens.Outline,
    borderWidth: Dp = Tokens.shapes.border,
    shadow: Dp = 0.dp,
    shadowColor: Color = Tokens.Ink,
): Modifier {
    val shapes = Tokens.shapes
    val rounded = shapes.corner > 0.dp || shapes.smallCorner > 0.dp
    val behind = drawBehind { drawFrameShadow(shapes.shadow, background, shadow, shadowColor) }
    return behind
        .then(if (rounded) Modifier.clip(FrameShape(shapes.corner, shapes.smallCorner)) else Modifier)
        .drawBehind { drawFrameBody(background, border, borderWidth) }
}

private fun DrawScope.drawFrameShadow(kind: ShadowKind, background: Color, shadow: Dp, shadowColor: Color) {
    val s = shadow.toPx()
    if (s <= 0f) return
    val r = cornerFor(size)
    when (kind) {
        ShadowKind.Hard -> if (r <= 0f) {
            drawRect(shadowColor, Offset(s, s), size)
        } else {
            drawRoundRect(shadowColor, Offset(s, s), size, CornerRadius(r))
        }
        ShadowKind.Soft -> if (background.alpha > 0f) drawIntoCanvas { canvas ->
            val paint = Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = background.toArgb()
                setShadowLayer(s * 1.6f, 0f, s * 0.5f, shadowColor.copy(alpha = 0.16f).toArgb())
            }
            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, paint)
        }
        ShadowKind.None -> Unit
    }
}

private fun DrawScope.drawFrameBody(background: Color, border: Color, borderWidth: Dp) {
    val r = cornerFor(size)
    val b = borderWidth.toPx()
    if (r <= 0f) {
        drawRect(background)
        if (b > 0f && border != Color.Transparent) {
            drawRect(border, Offset.Zero, Size(size.width, b))
            drawRect(border, Offset(0f, size.height - b), Size(size.width, b))
            drawRect(border, Offset.Zero, Size(b, size.height))
            drawRect(border, Offset(size.width - b, 0f), Size(b, size.height))
        }
    } else {
        drawRoundRect(background, cornerRadius = CornerRadius(r))
        if (b > 0f && border != Color.Transparent) {
            drawRoundRect(
                border,
                topLeft = Offset(b / 2, b / 2),
                size = Size(size.width - b, size.height - b),
                cornerRadius = CornerRadius((r - b / 2).coerceAtLeast(0f)),
                style = Stroke(b),
            )
        }
    }
}

/** Retino di puntini regolari (effetto "dither") sopra il fondo già disegnato, se il tema lo prevede. */
fun Modifier.texture(dot: Color, step: Dp = 6.dp, dotSize: Dp = 1.dp): Modifier {
    if (!Tokens.shapes.texture) return this
    return drawBehind {
        val st = step.toPx()
        val d = dotSize.toPx()
        var y = st / 2
        while (y < size.height) {
            var x = st / 2
            while (x < size.width) {
                drawRect(dot, Offset(x, y), Size(d, d))
                x += st
            }
            y += st
        }
    }
}

/**
 * Riquadro tratteggiato (aggiungi foto, bottiglie, posto libero): fondo [background] e tratteggio
 * [color] sulla forma del tema. Nel tema Pixel: rettangolo con tratti quadrati.
 */
fun Modifier.dashedFrame(color: Color, dash: Dp, gap: Dp, background: Color = Color.Transparent, width: Dp = 2.dp): Modifier {
    val shapes = Tokens.shapes
    return drawBehind {
        val w = (if (shapes.blocky) width else minOf(width, 1.5.dp)).toPx()
        val r = cornerFor(size)
        val effect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx()))
        if (r <= 0f) {
            if (background.alpha > 0f) drawRect(background)
            drawRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, pathEffect = effect))
        } else {
            if (background.alpha > 0f) drawRoundRect(background, cornerRadius = CornerRadius(r))
            drawRoundRect(
                color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2),
                style = Stroke(w, cap = StrokeCap.Round, pathEffect = effect),
            )
        }
    }
}

/** Colori di un tipo di vino (segnaposto senza foto, copertina del dettaglio). */
fun wineColors(color: WineColor?): WineTypeColors = Tokens.wineColor(color)

// ---------------------------------------------------------------------------------------------
// Testi e decori
// ---------------------------------------------------------------------------------------------

/** Etichetta piccola (nel tema Pixel: maiuscola in Silkscreen). */
@Composable
fun CapsText(text: String, modifier: Modifier = Modifier, color: Color = Tokens.Muted, style: TextStyle = Tokens.Caps, maxLines: Int = Int.MAX_VALUE) {
    Text(Tokens.label(text), modifier, style = style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Filetto sotto le intestazioni e tra le sezioni (nel tema Pixel: tratteggio oro a pixel). */
@Composable
fun Ornament(modifier: Modifier = Modifier, color: Color = Tokens.Accent) {
    val kind = Tokens.shapes.ornament
    if (kind == LineKind.None) return
    val h = if (kind == LineKind.Ornate) 8.dp else 4.dp
    Canvas(modifier.fillMaxWidth().height(h)) { drawLine(kind, color, 4.dp.toPx(), 1.dp.toPx()) }
}

/** Divisore tra le righe di una lista (nel tema Pixel: punteggiato da 2 dp). */
@Composable
fun AppDivider(modifier: Modifier = Modifier, color: Color = Tokens.Divider) {
    val kind = Tokens.shapes.divider
    if (kind == LineKind.None) return
    Canvas(modifier.fillMaxWidth().height(2.dp)) { drawLine(kind, color, 2.dp.toPx(), 1.dp.toPx()) }
}

/** Linea a tratti quadrati ([dash]) o piena (spessa [solid], centrata in altezza). */
private fun DrawScope.drawLine(kind: LineKind, color: Color, dash: Float, solid: Float) {
    when (kind) {
        LineKind.Dashed -> {
            var x = 0f
            while (x < size.width) {
                drawRect(color, Offset(x, 0f), Size(dash, size.height))
                x += dash * 2
            }
        }
        LineKind.Solid -> drawRect(color, Offset(0f, (size.height - solid) / 2f), Size(size.width, solid))
        LineKind.Ornate -> {
            // Filetto con un rombo al centro: linea, spazio, rombo, spazio, linea.
            val cy = size.height / 2f
            val r = size.height * 0.8f
            val gap = r + size.height * 0.6f
            val cx = size.width / 2f
            drawRect(color, Offset(0f, cy - solid / 2f), Size(cx - gap, solid))
            drawRect(color, Offset(cx + gap, cy - solid / 2f), Size(size.width - cx - gap, solid))
            drawPath(
                androidx.compose.ui.graphics.Path().apply {
                    moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
                },
                color,
            )
        }
        LineKind.None -> Unit
    }
}

/** Filo di separazione a tutta larghezza (spessore del bordo del tema). */
@Composable
fun AppRule(modifier: Modifier = Modifier, color: Color = Tokens.Outline) {
    Box(modifier.fillMaxWidth().height(Tokens.shapes.border).background(color))
}

/** Tre puntini che si accendono in sequenza, al posto dello spinner. */
@Composable
fun LoadingDots(modifier: Modifier = Modifier) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(350); step = (step + 1) % 3 } }
    val shape = if (Tokens.shapes.roundDots) CircleShape else androidx.compose.ui.graphics.RectangleShape
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { Box(Modifier.size(8.dp).background(if (it == step) Tokens.Primary else Tokens.Track, shape)) }
    }
}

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
            Text(Tokens.label(text), style = Tokens.Button.copy(color = fg), maxLines = 2, overflow = TextOverflow.Ellipsis)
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
// Controlli
// ---------------------------------------------------------------------------------------------

/** Chip a scelta (tipo di vino, cantine, descrittori). */
@Composable
fun AppChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    small: Boolean = false,
) {
    val sh = if (selected) 2.dp else 0.dp
    Box(
        modifier
            .padding(end = 2.dp, bottom = 2.dp)
            .alpha(if (enabled) 1f else 0.6f)
            .frame(if (selected) Tokens.Primary else Tokens.Surface, shadow = sh)
            .selectable(selected = selected, enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .heightIn(min = if (small) 28.dp else 36.dp)
            .padding(horizontal = if (small) 8.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = (if (small) Tokens.Secondary else Tokens.BodySmall).copy(color = if (selected) Tokens.OnPrimary else Tokens.Ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Etichetta in sola lettura (tipo, vitigni, descrittori di una bevuta). */
@Composable
fun AppTag(text: String, modifier: Modifier = Modifier) {
    Box(modifier.frame(Tokens.Background).heightIn(min = 28.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, style = Tokens.Secondary.copy(color = Tokens.Ink), maxLines = 1)
    }
}

/** Interruttore (quadrato o pallino che scorre). */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .size(56.dp, 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(52.dp, 28.dp).frame(if (checked) Tokens.Primary else Tokens.Track)) {
            Box(
                Modifier
                    .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(4.dp)
                    .size(20.dp)
                    .frame(Tokens.Surface),
            )
        }
    }
}

/** Casella di spunta. */
@Composable
fun AppCheckbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val m = if (onCheckedChange != null) {
        modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    } else modifier
    Box(m.size(44.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(22.dp).alpha(if (enabled) 1f else 0.45f)
                .frame(if (checked) Tokens.Primary else Tokens.Surface),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) GlyphIcon(Glyph.Check, null, size = 12.dp, tint = Tokens.OnPrimary)
        }
    }
}

/** Pulsante di scelta singola. */
@Composable
fun AppRadio(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val m = if (onClick != null) modifier.selectable(selected, role = Role.RadioButton, onClick = onClick) else modifier
    val round = Tokens.shapes.smallCorner > 0.dp
    Box(m.size(44.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(22.dp)
                .then(if (round) Modifier.clip(CircleShape).background(Tokens.Surface, CircleShape) else Modifier.frame(Tokens.Surface))
                .then(if (round) Modifier.drawBehind { drawCircle(if (selected) Tokens.Primary else Tokens.Muted, style = Stroke(2.dp.toPx())) } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Box(Modifier.size(10.dp).background(Tokens.Primary, if (round) CircleShape else androidx.compose.ui.graphics.RectangleShape))
        }
    }
}

/**
 * Campo di testo: etichetta sopra, riquadro con bordo, eventuale suffisso.
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isError: Boolean = false,
    supportingText: String? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    suffix: String? = null,
    leadingIcon: Glyph? = null,
    trailing: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = Tokens.Body,
    background: Color = Tokens.Surface,
    shadow: Dp = 0.dp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) CapsText(label, color = if (isError) Tokens.Error else Tokens.Ink)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else minLines,
            textStyle = textStyle,
            cursorBrush = SolidColor(Tokens.Primary),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth().padding(end = shadow, bottom = shadow),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .frame(background, border = if (isError) Tokens.Error else Tokens.Outline, shadow = shadow)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (leadingIcon != null) GlyphIcon(leadingIcon, null, size = 24.dp, tint = Tokens.Ink)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = textStyle.copy(color = Tokens.Muted), maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                    if (suffix != null) Text(suffix, style = Tokens.ItemTitle)
                    trailing?.invoke()
                }
            },
        )
        if (supportingText != null) {
            Text(supportingText, style = Tokens.Secondary.copy(color = if (isError) Tokens.Error else Tokens.Muted))
        }
    }
}

/** Menu a tendina (superficie, bordo, angoli del tema). */
@Composable
fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val soft = Tokens.shapes.shadow == ShadowKind.Soft
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = RoundedCornerShape(Tokens.shapes.smallCorner),
        containerColor = Tokens.Surface,
        tonalElevation = 0.dp,
        shadowElevation = if (soft) 6.dp else 0.dp,
        border = BorderStroke(Tokens.shapes.border, Tokens.Outline),
        content = content,
    )
}

/** Voce di un [AppDropdownMenu]. */
@Composable
fun AppMenuItem(text: String, onClick: () -> Unit, icon: Glyph? = null, enabled: Boolean = true) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) GlyphIcon(icon, null, size = 24.dp, tint = Tokens.Primary)
        Text(text, style = Tokens.Body)
    }
}

// ---------------------------------------------------------------------------------------------
// Barre
// ---------------------------------------------------------------------------------------------

/**
 * Top bar delle schermate secondarie: freccia Indietro, titolo (e sottotitolo), azioni a destra,
 * filo sotto. [dark] = variante sopra la fotocamera.
 */
@Composable
fun AppTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    dark: Boolean = false,
    backDescription: String = "",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val bg = if (dark) Tokens.Night else Tokens.Background
    val fg = if (dark) Tokens.OnDark else Tokens.Ink
    if (dark) LightStatusBarIcons()
    Column(modifier.fillMaxWidth().background(bg)) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack != null) {
                if (dark) {
                    AppIconButton(Glyph.Back, backDescription, onBack, background = Tokens.NightRaised, tint = Tokens.OnDark, border = Tokens.AccentOnDark, shadow = 0.dp)
                } else {
                    AppIconButton(Glyph.Back, backDescription, onBack)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = Tokens.TitleBar.copy(color = fg), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = Tokens.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CompositionLocalProvider(LocalContentColor provides fg) { actions() }
        }
        Box(Modifier.fillMaxWidth().height(Tokens.shapes.border).background(if (dark) Tokens.Accent else Tokens.Outline))
    }
}

/** Intestazione delle schede della Home: riquadro col colore del marchio e icona, "CHEVINO", titolo grande. */
@Composable
fun HomeHeader(icon: Glyph, title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.padding(end = 3.dp, bottom = 3.dp).size(44.dp).frame(Tokens.Primary, shadow = 3.dp),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(icon, null, tint = Tokens.OnDark) }
            Column(Modifier.weight(1f)) {
                CapsText("Chevino", color = Tokens.AccentText)
                Text(title, style = Tokens.TitleLarge)
            }
            trailing()
        }
        Ornament(Modifier.padding(horizontal = 16.dp))
    }
}

data class AppTab(val icon: Glyph, val label: String)

/** Barra delle schede in basso: marchio scuro, filo d'accento sopra, scheda attiva sul colore di fondo. */
@Composable
fun AppTabBar(tabs: List<AppTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Tokens.PrimaryDark)) {
        Box(Modifier.fillMaxWidth().height(Tokens.shapes.border * 2).background(Tokens.Accent))
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            tabs.forEachIndexed { i, t ->
                val on = i == selected
                Column(
                    Modifier
                        .weight(1f)
                        .height(56.dp)
                        .then(if (on) Modifier.frame(Tokens.Background, shadow = 0.dp) else Modifier)
                        .selectable(on, role = Role.Tab) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    val c = if (on) Tokens.PrimaryDark else Tokens.OnDarkMuted
                    GlyphIcon(t.icon, null, tint = c)
                    Text(Tokens.label(t.label), style = Tokens.Caps.copy(color = c))
                }
            }
        }
    }
}

/** Snackbar (fondo inchiostro, bordo e ombra d'accento). */
@Composable
fun AppSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data ->
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(end = 4.dp, bottom = 4.dp)
                .fillMaxWidth()
                .frame(Tokens.Ink, border = Tokens.Accent, shadow = 4.dp, shadowColor = Tokens.Accent)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GlyphIcon(Glyph.Check, null, size = 12.dp, tint = Tokens.AccentOnDark)
            Text(data.visuals.message, style = Tokens.BodySmall.copy(color = Tokens.OnDark))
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

// ---------------------------------------------------------------------------------------------
// Fotocamera
// ---------------------------------------------------------------------------------------------

/** Etichetta chiara su fondo scuro semitrasparente, sopra l'anteprima della fotocamera. */
@Composable
fun CameraHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = Tokens.BodySmall.copy(color = Tokens.OnDark, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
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

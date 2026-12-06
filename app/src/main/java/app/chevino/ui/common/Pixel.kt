package app.chevino.ui.common

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.chevino.core.model.WineType
import app.chevino.ui.theme.Px

// ---------------------------------------------------------------------------------------------
// Modificatori
// ---------------------------------------------------------------------------------------------

/**
 * Riquadro pixel: fondo pieno, bordo netto e (facoltativa) ombra piena in basso a destra.
 * L'ombra è disegnata fuori dai limiti: lascia almeno [shadow] di spazio a destra e sotto.
 */
fun Modifier.pixelFrame(
    background: Color = Px.Paper,
    border: Color = Px.Ink,
    borderWidth: Dp = 2.dp,
    shadow: Dp = 0.dp,
    shadowColor: Color = Px.Ink,
): Modifier = drawBehind {
    val s = shadow.toPx()
    if (s > 0f) drawRect(shadowColor, Offset(s, s), size)
    drawRect(background)
    val b = borderWidth.toPx()
    if (b > 0f && border != Color.Transparent) {
        drawRect(border, Offset.Zero, Size(size.width, b))
        drawRect(border, Offset(0f, size.height - b), Size(size.width, b))
        drawRect(border, Offset.Zero, Size(b, size.height))
        drawRect(border, Offset(size.width - b, 0f), Size(b, size.height))
    }
}

/** Retino di puntini regolari (effetto "dither") sopra il fondo già disegnato. */
fun Modifier.dither(dot: Color, step: Dp = 6.dp, dotSize: Dp = 1.dp): Modifier = drawBehind {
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

/** Colore del segnaposto di un vino senza foto, in base al tipo. */
fun wineTypeColor(type: WineType?): Color = when (type) {
    WineType.ROSSO, null -> Px.TypeRosso
    WineType.BIANCO -> Px.TypeBianco
    WineType.ROSATO -> Px.TypeRosato
    WineType.BOLLICINE -> Px.TypeBollicine
    WineType.DOLCE -> Px.TypeDolce
    WineType.FORTIFICATO -> Px.TypeFortificato
}

// ---------------------------------------------------------------------------------------------
// Testi e decori
// ---------------------------------------------------------------------------------------------

/** Etichetta maiuscola in Silkscreen. */
@Composable
fun CapsText(text: String, modifier: Modifier = Modifier, color: Color = Px.Muted, style: TextStyle = Px.Caps, maxLines: Int = Int.MAX_VALUE) {
    Text(text.uppercase(), modifier, style = style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Filo oro tratteggiato a pixel, usato sotto le intestazioni e tra le sezioni. */
@Composable
fun Ornament(modifier: Modifier = Modifier, color: Color = Px.Gold) {
    Canvas(modifier.fillMaxWidth().height(4.dp)) {
        val s = 4.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawRect(color, Offset(x, 0f), Size(s, size.height))
            x += s * 2
        }
    }
}

/** Divisore punteggiato da 2 dp tra le righe di una lista. */
@Composable
fun DottedDivider(modifier: Modifier = Modifier, color: Color = Px.Dotted) {
    Canvas(modifier.fillMaxWidth().height(2.dp)) {
        val s = 2.dp.toPx()
        var x = 0f
        while (x < size.width) {
            drawRect(color, Offset(x, 0f), Size(s, size.height))
            x += s * 2
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Pulsanti
// ---------------------------------------------------------------------------------------------

enum class PixelButtonStyle { Primary, Ghost, Gold }

/**
 * Pulsante pixel: testo Silkscreen maiuscolo, bordo e ombra piena. Premuto, "scende" sull'ombra.
 */
@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: PxIcon? = null,
    style: PixelButtonStyle = PixelButtonStyle.Primary,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    shadow: Dp = 3.dp,
) {
    val (bg, fg) = when (style) {
        PixelButtonStyle.Primary -> Px.Bordeaux to Px.Paper
        PixelButtonStyle.Ghost -> Px.Paper to Px.Ink
        PixelButtonStyle.Gold -> Px.GoldLight to Px.Ink
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val sh = if (pressed || !enabled) 0.dp else shadow
    val shift = if (pressed) shadow else 0.dp
    Box(
        modifier
            .padding(end = shadow, bottom = shadow)
            .offset(shift, shift)
            .alpha(if (enabled) 1f else 0.45f)
            .pixelFrame(bg, shadow = sh)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = height)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) PixelIcon(icon, null, size = 12.dp, tint = fg)
            Text(text.uppercase(), style = Px.Button.copy(color = fg), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Pulsante solo testo (Silkscreen, bordeaux), per azioni secondarie nei dialoghi e nelle liste. */
@Composable
fun PixelTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: PxIcon? = null,
    enabled: Boolean = true,
    color: Color = Px.Bordeaux,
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
        if (icon != null) PixelIcon(icon, null, size = 12.dp, tint = color)
        Text(text.uppercase(), style = Px.Button.copy(color = color, fontSize = Px.Caps.fontSize.times(1.1f)))
    }
}

/** Pulsante quadrato con sola icona (44 dp). */
@Composable
fun PixelIconButton(
    icon: PxIcon,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    background: Color = Px.Paper,
    tint: Color = Px.Ink,
    border: Color = Px.Ink,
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
            .pixelFrame(background, border = border, shadow = shadow)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { PixelIcon(icon, contentDescription, size = iconSize, tint = tint) }
}

// ---------------------------------------------------------------------------------------------
// Contenitori
// ---------------------------------------------------------------------------------------------

/** Card pixel (carta, bordo inchiostro, ombra da 4 dp). Lascia spazio a destra/sotto per l'ombra. */
@Composable
fun PixelCard(
    modifier: Modifier = Modifier,
    background: Color = Px.Paper,
    shadow: Dp = 4.dp,
    shadowColor: Color = Px.Ink,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var m = modifier.padding(end = shadow, bottom = shadow).pixelFrame(background, shadow = shadow, shadowColor = shadowColor)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(contentPadding), verticalArrangement = verticalArrangement, content = content)
}

/** Riquadro informativo (sabbia, icona + testo): AI usata, lettura parziale, sola lettura… */
@Composable
fun InfoCard(icon: PxIcon, text: String, modifier: Modifier = Modifier, background: Color = Px.Sand, iconTint: Color = Px.Bordeaux) {
    Row(
        modifier.fillMaxWidth().pixelFrame(background).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        PixelIcon(icon, null, size = 24.dp, tint = iconTint)
        Text(text, style = Px.BodySmall.copy(fontSize = Px.BodySmall.fontSize), modifier = Modifier.weight(1f))
    }
}

/** Esito (spunta bordeaux o errore rosso) + testo. */
@Composable
fun StatusNote(ok: Boolean, text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(24.dp).background(if (ok) Px.Bordeaux else if (warning) Px.GoldText else Px.Error),
            contentAlignment = Alignment.Center,
        ) { PixelIcon(if (ok) PxIcon.Check else PxIcon.Alert, null, size = 12.dp, tint = Px.Paper) }
        Text(text, style = Px.BodySmall, modifier = Modifier.weight(1f))
    }
}

/** Avanzamento a blocchi. */
@Composable
fun SegmentedProgress(total: Int, filled: Int, modifier: Modifier = Modifier, segmentHeight: Dp = 16.dp, gap: Dp = 4.dp) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        repeat(total) { i ->
            Box(Modifier.weight(1f).height(segmentHeight).pixelFrame(if (i < filled) Px.Bordeaux else Px.Paper))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Controlli
// ---------------------------------------------------------------------------------------------

/** Chip pixel a scelta (tipo di vino, cantine, descrittori). */
@Composable
fun PixelChip(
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
            .pixelFrame(if (selected) Px.Bordeaux else Px.Paper, shadow = sh)
            .selectable(selected = selected, enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .heightIn(min = if (small) 28.dp else 36.dp)
            .padding(horizontal = if (small) 8.dp else 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = (if (small) Px.Secondary else Px.BodySmall).copy(color = if (selected) Px.Paper else Px.Ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Etichetta in sola lettura (tipo, vitigni, descrittori di una bevuta). */
@Composable
fun PixelTag(text: String, modifier: Modifier = Modifier) {
    Box(modifier.pixelFrame(Px.Cream).heightIn(min = 28.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, style = Px.Secondary.copy(color = Px.Ink), maxLines = 1)
    }
}

/** Interruttore pixel (quadrato che scorre). */
@Composable
fun PixelSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.45f)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .size(56.dp, 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(52.dp, 28.dp).pixelFrame(if (checked) Px.Bordeaux else Px.Track)) {
            Box(
                Modifier
                    .align(if (checked) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(4.dp)
                    .size(20.dp)
                    .pixelFrame(Px.Paper),
            )
        }
    }
}

/** Casella di spunta pixel. */
@Composable
fun PixelCheckbox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val m = if (onCheckedChange != null) {
        modifier.toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    } else modifier
    Box(m.size(44.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).alpha(if (enabled) 1f else 0.45f).pixelFrame(if (checked) Px.Bordeaux else Px.Paper), contentAlignment = Alignment.Center) {
            if (checked) PixelIcon(PxIcon.Check, null, size = 12.dp, tint = Px.Paper)
        }
    }
}

/** Pulsante di scelta singola pixel. */
@Composable
fun PixelRadio(selected: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val m = if (onClick != null) modifier.selectable(selected, role = Role.RadioButton, onClick = onClick) else modifier
    Box(m.size(44.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(22.dp).pixelFrame(Px.Paper), contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(10.dp).background(Px.Bordeaux))
        }
    }
}

/**
 * Campo di testo pixel: etichetta Silkscreen sopra, riquadro con bordo, eventuale suffisso.
 */
@Composable
fun PixelTextField(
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
    leadingIcon: PxIcon? = null,
    trailing: (@Composable () -> Unit)? = null,
    textStyle: TextStyle = Px.Body,
    background: Color = Px.Paper,
    shadow: Dp = 0.dp,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) CapsText(label, color = if (isError) Px.Error else Px.Ink)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else minLines,
            textStyle = textStyle,
            cursorBrush = SolidColor(Px.Bordeaux),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier.fillMaxWidth().padding(end = shadow, bottom = shadow),
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .pixelFrame(background, border = if (isError) Px.Error else Px.Ink, shadow = shadow)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (leadingIcon != null) PixelIcon(leadingIcon, null, size = 24.dp, tint = Px.Ink)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(placeholder, style = textStyle.copy(color = Px.Muted), maxLines = if (singleLine) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                    if (suffix != null) Text(suffix, style = Px.ItemTitle)
                    trailing?.invoke()
                }
            },
        )
        if (supportingText != null) {
            Text(supportingText, style = Px.Secondary.copy(color = if (isError) Px.Error else Px.Muted))
        }
    }
}

/** Menu a tendina pixel (carta, bordo inchiostro, angoli vivi). */
@Composable
fun PixelDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        offset = offset,
        shape = RectangleShape,
        containerColor = Px.Paper,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(2.dp, Px.Ink),
        content = content,
    )
}

/** Voce di un [PixelDropdownMenu]. */
@Composable
fun PixelMenuItem(text: String, onClick: () -> Unit, icon: PxIcon? = null, enabled: Boolean = true) {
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
        if (icon != null) PixelIcon(icon, null, size = 24.dp, tint = Px.Bordeaux)
        Text(text, style = Px.Body)
    }
}

// ---------------------------------------------------------------------------------------------
// Barre
// ---------------------------------------------------------------------------------------------

/**
 * Top bar delle schermate secondarie: freccia Indietro, titolo (e sottotitolo), azioni a destra,
 * filo inchiostro sotto. [dark] = variante sopra la fotocamera.
 */
@Composable
fun PixelTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    dark: Boolean = false,
    backDescription: String = "",
    actions: @Composable RowScope.() -> Unit = {},
) {
    val bg = if (dark) Px.Night else Px.Cream
    val fg = if (dark) Px.Cream else Px.Ink
    if (dark) LightStatusBarIcons()
    Column(modifier.fillMaxWidth().background(bg)) {
        Row(
            Modifier.statusBarsPadding().fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (onBack != null) {
                if (dark) {
                    PixelIconButton(PxIcon.Back, backDescription, onBack, background = Color(0xFF2A1218), tint = Px.Cream, border = Px.GoldLight, shadow = 0.dp)
                } else {
                    PixelIconButton(PxIcon.Back, backDescription, onBack)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = Px.TitleBar.copy(color = fg), maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = Px.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            CompositionLocalProvider(LocalContentColor provides fg) { actions() }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (dark) Px.Gold else Px.Ink))
    }
}

/** Intestazione delle schede della Home: riquadro bordeaux con icona, "CHEVINO" in oro, titolo grande. */
@Composable
fun HomeHeader(icon: PxIcon, title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Column(modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.padding(end = 3.dp, bottom = 3.dp).size(44.dp).pixelFrame(Px.Bordeaux, shadow = 3.dp),
                contentAlignment = Alignment.Center,
            ) { PixelIcon(icon, null, tint = Px.Cream) }
            Column(Modifier.weight(1f)) {
                CapsText("Chevino", color = Px.GoldText)
                Text(title, style = Px.TitleLarge)
            }
            trailing()
        }
        Ornament(Modifier.padding(horizontal = 16.dp))
    }
}

data class PixelTab(val icon: PxIcon, val label: String)

/** Barra delle schede in basso: bordeaux scuro, filo oro sopra, scheda attiva in crema. */
@Composable
fun PixelTabBar(tabs: List<PixelTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(Px.BordeauxDark)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(Px.Gold))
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
                        .then(if (on) Modifier.pixelFrame(Px.Cream, shadow = 0.dp) else Modifier)
                        .selectable(on, role = Role.Tab) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    val c = if (on) Px.BordeauxDark else Px.CreamDim
                    PixelIcon(t.icon, null, tint = c)
                    Text(t.label.uppercase(), style = Px.Caps.copy(color = c, fontSize = Px.Caps.fontSize))
                }
            }
        }
    }
}

/** Snackbar pixel (inchiostro, bordo e ombra oro). */
@Composable
fun PixelSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(hostState, modifier) { data ->
        Row(
            Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(end = 4.dp, bottom = 4.dp)
                .fillMaxWidth()
                .pixelFrame(Px.Ink, border = Px.Gold, shadow = 4.dp, shadowColor = Px.Gold)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PixelIcon(PxIcon.Check, null, size = 12.dp, tint = Px.GoldLight)
            Text(data.visuals.message, style = Px.BodySmall.copy(color = Px.Cream))
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Dialoghi
// ---------------------------------------------------------------------------------------------

/**
 * Dialogo pixel: carta con ombra scura, titolo Pixelify, contenuto, azioni a destra
 * ([dismissLabel] testuale, [confirmLabel] pieno).
 */
@Composable
fun PixelDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    dismissLabel: String? = null,
    icon: PxIcon? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .padding(end = 6.dp, bottom = 6.dp)
                .fillMaxWidth()
                .pixelFrame(Px.Paper, shadow = 6.dp, shadowColor = Px.Night)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) {
                    Box(Modifier.size(40.dp).pixelFrame(Px.Bordeaux), contentAlignment = Alignment.Center) {
                        PixelIcon(icon, null, tint = Px.Paper)
                    }
                }
                Text(title, style = Px.TitleBar, modifier = Modifier.weight(1f))
            }
            content?.invoke(this)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (dismissLabel != null) PixelTextButton(dismissLabel, onDismiss)
                Spacer(Modifier.width(8.dp))
                PixelButton(confirmLabel, onConfirm, enabled = confirmEnabled, height = 44.dp)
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
        style = Px.BodySmall.copy(color = Px.Cream, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        modifier = modifier
            .background(Px.Night.copy(alpha = 0.78f))
            .pixelFrame(Color.Transparent, border = Px.GoldLight.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** Quattro angoli oro che inquadrano l'etichetta. */
@Composable
fun ViewfinderCorners(modifier: Modifier = Modifier, color: Color = Px.GoldLight) {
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

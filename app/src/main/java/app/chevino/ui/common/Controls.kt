package app.chevino.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.chevino.ui.theme.ShadowKind
import app.chevino.ui.theme.Tokens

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

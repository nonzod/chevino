package app.chevino.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chevino.ui.theme.Tokens

/**
 * Le icone dell'app. Il disegno lo decide il tema ([app.chevino.ui.theme.GlyphPainter]):
 * pixel 12×12 nel tema Pixel, vettoriali nel tema Classic.
 */
enum class Glyph {
    Glass, Bottle, Search, More, Plus, Minus, Back, ChevRight, ChevDown, ChevUp, Close, Gear, Edit, Trash,
    Camera, Gallery, Check, Alert, Lock, User, People, Chart, Save, Sparkle, Phone, Calendar, Swap,
    Download, Upload, Pause, Play, Grape, Rack, Tag,
}

/** Icona del tema corrente. [contentDescription] null = decorativa. Taglie consigliate: 12, 24, 36, 72 dp. */
@Composable
fun GlyphIcon(
    icon: Glyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
) {
    val sem = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription; role = Role.Image }
    } else Modifier
    Tokens.glyphs.Glyph(icon, tint, modifier.size(size).then(sem))
}

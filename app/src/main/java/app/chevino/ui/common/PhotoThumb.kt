package app.chevino.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.chevino.core.data.photo.PhotoStore
import app.chevino.core.model.WineType
import app.chevino.ui.theme.Tokens
import coil3.compose.AsyncImage

/**
 * Miniatura pixel di una foto salvata: quadrata, bordo inchiostro.
 * Senza foto mostra una bottiglia pixel sul colore del tipo di vino, con retino.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoThumb(
    sha256: String?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    type: WineType? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val tc = wineTypeColors(type)
    var m = modifier.size(size)
    m = if (sha256 == null && tc.isGradient) {
        m.frame(tc.top, border = Color.Transparent).background(tc.brush)
    } else {
        m.frame(tc.top)
    }
    if (sha256 == null) m = m.texture(Color.White.copy(alpha = 0.18f), step = 4.dp)
    if (onClick != null || onLongClick != null) {
        m = m.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
    }
    Box(m, contentAlignment = Alignment.Center) {
        if (sha256 == null) {
            GlyphIcon(Glyph.Bottle, null, size = if (size >= 64.dp) 36.dp else 24.dp, tint = tc.on)
        } else {
            AsyncImage(
                model = PhotoStore.file(context, sha256),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size - 4.dp),
            )
        }
    }
}

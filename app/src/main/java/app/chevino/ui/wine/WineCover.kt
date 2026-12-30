package app.chevino.ui.wine

import androidx.compose.foundation.background
import app.chevino.ui.common.wineColors
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.PhotoHash
import app.chevino.core.model.Wine
import app.chevino.ui.common.LocalPhotoFiles
import app.chevino.core.model.WineStyle
import app.chevino.ui.common.ShrinkText
import app.chevino.ui.common.AppDropdownMenu
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.AppIconButton
import app.chevino.ui.common.AppMenuItem
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.texture
import app.chevino.ui.common.frame
import app.chevino.ui.theme.Tokens
import app.chevino.ui.theme.WineTypeColors
import kotlin.math.floor
import coil3.compose.AsyncImage

/**
 * Copertina: la prima foto presente (o un "cartellino" con nome e anno) e, sopra, i pulsanti
 * Indietro, Modifica e Altro. Se il tema lo prevede ([app.chevino.ui.theme.ThemeShapes.typedCover])
 * il fondo prende il colore del tipo di vino, altrimenti è bordeaux. Nei temi a blocchi
 * ([app.chevino.ui.theme.ThemeShapes.blocky]) il fondo è piatto con retino e linea d'inchiostro in
 * basso; negli altri è una sfumatura con il contenuto su un foglio dagli angoli arrotondati.
 */
@Composable
internal fun WineCover(
    wine: Wine,
    state: WineDetailUiState,
    menuOpen: Boolean,
    onMenuOpen: (Boolean) -> Unit,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onMerge: () -> Unit,
    onDelete: () -> Unit,
    onOpenPhoto: (PhotoHash) -> Unit,
) {
    val photoFiles = LocalPhotoFiles.current
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val firstPhoto = state.winePhotos.firstOrNull() ?: state.vintages.firstNotNullOfOrNull { it.photos.firstOrNull() }
    val typed = Tokens.shapes.typedCover
    // Copertina "morbida": sfumatura, pulsanti su vetro, foglio arrotondato in basso.
    val soft = typed && !Tokens.shapes.blocky
    val tc = wineColors(wine.color)
    val coverBg = when {
        soft -> Modifier.background(tc.brush)
        // Fondo piatto del tipo, retino nel colore dei suoi decori (oro chiaro sui tipi scuri).
        typed -> Modifier.background(tc.top).texture(tc.accent.copy(alpha = 0.25f))
        else -> Modifier.background(Tokens.Primary).texture(Tokens.AccentOnDark.copy(alpha = 0.25f))
    }
    // Pulsanti su "vetro" chiaro: si leggono su ogni colore di copertina. A blocchi: pieni, bordo inchiostro.
    val buttonBg = if (soft) Tokens.Surface.copy(alpha = 0.9f) else Tokens.Surface
    val buttonBorder = if (soft) Tokens.Ink.copy(alpha = 0.08f) else Tokens.Outline
    Box(
        Modifier
            .fillMaxWidth()
            .height((if (soft) 260.dp else 230.dp) + topInset)
            .then(coverBg),
    ) {
        // Fondo per colore, bollicine per tipologia: poche e piccole sul frizzante, fitte sullo spumante.
        val bubbles = wine.style?.takeIf { typed && it.sparkling }
        if (bubbles != null) {
            if (soft) Perlage(bubbles, tc, Modifier.fillMaxSize()) else PixelPerlage(bubbles, tc, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().padding(top = topInset), contentAlignment = Alignment.Center) {
            Box(Modifier.padding(top = 30.dp, end = 6.dp, bottom = 6.dp)) {
                if (firstPhoto != null) {
                    Box(
                        Modifier
                            .size(120.dp, 160.dp)
                            .frame(Tokens.Surface, shadow = 6.dp)
                            .clickable { onOpenPhoto(firstPhoto.hash) }
                            .padding(2.dp),
                    ) {
                        AsyncImage(
                            model = photoFiles.file(firstPhoto.hash),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    Column(
                        Modifier.size(120.dp, 160.dp).frame(Tokens.Background, shadow = 6.dp)
                            .then(
                                if (soft) {
                                    Modifier.padding(5.dp).border(1.dp, Tokens.Accent.copy(alpha = 0.6f), RoundedCornerShape(Tokens.shapes.smallCorner - 2.dp))
                                } else Modifier,
                            )
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        GlyphIcon(Glyph.Grape, null, size = 36.dp, tint = Tokens.Primary)
                        val year = state.vintages.firstNotNullOfOrNull { it.vintage.year }
                        Text(
                            (wine.name.ifBlank { wine.producer } + (year?.let { "\n$it" } ?: "")).uppercase(),
                            style = Tokens.ItemTitle.copy(fontSize = 13.sp, lineHeight = 14.sp, color = Tokens.Primary, textAlign = TextAlign.Center),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        // Con caratteri grandi si rimpicciolisce invece di troncarsi in "FOTO ETICHE…".
                        ShrinkText(
                            Tokens.label(stringResource(R.string.detail_cover_hint)),
                            style = Tokens.Caps.copy(fontSize = 8.sp, lineHeight = 10.sp, textAlign = TextAlign.Center, color = Tokens.Ink),
                            minFontSize = 6.sp,
                        )
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 12.dp, end = 12.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AppIconButton(Glyph.Back, stringResource(R.string.back), onBack, background = buttonBg, border = buttonBorder)
            Spacer(Modifier.weight(1f))
            AppIconButton(Glyph.Edit, stringResource(R.string.edit), onEdit, background = buttonBg, border = buttonBorder)
            Box {
                AppIconButton(Glyph.More, stringResource(R.string.detail_more), { onMenuOpen(true) }, background = buttonBg, border = buttonBorder)
                AppDropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpen(false) }) {
                    AppMenuItem(stringResource(R.string.merge_title), icon = Glyph.Swap, onClick = { onMenuOpen(false); onMerge() })
                    AppMenuItem(stringResource(R.string.delete), icon = Glyph.Trash, onClick = { onMenuOpen(false); onDelete() })
                }
            }
        }
        if (soft) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                    .background(Tokens.Background, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
            )
        } else {
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(Tokens.Ink))
        }
    }
}

/**
 * Una bollicina della copertina: posizione in frazioni della copertina, raggio in dp per la copertina
 * morbida, lato in "pixel" da 2 dp per quella a pixel. [fizz]: c'è anche sul frizzante.
 * Restano ai lati, lontane dalla foto al centro e dai pulsanti in alto.
 */
private class Bubble(val x: Float, val y: Float, val radius: Float, val pixels: Int, val fizz: Boolean = false)

private val Bubbles = listOf(
    Bubble(0.09f, 0.70f, 5f, 3), Bubble(0.15f, 0.50f, 3f, 2, fizz = true), Bubble(0.18f, 0.80f, 7f, 4, fizz = true),
    Bubble(0.10f, 0.33f, 2.5f, 1), Bubble(0.25f, 0.65f, 2f, 1, fizz = true), Bubble(0.77f, 0.40f, 4f, 2),
    Bubble(0.85f, 0.67f, 6f, 4, fizz = true), Bubble(0.80f, 0.83f, 3f, 2, fizz = true), Bubble(0.90f, 0.53f, 2.5f, 1, fizz = true),
    Bubble(0.73f, 0.75f, 2f, 1),
    // Solo spumante: catene di bollicine più fitte che salgono ai lati.
    Bubble(0.12f, 0.58f, 2f, 1), Bubble(0.16f, 0.40f, 3.5f, 2), Bubble(0.20f, 0.30f, 2f, 1), Bubble(0.06f, 0.48f, 1.5f, 1),
    Bubble(0.82f, 0.47f, 2.5f, 1), Bubble(0.88f, 0.34f, 3.5f, 2), Bubble(0.92f, 0.75f, 2f, 1), Bubble(0.70f, 0.58f, 1.5f, 1),
)

/** Frizzante: poche bollicine, più piccole. Spumante: tutte. */
private fun bubblesFor(style: WineStyle): List<Pair<Bubble, Float>> =
    if (style == WineStyle.FRIZZANTE) Bubbles.filter { it.fizz }.map { it to 0.6f } else Bubbles.map { it to 1f }

/** Bollicine leggere sulla copertina morbida: bianche sui colori scuri, nel colore dei decori sui chiari. */
@Composable
private fun Perlage(style: WineStyle, tc: WineTypeColors, modifier: Modifier) {
    val light = tc.top.luminance() >= 0.5f
    val fill = if (light) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.18f)
    val ring = if (light) tc.accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.75f)
    Canvas(modifier) {
        for ((b, scale) in bubblesFor(style)) {
            val c = Offset(size.width * b.x, size.height * b.y)
            val rp = (b.radius * scale).dp.toPx().coerceAtLeast(1.5.dp.toPx())
            drawCircle(fill, rp, c)
            drawCircle(ring, rp, c, style = Stroke(1.dp.toPx()))
        }
    }
}

/**
 * Perlage a pixel per la copertina piatta: bollicine come anelli squadrati e quadratini pieni,
 * allineati a una griglia di 2 dp. Stesse posizioni di [Perlage].
 */
@Composable
private fun PixelPerlage(style: WineStyle, tc: WineTypeColors, modifier: Modifier) {
    Canvas(modifier) {
        // Lato in "pixel" da 2 dp: 1-2 = quadratino pieno, 3 o più = anello senza angoli (cerchio pixel).
        val px = floor(2.dp.toPx()).coerceAtLeast(1f)
        val ring = tc.accent.copy(alpha = 0.55f)
        val shine = Color.White.copy(alpha = 0.45f)
        for ((b, scale) in bubblesFor(style)) {
            val n = if (scale < 1f) minOf(b.pixels, 2) else b.pixels
            val side = n * px
            val left = floor(size.width * b.x / px) * px - floor(n / 2f) * px
            val top = floor(size.height * b.y / px) * px - floor(n / 2f) * px
            if (n <= 2) {
                drawRect(ring, Offset(left, top), Size(side, side))
            } else {
                // Interno appena più chiaro, anello in quattro lati, riflesso in alto a sinistra.
                drawRect(shine.copy(alpha = 0.25f), Offset(left + px, top + px), Size(side - 2 * px, side - 2 * px))
                drawRect(ring, Offset(left + px, top), Size(side - 2 * px, px))
                drawRect(ring, Offset(left + px, top + side - px), Size(side - 2 * px, px))
                drawRect(ring, Offset(left, top + px), Size(px, side - 2 * px))
                drawRect(ring, Offset(left + side - px, top + px), Size(px, side - 2 * px))
                drawRect(shine, Offset(left + px, top + px), Size(px, px))
            }
        }
    }
}

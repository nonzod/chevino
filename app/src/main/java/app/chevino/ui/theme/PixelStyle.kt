package app.chevino.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.ui.common.Glyph
import kotlin.math.floor

/**
 * Tema "Pixel": pixel art elegante. Bordeaux, crema e oro su inchiostro, niente angoli arrotondati,
 * bordi da 2 dp e ombre piene. I valori vengono dal canvas di design (Chevino — Redesign).
 */
val PixelStyle: AppStyle by lazy {
    val colors = ThemeColors(
        ink = Color(0xFF241318),
        outline = Color(0xFF241318),
        primary = Color(0xFF6E1A2B),
        onPrimary = Color(0xFFFBF5EA),
        primaryDark = Color(0xFF4A0F1C),
        onDark = Color(0xFFF3E9D6),
        onDarkMuted = Color(0xFFE8D5B5),
        background = Color(0xFFF3E9D6),
        surface = Color(0xFFFBF5EA),
        surfaceAlt = Color(0xFFEAD9C0),
        field = Color.White,
        accent = Color(0xFF9A7020),
        accentText = Color(0xFF7A5900),
        accentOnDark = Color(0xFFE6C46E),
        muted = Color(0xFF6B5458),
        track = Color(0xFFDCCBAE),
        divider = Color(0xFFCDB99A),
        night = Color(0xFF1B0D10),
        nightRaised = Color(0xFF2A1218),
        error = Color(0xFF9E1B1B),
        bronze = Color(0xFFC9A07A),
        wood = Color(0xFF8A5634),
        woodDark = Color(0xFF55301C),
        // Fondi pieni, anche della copertina del dettaglio. I colori chiari hanno il contenuto in
        // inchiostro (e la status bar con icone scure), quelli scuri in carta e oro chiaro.
        typeRosso = pixelType(0xFF6E1A2B),
        typeBianco = pixelTypeLight(0xFFE3C766, accent = 0xFF7A5900),
        typeRosato = pixelTypeLight(0xFFF2BCBA, accent = 0xFF8E2E40),
    )
    AppStyle(colors, pixelTypography(colors), PixelShapes, PixelGlyphs)
}

/** Fondo pieno, bottiglia color carta, decori oro chiaro. */
private fun pixelType(c: Long) = WineTypeColors(top = Color(c), on = Color(0xFFFBF5EA), accent = Color(0xFFE6C46E))

/** Fondo pieno chiaro, bottiglia color inchiostro, decori [accent] scuri. */
private fun pixelTypeLight(c: Long, accent: Long) = WineTypeColors(top = Color(c), on = Color(0xFF241318), accent = Color(accent))

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun pixelTypography(c: ThemeColors): ThemeTypography {
    val pixel = FontFamily(
        Font(R.font.pixelify_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.pixelify_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.pixelify_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.pixelify_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )
    val label = FontFamily(Font(R.font.silkscreen_regular, FontWeight.Normal))
    val serif = FontFamily(
        Font(R.font.lora, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.lora, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.lora_italic, FontWeight.Normal, FontStyle.Italic, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    )
    return ThemeTypography(
        displayFont = pixel,
        labelFont = label,
        bodyFont = serif,
        titleLarge = TextStyle(fontFamily = pixel, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 32.sp, color = c.ink),
        titleBar = TextStyle(fontFamily = pixel, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp, color = c.ink),
        section = TextStyle(fontFamily = pixel, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, color = c.ink),
        itemTitle = TextStyle(fontFamily = pixel, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 21.sp, color = c.ink),
        caps = TextStyle(fontFamily = label, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.04.em, color = c.muted),
        button = TextStyle(fontFamily = label, fontSize = 13.sp, lineHeight = 16.sp, color = c.onPrimary),
        body = TextStyle(fontFamily = serif, fontSize = 16.sp, lineHeight = 24.sp, color = c.ink),
        bodySmall = TextStyle(fontFamily = serif, fontSize = 14.sp, lineHeight = 21.sp, color = c.ink),
        secondary = TextStyle(fontFamily = serif, fontSize = 13.sp, lineHeight = 18.sp, color = c.muted),
        review = TextStyle(fontFamily = serif, fontStyle = FontStyle.Italic, fontSize = 15.sp, lineHeight = 22.sp, color = c.ink),
        number = TextStyle(fontFamily = pixel, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 34.sp, color = c.ink),
    )
}

private val PixelShapes = ThemeShapes(
    corner = 0.dp,
    smallCorner = 0.dp,
    border = 2.dp,
    shadow = ShadowKind.Hard,
    pressShift = true,
    ornament = LineKind.Dashed,
    divider = LineKind.Dashed,
    texture = true,
    uppercaseLabels = true,
    roundDots = false,
    typedCover = true,
    blocky = true,
)

/** Icone pixel su griglia 12×12, le stesse del canvas di design (Icon.dc.html). */
object PixelGlyphs : GlyphPainter {
    @Composable
    override fun Glyph(glyph: Glyph, color: Color, modifier: Modifier) {
        Canvas(modifier) { drawPixelRects(rects(glyph), color) }
    }

    override fun DrawScope.star(filledHalves: Int, fill: Color, track: Color) {
        drawPixelRects(STAR_FULL, if (filledHalves >= 2) fill else track)
        if (filledHalves == 1) drawPixelRects(STAR_LEFT, fill)
    }

    private val cache = HashMap<Glyph, List<IntArray>>()

    private fun rects(g: Glyph): List<IntArray> = cache.getOrPut(g) { parseRects(path(g)) }

    /** Ogni icona è una lista di rettangoli "Mx yhWvH…z". */
    private fun path(g: Glyph): String = when (g) {
        Glyph.Glass -> "M2 1h8v1H2z M2 2h1v1H2z M9 2h1v1H9z M2 3h8v2H2z M3 5h6v1H3z M5 6h2v3H5z M3 9h6v2H3z"
        Glyph.Bottle -> "M5 0h2v3H5z M4 3h4v1H4z M3 4h6v8H3z"
        Glyph.Search -> "M3 0h4v1H3z M2 1h1v1H2z M7 1h1v1H7z M1 2h1v4H1z M8 2h1v4H8z M2 6h1v1H2z M7 6h1v1H7z M3 7h4v1H3z M8 7h1v1H8z M9 8h1v1H9z M10 9h2v2H10z"
        Glyph.More -> "M1 5h2v2H1z M5 5h2v2H5z M9 5h2v2H9z"
        Glyph.Plus -> "M5 1h2v10H5z M1 5h10v2H1z"
        Glyph.Minus -> "M1 5h10v2H1z"
        Glyph.Back -> "M4 2h2v2H4z M2 4h2v4H2z M4 8h2v2H4z M4 5h7v2H4z"
        Glyph.ChevRight -> "M3 1h2v2H3z M5 3h2v2H5z M7 5h2v2H7z M5 7h2v2H5z M3 9h2v2H3z"
        Glyph.ChevDown -> "M1 3h2v2H1z M3 5h2v2H3z M5 7h2v2H5z M7 5h2v2H7z M9 3h2v2H9z"
        Glyph.ChevUp -> "M1 7h2v2H1z M3 5h2v2H3z M5 3h2v2H5z M7 5h2v2H7z M9 7h2v2H9z"
        Glyph.Close -> "M1 1h2v2H1z M3 3h2v2H3z M5 5h2v2H5z M7 7h2v2H7z M9 9h2v2H9z M9 1h2v2H9z M7 3h2v2H7z M3 7h2v2H3z M1 9h2v2H1z"
        Glyph.Gear -> "M5 0h2v2H5z M5 10h2v2H5z M0 5h2v2H0z M10 5h2v2H10z M1 1h2v2H1z M9 1h2v2H9z M1 9h2v2H1z M9 9h2v2H9z M3 2h6v2H3z M2 4h2v4H2z M8 4h2v4H8z M3 8h6v2H3z"
        Glyph.Edit -> "M9 0h2v1H9z M8 1h4v1H8z M7 2h4v1H7z M6 3h4v1H6z M5 4h4v1H5z M4 5h4v1H4z M3 6h4v1H3z M2 7h4v1H2z M1 8h4v1H1z M1 9h3v1H1z M0 10h3v2H0z"
        Glyph.Trash -> "M4 0h4v1H4z M1 1h10v2H1z M2 3h8v1H2z M2 4h1v8H2z M9 4h1v8H9z M3 11h6v1H3z M4 5h1v5H4z M7 5h1v5H7z"
        Glyph.Camera -> "M4 1h4v1H4z M0 2h12v1H0z M0 3h1v8H0z M11 3h1v8H11z M0 10h12v1H0z M4 4h4v1H4z M3 5h1v3H3z M8 5h1v3H8z M4 8h4v1H4z M5 6h2v1H5z"
        Glyph.Gallery -> "M0 1h12v1H0z M0 2h1v9H0z M11 2h1v9H11z M0 10h12v1H0z M8 3h2v2H8z M1 9h10v1H1z M2 8h3v1H2z M3 7h1v1H3z M6 8h4v1H6z M7 7h2v1H7z M8 6h1v1H8z"
        Glyph.Check -> "M10 2h2v2H10z M8 4h2v2H8z M6 6h2v2H6z M4 8h2v2H4z M2 6h2v2H2z M0 4h2v2H0z"
        Glyph.Alert -> "M5 1h2v6H5z M5 9h2v2H5z"
        Glyph.Lock -> "M4 0h4v1H4z M3 1h1v4H3z M8 1h1v4H8z M2 5h8v7H2z"
        Glyph.User -> "M4 0h4v1H4z M3 1h6v4H3z M4 5h4v1H4z M2 7h8v1H2z M1 8h10v4H1z"
        Glyph.People -> "M2 1h3v3H2z M7 1h3v3H7z M1 5h5v1H1z M6 5h5v1H6z M0 6h12v4H0z"
        Glyph.Chart -> "M0 11h12v1H0z M1 7h2v4H1z M4 4h2v7H4z M7 6h2v5H7z M10 2h2v9H10z"
        Glyph.Save -> "M0 0h10v1H0z M10 1h1v1H10z M0 1h1v11H0z M11 2h1v10H11z M1 11h10v1H1z M3 1h5v3H3z M3 7h6v4H3z"
        Glyph.Sparkle -> "M5 0h2v3H5z M5 9h2v3H5z M0 5h3v2H0z M9 5h3v2H9z M4 3h4v6H4z M3 4h6v4H3z M10 0h1v1H10z M1 10h1v1H1z"
        Glyph.Phone -> "M3 0h6v1H3z M3 1h1v11H3z M8 1h1v11H8z M3 11h6v1H3z M3 9h6v1H3z"
        Glyph.Calendar -> "M2 0h1v2H2z M9 0h1v2H9z M0 1h12v3H0z M0 4h1v8H0z M11 4h1v8H11z M0 11h12v1H0z M2 6h2v2H2z M5 6h2v2H5z M8 6h2v2H8z M2 9h2v1H2z M5 9h2v1H5z"
        Glyph.Swap -> "M3 0h2v1H3z M2 1h4v1H2z M1 2h6v1H1z M3 3h2v6H3z M7 3h2v6H7z M5 9h6v1H5z M6 10h4v1H6z M7 11h2v1H7z"
        Glyph.Download -> "M5 0h2v5H5z M2 4h8v1H2z M3 5h6v1H3z M4 6h4v1H4z M5 7h2v1H5z M0 9h1v3H0z M11 9h1v3H11z M0 11h12v1H0z"
        Glyph.Upload -> "M5 0h2v1H5z M4 1h4v1H4z M3 2h6v1H3z M2 3h8v1H2z M5 4h2v4H5z M0 9h1v3H0z M11 9h1v3H11z M0 11h12v1H0z"
        Glyph.Pause -> "M3 1h2v10H3z M7 1h2v10H7z"
        Glyph.Play -> "M3 1h2v10H3z M5 2h2v8H5z M7 4h2v4H7z M9 5h1v2H9z"
        Glyph.Rack -> "M0 0h12v1H0z M0 11h12v1H0z M0 1h1v10H0z M11 1h1v10H11z M2 2h2v2H2z M5 2h2v2H5z M8 2h2v2H8z M2 5h2v2H2z M5 5h2v2H5z M8 5h2v2H8z M2 8h2v2H2z M5 8h2v2H5z M8 8h2v2H8z"
        // Cartellino del prezzo: punta a sinistra, foro 2×2.
        Glyph.Tag -> "M4 2h8v1H4z M3 3h9v1H3z M2 4h10v1H2z M1 5h3v2H1z M6 5h6v2H6z M2 7h10v1H2z M3 8h9v1H3z M4 9h8v1H4z"
        Glyph.Grape -> "M6 0h1v2H6z M7 0h3v1H7z M2 2h2v2H2z M5 2h2v2H5z M8 2h2v2H8z M3 5h2v2H3z M6 5h2v2H6z M4 8h2v2H4z"
    }

    private val STAR_FULL = parseRects("M5 0h2v2H5z M4 2h4v1H4z M0 3h12v1H0z M1 4h10v1H1z M2 5h8v1H2z M3 6h6v2H3z M2 8h8v1H2z M2 9h3v1H2z M7 9h3v1H7z M1 10h3v1H1z M8 10h3v1H8z")
    private val STAR_LEFT = parseRects("M5 0h1v2H5z M4 2h2v1H4z M0 3h6v1H0z M1 4h5v1H1z M2 5h4v1H2z M3 6h3v2H3z M2 8h4v1H2z M2 9h3v1H2z M1 10h3v1H1z")
}

private val RECT = Regex("""M(\d+) (\d+)h(\d+)v(\d+)H\d+z""")

private fun parseRects(d: String): List<IntArray> =
    RECT.findAll(d).map { m -> IntArray(4) { m.groupValues[it + 1].toInt() } }.toList()

/** Disegna i rettangoli di un'icona 12×12 su pixel interi, centrata nell'area. */
private fun DrawScope.drawPixelRects(rects: List<IntArray>, color: Color) {
    val unit = floor(minOf(size.width, size.height) / 12f).coerceAtLeast(1f)
    val ox = floor((size.width - unit * 12) / 2f)
    val oy = floor((size.height - unit * 12) / 2f)
    for (r in rects) {
        drawRect(color, Offset(ox + r[0] * unit, oy + r[1] * unit), Size(r[2] * unit, r[3] * unit))
    }
}

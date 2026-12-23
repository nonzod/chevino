package app.chevino.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.ui.common.Glyph

/**
 * Tema "Classic": un'etichetta da enoteca. Carta avorio, bordeaux profondo, filetti d'oro, titoli in
 * Cormorant Garamond ed etichette in Inter maiuscolo spaziato. Angoli morbidi, bordi sottili,
 * ombre leggere; la copertina del dettaglio prende il colore del tipo di vino.
 * Valori dal canvas di design "Chevino — tema Classic".
 */
val ClassicStyle: AppStyle by lazy {
    val colors = ThemeColors(
        ink = Color(0xFF2B1A1F),
        outline = Color(0xFFDCCFBF),
        primary = Color(0xFF6B1730),
        onPrimary = Color(0xFFFFFDF9),
        primaryDark = Color(0xFF3E0D1C),
        onDark = Color(0xFFF7EFE3),
        onDarkMuted = Color(0xFFD9C6B4),
        background = Color(0xFFF7F2EA),
        surface = Color(0xFFFFFDF9),
        surfaceAlt = Color(0xFFEFE6D8),
        field = Color(0xFFFFFFFF),
        accent = Color(0xFFA8842C),
        accentText = Color(0xFF7C5F17),
        accentOnDark = Color(0xFFD9B865),
        muted = Color(0xFF6F5F5F),
        track = Color(0xFFE4D9C8),
        divider = Color(0xFFE6DCCD),
        night = Color(0xFF160B0F),
        nightRaised = Color(0xFF2A1A20),
        error = Color(0xFFA3261F),
        bronze = Color(0xFFB9875C),
        wood = Color(0xFFA27352),
        woodDark = Color(0xFF6A452E),
        typeRosso = WineTypeColors(Color(0xFF7A1A30), Color(0xFF4A0C1C), on = Color(0xFFF7EFE3), accent = Color(0xFFD9B865)),
        typeBianco = WineTypeColors(Color(0xFFF3E7BE), Color(0xFFDCC37C), on = Color(0xFF3B2E10), accent = Color(0xFF7C5F17)),
        typeRosato = WineTypeColors(Color(0xFFF4CFC8), Color(0xFFD98F8B), on = Color(0xFF4A1A22), accent = Color(0xFF7A2E3A)),
    )
    AppStyle(colors, classicTypography(colors), ClassicShapes, ClassicGlyphs)
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun classicTypography(c: ThemeColors): ThemeTypography {
    fun w(n: Int) = FontVariation.Settings(FontVariation.weight(n))
    val garamond = FontFamily(
        Font(R.font.cormorant_garamond, FontWeight.Medium, variationSettings = w(500)),
        Font(R.font.cormorant_garamond, FontWeight.SemiBold, variationSettings = w(600)),
        Font(R.font.cormorant_garamond, FontWeight.Bold, variationSettings = w(700)),
        Font(R.font.cormorant_garamond_italic, FontWeight.Medium, FontStyle.Italic, variationSettings = w(500)),
        Font(R.font.cormorant_garamond_italic, FontWeight.SemiBold, FontStyle.Italic, variationSettings = w(600)),
    )
    val inter = FontFamily(
        Font(R.font.inter, FontWeight.Normal, variationSettings = w(400)),
        Font(R.font.inter, FontWeight.Medium, variationSettings = w(500)),
        Font(R.font.inter, FontWeight.SemiBold, variationSettings = w(600)),
    )
    val display = TextStyle(fontFamily = garamond, fontWeight = FontWeight.SemiBold, color = c.ink, textMotion = TextMotion.Static)
    return ThemeTypography(
        displayFont = garamond,
        labelFont = inter,
        bodyFont = inter,
        titleLarge = display.copy(fontSize = 34.sp, lineHeight = 38.sp),
        titleBar = display.copy(fontSize = 24.sp, lineHeight = 28.sp),
        section = display.copy(fontSize = 22.sp, lineHeight = 26.sp),
        itemTitle = display.copy(fontSize = 20.sp, lineHeight = 24.sp),
        caps = TextStyle(fontFamily = inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.14.em, color = c.muted),
        button = TextStyle(fontFamily = inter, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 16.sp, letterSpacing = 0.12.em, color = c.onPrimary),
        body = TextStyle(fontFamily = inter, fontSize = 16.sp, lineHeight = 24.sp, color = c.ink),
        bodySmall = TextStyle(fontFamily = inter, fontSize = 14.sp, lineHeight = 20.sp, color = c.ink),
        secondary = TextStyle(fontFamily = inter, fontSize = 13.sp, lineHeight = 18.sp, color = c.muted),
        review = TextStyle(fontFamily = garamond, fontWeight = FontWeight.Medium, fontStyle = FontStyle.Italic, fontSize = 19.sp, lineHeight = 27.sp, color = c.ink),
        number = display.copy(fontSize = 36.sp, lineHeight = 40.sp, fontFeatureSettings = "lnum"),
    )
}

private val ClassicShapes = ThemeShapes(
    corner = 16.dp,
    smallCorner = 10.dp,
    border = 1.dp,
    shadow = ShadowKind.Soft,
    pressShift = false,
    ornament = LineKind.Ornate,
    divider = LineKind.Solid,
    texture = false,
    uppercaseLabels = true,
    roundDots = true,
    typedCover = true,
)

/** Un'icona a tratto su griglia 24: [stroke] tracciato, [fill] riempito. */
private class ClassicIcon(stroke: String, fill: String = "") {
    val stroke: Path? = stroke.takeIf { it.isNotBlank() }?.let { PathParser().parsePathString(it).toPath() }
    val fill: Path? = fill.takeIf { it.isNotBlank() }?.let { PathParser().parsePathString(it).toPath() }
}

/** Icone a tratto (griglia 24, tratto 1,6; 2 sotto i 16 dp) e stelle piene. */
private object ClassicGlyphs : GlyphPainter {
    @Composable
    override fun Glyph(glyph: Glyph, color: Color, modifier: Modifier) {
        val icon = icon(glyph)
        Canvas(modifier) {
            val side = minOf(size.width, size.height)
            val k = side / 24f
            val width = if (side < 16.dp.toPx()) 2f else 1.6f
            withTransform({
                translate((size.width - side) / 2f, (size.height - side) / 2f)
                scale(k, k, pivot = Offset.Zero)
            }) {
                icon.fill?.let { drawPath(it, color) }
                icon.stroke?.let { drawPath(it, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }
        }
    }

    override fun DrawScope.star(filledHalves: Int, fill: Color, track: Color) {
        val side = minOf(size.width, size.height)
        val k = side / 24f
        withTransform({
            translate((size.width - side) / 2f, (size.height - side) / 2f)
            scale(k, k, pivot = Offset.Zero)
        }) {
            drawPath(STAR, if (filledHalves >= 2) fill else track)
            if (filledHalves == 1) drawPath(STAR_LEFT, fill)
        }
    }

    private val STAR = PathParser().parsePathString("M12 2.8l2.8 6 6.4.6-4.9 4.3 1.5 6.3L12 16.7 6.2 20l1.5-6.3L2.8 9.4l6.4-.6z").toPath()
    private val STAR_LEFT = PathParser().parsePathString("M12 2.8v13.9L6.2 20l1.5-6.3L2.8 9.4l6.4-.6z").toPath()

    private val cache = HashMap<Glyph, ClassicIcon>()

    private fun icon(g: Glyph): ClassicIcon = cache.getOrPut(g) { define(g) }

    private fun define(g: Glyph): ClassicIcon = when (g) {
        Glyph.Glass -> ClassicIcon("M7.5 3h9c.3 4.6-1.2 8-4.5 8s-4.8-3.4-4.5-8z M7.8 6.5h8.4M12 11v9.5M8.5 20.5h7")
        Glyph.Bottle -> ClassicIcon("M10 2.5h4M10.5 2.5v4.2c0 1-2.5 2.2-2.5 5V20a1.5 1.5 0 0 0 1.5 1.5h5A1.5 1.5 0 0 0 16 20v-8.3c0-2.8-2.5-4-2.5-5V2.5 M8 13h8v4.5H8z")
        Glyph.Search -> ClassicIcon("M4 10.5a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0z M15.5 15.5l5 5")
        Glyph.More -> ClassicIcon("", fill = "M10.7 5.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z M10.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z M10.7 18.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z")
        Glyph.Plus -> ClassicIcon("M12 5v14M5 12h14")
        Glyph.Minus -> ClassicIcon("M5 12h14")
        Glyph.Back -> ClassicIcon("M19 12H5M11 6l-6 6 6 6")
        Glyph.ChevRight -> ClassicIcon("M9 6l6 6-6 6")
        Glyph.ChevDown -> ClassicIcon("M6 9l6 6 6-6")
        Glyph.ChevUp -> ClassicIcon("M6 15l6-6 6 6")
        Glyph.Close -> ClassicIcon("M6 6l12 12M18 6L6 18")
        Glyph.Gear -> ClassicIcon("M7 12a5 5 0 1 0 10 0a5 5 0 1 0 -10 0z M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0z M12 3v2.2M12 18.8V21M3 12h2.2M18.8 12H21M5.6 5.6l1.6 1.6M16.8 16.8l1.6 1.6M5.6 18.4l1.6-1.6M16.8 7.2l1.6-1.6")
        Glyph.Edit -> ClassicIcon("M4 20h4L19 9l-4-4L4 16z M13.5 6.5l4 4")
        Glyph.Trash -> ClassicIcon("M4 7h16M9.5 7V4.5h5V7M6 7l1 13h10l1-13M10 11v6M14 11v6")
        Glyph.Camera -> ClassicIcon("M4 7.5h3.5L9 5h6l1.5 2.5H20a1 1 0 0 1 1 1V18a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V8.5a1 1 0 0 1 1-1z M8.5 13a3.5 3.5 0 1 0 7 0a3.5 3.5 0 1 0 -7 0z")
        Glyph.Gallery -> ClassicIcon("M5 4.5h14a2 2 0 0 1 2 2v11a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-11a2 2 0 0 1 2 -2z M7 9.5a1.5 1.5 0 1 0 3 0a1.5 1.5 0 1 0 -3 0z M3.5 17l5-5 4 4 2.5-2.5 5.5 5")
        Glyph.Check -> ClassicIcon("M5 12.5l4.5 4.5L19 7.5")
        Glyph.Alert -> ClassicIcon("M12 3.5l9.5 16.5h-19z M12 10v4.5M12 17.2v.3")
        Glyph.Lock -> ClassicIcon("M7 10.5h10a2 2 0 0 1 2 2v6a2 2 0 0 1 -2 2h-10a2 2 0 0 1 -2 -2v-6a2 2 0 0 1 2 -2z M8 10.5V8a4 4 0 0 1 8 0v2.5")
        Glyph.User -> ClassicIcon("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0z M4.5 20.5c.8-3.8 3.8-6 7.5-6s6.7 2.2 7.5 6")
        Glyph.People -> ClassicIcon("M5.8 8.5a3.2 3.2 0 1 0 6.4 0a3.2 3.2 0 1 0 -6.4 0z M13.9 9.5a2.6 2.6 0 1 0 5.2 0a2.6 2.6 0 1 0 -5.2 0z M3 19.5c.6-3.2 3-5 6-5s5.4 1.8 6 5M15 14.6c2.8-.3 5.2 1.3 6 4.4")
        Glyph.Chart -> ClassicIcon("M4 20h16M7 20v-6M11 20V8M15 20v-8M19 20V5")
        Glyph.Save -> ClassicIcon("M5 3.5h11l3.5 3.5v12.5a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z M8 3.5v5h7v-5M7.5 20.5v-6h9v6")
        Glyph.Sparkle -> ClassicIcon("M11 3l1.8 5.2L18 10l-5.2 1.8L11 17l-1.8-5.2L4 10l5.2-1.8z M18.5 15l.7 1.8 1.8.7-1.8.7-.7 1.8-.7-1.8-1.8-.7 1.8-.7z")
        Glyph.Phone -> ClassicIcon("M9 2.5h6a2 2 0 0 1 2 2v15a2 2 0 0 1 -2 2h-6a2 2 0 0 1 -2 -2v-15a2 2 0 0 1 2 -2z M11 18.5h2")
        Glyph.Calendar -> ClassicIcon("M5.5 5h13a2 2 0 0 1 2 2v11.5a2 2 0 0 1 -2 2h-13a2 2 0 0 1 -2 -2v-11.5a2 2 0 0 1 2 -2z M3.5 9.5h17M8 3v4M16 3v4")
        Glyph.Swap -> ClassicIcon("M7 4v14M4 7l3-3 3 3M17 20V6M14 17l3 3 3-3")
        Glyph.Download -> ClassicIcon("M12 3.5v11M7.5 10l4.5 4.5 4.5-4.5M4 16.5V20h16v-3.5")
        Glyph.Upload -> ClassicIcon("M12 15V4M7.5 8.5L12 4l4.5 4.5M4 16.5V20h16v-3.5")
        Glyph.Pause -> ClassicIcon("M9 5v14M15 5v14")
        Glyph.Play -> ClassicIcon("M8 5l11 7-11 7z")
        Glyph.Rack -> ClassicIcon(
            "M5 3.5h14a1.5 1.5 0 0 1 1.5 1.5v14a1.5 1.5 0 0 1 -1.5 1.5h-14a1.5 1.5 0 0 1 -1.5 -1.5v-14a1.5 1.5 0 0 1 1.5 -1.5z",
            fill = "M6.6 8a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z M10.6 8a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z M14.6 8a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z " +
                "M6.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z M10.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z M14.6 12a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z " +
                "M6.6 16a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z M10.6 16a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z M14.6 16a1.4 1.4 0 1 0 2.8 0a1.4 1.4 0 1 0 -2.8 0z",
        )
        Glyph.Tag -> ClassicIcon(
            "M3.5 12V5a1.5 1.5 0 0 1 1.5 -1.5h7l8.4 8.4a1.5 1.5 0 0 1 0 2.1l-6.4 6.4a1.5 1.5 0 0 1 -2.1 0z",
            fill = "M7 8a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0z",
        )
        Glyph.Grape -> ClassicIcon("M5.7 10a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z M10.2 10a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z M14.7 10a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z M7.9 14.2a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z M12.5 14.2a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z M10.2 18.4a2.3 2.3 0 1 0 4.6 0a2.3 2.3 0 1 0 -4.6 0z M12.5 7.7V3.5M12.5 5c1.5-1.8 3.8-2 5.5-1.2-.8 1.8-3 2.6-5.5 1.2")
    }
}

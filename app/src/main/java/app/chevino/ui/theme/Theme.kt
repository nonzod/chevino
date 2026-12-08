package app.chevino.ui.theme

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.WineColor
import app.chevino.ui.common.Glyph

// ---------------------------------------------------------------------------------------------
// Temi disponibili
// ---------------------------------------------------------------------------------------------

/**
 * I temi grafici dell'app. Per aggiungerne uno: crea un [AppStyle] (vedi PixelStyle.kt e
 * ClassicStyle.kt), aggiungi qui la voce e le stringhe del nome.
 */
enum class ThemeId(val key: String, @StringRes val label: Int, @StringRes val description: Int) {
    PIXEL("pixel", R.string.theme_pixel, R.string.theme_pixel_desc),
    CLASSIC("classic", R.string.theme_classic, R.string.theme_classic_desc);

    val style: AppStyle
        get() = when (this) {
            PIXEL -> PixelStyle
            CLASSIC -> ClassicStyle
        }

    companion object {
        val Default = PIXEL
        fun fromKey(key: String?): ThemeId = entries.firstOrNull { it.key == key } ?: Default
    }
}

/** Tutto ciò che distingue un tema: colori, testi, forme e disegno di icone e stelle. */
class AppStyle(
    val colors: ThemeColors,
    val type: ThemeTypography,
    val shapes: ThemeShapes,
    val glyphs: GlyphPainter,
) {
    internal val materialColors: ColorScheme by lazy { colors.toMaterial() }
    internal val materialType: Typography by lazy { type.toMaterial() }
    internal val materialShapes: Shapes by lazy {
        val s = RoundedCornerShape(shapes.corner)
        Shapes(extraSmall = RoundedCornerShape(shapes.smallCorner), small = RoundedCornerShape(shapes.smallCorner), medium = s, large = s, extraLarge = s)
    }
}

/**
 * Colori per ruolo. I commenti dicono dove si usano, così un nuovo tema sa cosa sta cambiando.
 * Tra parentesi il valore nel tema Pixel.
 */
data class ThemeColors(
    /** Testo principale, icone su fondo chiaro (inchiostro). */
    val ink: Color,
    /** Bordo di card, campi, pulsanti (inchiostro). */
    val outline: Color,
    /** Colore del marchio: pulsante principale, selezioni, spunte (bordeaux). */
    val primary: Color,
    /** Testo e icone sopra [primary] (carta). */
    val onPrimary: Color,
    /** Variante scura del marchio: barra delle schede, card "scure" (bordeaux scuro). */
    val primaryDark: Color,
    /** Testo e icone sopra fondi scuri: [primaryDark], [night], [ink] (crema). */
    val onDark: Color,
    /** Testo secondario sopra fondi scuri (crema spento). */
    val onDarkMuted: Color,
    /** Fondo delle schermate (crema). */
    val background: Color,
    /** Fondo di card, pulsanti secondari, menu, dialoghi (carta). */
    val surface: Color,
    /** Fondo alternativo: riquadri informativi, voci aperte (sabbia). */
    val surfaceAlt: Color,
    /** Fondo dei campi di testo dentro i dialoghi e i gruppi (bianco). */
    val field: Color,
    /** Decori, stelle, filetti (oro). */
    val accent: Color,
    /** Testo in colore d'accento su fondo chiaro (oro scuro). */
    val accentText: Color,
    /** Accento su fondo scuro: icone e bordi su bordeaux/notte (oro chiaro). */
    val accentOnDark: Color,
    /** Testo secondario su fondo chiaro. */
    val muted: Color,
    /** Stelle vuote, binari, interruttori spenti. */
    val track: Color,
    /** Divisori tra le righe. */
    val divider: Color,
    /** Fondo fotocamera e ombre dei dialoghi (notte). */
    val night: Color,
    /** Pulsanti sopra la fotocamera. */
    val nightRaised: Color,
    val error: Color,
    /** Medaglia di bronzo nelle statistiche. */
    val bronze: Color,
    /** Legno del portabottiglie. */
    val wood: Color,
    /** Venature, fori e ombre del portabottiglie. */
    val woodDark: Color,
    // Colori per colore del vino: miniature senza foto e, se il tema lo prevede, copertina del dettaglio.
    val typeRosso: WineTypeColors,
    val typeBianco: WineTypeColors,
    val typeRosato: WineTypeColors,
) {
    fun wineColor(color: WineColor?): WineTypeColors = when (color) {
        WineColor.ROSSO, null -> typeRosso
        WineColor.BIANCO -> typeBianco
        WineColor.ROSATO -> typeRosato
    }

    internal fun toMaterial(): ColorScheme = lightColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryDark,
        onPrimaryContainer = onDark,
        secondary = muted,
        onSecondary = onPrimary,
        secondaryContainer = surfaceAlt,
        onSecondaryContainer = ink,
        tertiary = accentText,
        onTertiary = onPrimary,
        background = background,
        onBackground = ink,
        surface = background,
        onSurface = ink,
        surfaceVariant = surfaceAlt,
        onSurfaceVariant = muted,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceAlt,
        outline = outline,
        outlineVariant = divider,
        error = error,
        onError = onPrimary,
        inverseSurface = ink,
        inverseOnSurface = onDark,
        inversePrimary = accentOnDark,
    )
}

/**
 * Colori di un colore di vino (bianco, rosato, rosso): fondo sfumato da [top] a [bottom] (uguali = fondo pieno), [on] per
 * testo e icone sopra, [accent] per i decori sopra.
 */
@Immutable
data class WineTypeColors(val top: Color, val bottom: Color = top, val on: Color, val accent: Color) {
    val isGradient: Boolean get() = top != bottom

    /**
     * Sfumatura dall'alto (leggermente a destra) verso il basso, come nel design (165°). Creata una
     * volta sola: un pennello nuovo a ogni lettura farebbe ridisegnare e ricreare lo shader a ogni
     * ricomposizione.
     */
    val brush: Brush = object : ShaderBrush() {
        override fun createShader(size: Size): Shader = LinearGradientShader(
            from = Offset(size.width * 0.63f, 0f),
            to = Offset(size.width * 0.37f, size.height),
            colors = listOf(top, bottom),
        )
    }
}

/** Famiglie e stili di testo. Gli stili hanno già il colore di default del ruolo. */
data class ThemeTypography(
    /** Titoli e numeri. */
    val displayFont: FontFamily,
    /** Etichette e pulsanti. */
    val labelFont: FontFamily,
    /** Testo corrente. */
    val bodyFont: FontFamily,
    /** Titolo grande delle schede Home. */
    val titleLarge: TextStyle,
    /** Titolo della top bar delle schermate secondarie. */
    val titleBar: TextStyle,
    /** Titolo di sezione. */
    val section: TextStyle,
    /** Nome di un vino in una riga di lista. */
    val itemTitle: TextStyle,
    /** Etichetta piccola (nel tema Pixel: maiuscola). */
    val caps: TextStyle,
    /** Testo dei pulsanti. */
    val button: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val secondary: TextStyle,
    /** Recensione di una bevuta. */
    val review: TextStyle,
    /** Numeri grandi (contatori, voti). */
    val number: TextStyle,
) {
    internal fun toMaterial(): Typography = Typography(
        displaySmall = number,
        headlineLarge = titleLarge,
        headlineMedium = titleLarge.copy(fontSize = 28.sp),
        headlineSmall = titleBar,
        titleLarge = titleBar,
        titleMedium = itemTitle,
        titleSmall = itemTitle.copy(fontSize = 16.sp),
        bodyLarge = body,
        bodyMedium = bodySmall,
        bodySmall = secondary,
        labelLarge = button.copy(color = Color.Unspecified),
        labelMedium = caps.copy(color = Color.Unspecified),
        labelSmall = caps.copy(fontSize = 10.sp, color = Color.Unspecified),
    )
}

/** Come si disegna l'ombra dei riquadri. */
enum class ShadowKind {
    /** Ombra piena spostata in basso a destra, senza sfumatura (pixel art). */
    Hard,
    /** Ombra sfumata sotto il riquadro (elevazione). */
    Soft,
    None,
}

/** Come si disegnano filetti e divisori. */
enum class LineKind {
    /** Tratti quadrati (pixel). */
    Dashed,
    /** Linea sottile piena. */
    Solid,
    /** Linea sottile con un rombo al centro (filetto da etichetta). */
    Ornate,
    None,
}

/**
 * Forme e decori. Le misure di ombra passate ai componenti (shadow = 4.dp…) restano le stesse in
 * tutti i temi: è [shadow] a decidere come diventano.
 */
data class ThemeShapes(
    /** Raggio degli angoli di card, pulsanti, campi, dialoghi. */
    val corner: Dp,
    /** Raggio degli angoli dei riquadri piccoli: chip, tag, caselle, miniature. */
    val smallCorner: Dp,
    /** Spessore dei bordi. */
    val border: Dp,
    val shadow: ShadowKind,
    /** I pulsanti premuti "scendono" sulla loro ombra. */
    val pressShift: Boolean,
    /** Filetto sotto le intestazioni ([Ornament]). */
    val ornament: LineKind,
    /** Divisore tra le righe di una lista. */
    val divider: LineKind,
    /** Retino di puntini sui fondi pieni (icone grandi, segnaposti). */
    val texture: Boolean,
    /** Le etichette e i pulsanti si scrivono in maiuscolo. */
    val uppercaseLabels: Boolean,
    /** Pallini di caricamento rotondi (altrimenti quadrati). */
    val roundDots: Boolean,
    /**
     * La copertina del dettaglio vino prende il colore del vino ([WineTypeColors]); frizzanti e spumanti ci aggiungono le bollicine.
     * Come la si disegna lo decide [blocky]: fondo piatto con retino e linea d'inchiostro in basso,
     * oppure sfumatura con il contenuto su un foglio dagli angoli arrotondati.
     * Spento: fondo [ThemeColors.primary] per tutti i tipi.
     */
    val typedCover: Boolean = false,
    /**
     * Disegni "a blocchi" propri della pixel art: barre segmentate, riflessi a fascia, pulsante di
     * scatto a gradini, spinner a quadratini, copertina piatta con perlage a quadratini.
     * Spento, si usano forme continue e arrotondate.
     */
    val blocky: Boolean = false,
)

/** Disegna le icone e le stelle del voto. */
interface GlyphPainter {
    /** Icona [glyph] centrata nell'area, colore [color]. */
    @Composable
    fun Glyph(glyph: Glyph, color: Color, modifier: androidx.compose.ui.Modifier)

    /** Stella del voto: [filledHalves] 0 = vuota, 1 = mezza, 2 = piena. */
    fun DrawScope.star(filledHalves: Int, fill: Color, track: Color)
}

// ---------------------------------------------------------------------------------------------
// Tema corrente
// ---------------------------------------------------------------------------------------------

/**
 * Il tema scelto. È uno stato Compose: chi legge i token durante la composizione o il disegno
 * viene aggiornato da solo quando il tema cambia. Si salva nelle preferenze dell'app.
 */
object ThemeState {
    private const val PREFS = "ui"
    private const val KEY = "theme"

    var id by mutableStateOf(ThemeId.Default)
        private set

    val style: AppStyle get() = id.style

    /** Da chiamare all'avvio, prima di disegnare: legge il tema salvato. */
    fun init(context: Context) {
        id = ThemeId.fromKey(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))
    }

    fun select(context: Context, theme: ThemeId) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, theme.key).apply()
        id = theme
    }
}

/**
 * Token del tema corrente, da usare nelle schermate al posto dei valori fissi
 * (es. `Tokens.Primary`, `Tokens.Body`).
 */
object Tokens {
    private val c: ThemeColors get() = ThemeState.style.colors
    private val t: ThemeTypography get() = ThemeState.style.type
    val shapes: ThemeShapes get() = ThemeState.style.shapes
    val glyphs: GlyphPainter get() = ThemeState.style.glyphs

    // Colori
    val Ink get() = c.ink
    val Outline get() = c.outline
    val Primary get() = c.primary
    val OnPrimary get() = c.onPrimary
    val PrimaryDark get() = c.primaryDark
    val OnDark get() = c.onDark
    val OnDarkMuted get() = c.onDarkMuted
    val Background get() = c.background
    val Surface get() = c.surface
    val SurfaceAlt get() = c.surfaceAlt
    val Field get() = c.field
    val Accent get() = c.accent
    val AccentText get() = c.accentText
    val AccentOnDark get() = c.accentOnDark
    val Muted get() = c.muted
    val Track get() = c.track
    val Divider get() = c.divider
    val Night get() = c.night
    val NightRaised get() = c.nightRaised
    val Error get() = c.error
    val Bronze get() = c.bronze
    val Wood get() = c.wood
    val WoodDark get() = c.woodDark
    fun wineColor(color: WineColor?): WineTypeColors = c.wineColor(color)

    // Famiglie
    val DisplayFont get() = t.displayFont
    val LabelFont get() = t.labelFont
    val BodyFont get() = t.bodyFont

    // Stili di testo
    val TitleLarge get() = t.titleLarge
    val TitleBar get() = t.titleBar
    val Section get() = t.section
    val ItemTitle get() = t.itemTitle
    val Caps get() = t.caps
    val Button get() = t.button
    val Body get() = t.body
    val BodySmall get() = t.bodySmall
    val Secondary get() = t.secondary
    val Review get() = t.review
    val Number get() = t.number

    /** Testo di un'etichetta o di un pulsante, in maiuscolo se il tema lo vuole. */
    fun label(text: String): String = if (shapes.uppercaseLabels) text.uppercase() else text
}

/**
 * Applica il tema corrente ([ThemeState]). I temi sono pensati solo in chiaro: non seguono il
 * tema scuro di sistema.
 */
@Composable
fun ChevinoTheme(content: @Composable () -> Unit) {
    val style = ThemeState.style
    MaterialTheme(
        colorScheme = remember(style) { style.materialColors },
        typography = remember(style) { style.materialType },
        shapes = remember(style) { style.materialShapes },
        content = content,
    )
}

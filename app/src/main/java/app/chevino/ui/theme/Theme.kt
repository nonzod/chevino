package app.chevino.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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

/**
 * Stile "pixel art elegante": bordeaux, crema e oro su inchiostro, niente angoli arrotondati,
 * bordi da 2 dp e ombre piene. I valori vengono dal canvas di design (Chevino — Redesign).
 */
object Px {
    // Colori
    val Ink = Color(0xFF241318)
    val Bordeaux = Color(0xFF6E1A2B)
    val BordeauxDark = Color(0xFF4A0F1C)
    val Cream = Color(0xFFF3E9D6)
    val Paper = Color(0xFFFBF5EA)
    val Sand = Color(0xFFEAD9C0)
    val Gold = Color(0xFF9A7020)        // decori e stelle
    val GoldText = Color(0xFF7A5900)    // testo oro su fondo chiaro
    val GoldLight = Color(0xFFE6C46E)   // oro su fondo scuro
    val CreamDim = Color(0xFFE8D5B5)    // testo secondario su fondo scuro
    val Muted = Color(0xFF6B5458)       // testo secondario su fondo chiaro
    val Track = Color(0xFFDCCBAE)       // stelle vuote, binari
    val Dotted = Color(0xFFCDB99A)      // divisori punteggiati
    val Night = Color(0xFF1B0D10)       // fondo fotocamera
    val Error = Color(0xFF9E1B1B)

    // Colori per tipo di vino (miniature senza foto)
    val TypeRosso = Color(0xFF6E1A2B)
    val TypeBianco = Color(0xFFC9A04A)
    val TypeRosato = Color(0xFFC76B78)
    val TypeBollicine = Color(0xFFB8A15A)
    val TypeDolce = Color(0xFF8A5A12)
    val TypeFortificato = Color(0xFF5A2E1A)

    // Famiglie
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    val Pixel = FontFamily(
        Font(R.font.pixelify_sans, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.pixelify_sans, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
        Font(R.font.pixelify_sans, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.pixelify_sans, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
    )
    val Label = FontFamily(Font(R.font.silkscreen_regular, FontWeight.Normal))

    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    val Serif = FontFamily(
        Font(R.font.lora, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
        Font(R.font.lora, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
        Font(R.font.lora_italic, FontWeight.Normal, FontStyle.Italic, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    )

    // Stili di testo ricorrenti
    /** Titolo grande delle schede Home (30 sp). */
    val TitleLarge = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, lineHeight = 32.sp, color = Ink)
    /** Titolo della top bar delle schermate secondarie (22 sp). */
    val TitleBar = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 26.sp, color = Ink)
    /** Titolo di sezione (20 sp). */
    val Section = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp, color = Ink)
    /** Nome di un vino in una riga di lista (18 sp). */
    val ItemTitle = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 21.sp, color = Ink)
    /** Etichetta maiuscola (Silkscreen 11 sp). */
    val Caps = TextStyle(fontFamily = Label, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.04.em, color = Muted)
    /** Testo dei pulsanti (Silkscreen 13 sp). */
    val Button = TextStyle(fontFamily = Label, fontSize = 13.sp, lineHeight = 16.sp, color = Paper)
    val Body = TextStyle(fontFamily = Serif, fontSize = 16.sp, lineHeight = 24.sp, color = Ink)
    val BodySmall = TextStyle(fontFamily = Serif, fontSize = 14.sp, lineHeight = 21.sp, color = Ink)
    val Secondary = TextStyle(fontFamily = Serif, fontSize = 13.sp, lineHeight = 18.sp, color = Muted)
    val Review = TextStyle(fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 15.sp, lineHeight = 22.sp, color = Ink)
    /** Numeri grandi (contatori, voti). */
    val Number = TextStyle(fontFamily = Pixel, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 34.sp, color = Ink)
}

/** Maiuscolo per le etichette Silkscreen: i testi restano normali in strings.xml. */
fun String.caps(): String = uppercase()

private val Colors = lightColorScheme(
    primary = Px.Bordeaux,
    onPrimary = Px.Paper,
    primaryContainer = Px.BordeauxDark,
    onPrimaryContainer = Px.Cream,
    secondary = Px.Muted,
    onSecondary = Px.Paper,
    secondaryContainer = Px.Sand,
    onSecondaryContainer = Px.Ink,
    tertiary = Px.GoldText,
    onTertiary = Px.Paper,
    background = Px.Cream,
    onBackground = Px.Ink,
    surface = Px.Cream,
    onSurface = Px.Ink,
    surfaceVariant = Px.Sand,
    onSurfaceVariant = Px.Muted,
    surfaceContainerLowest = Px.Paper,
    surfaceContainerLow = Px.Paper,
    surfaceContainer = Px.Paper,
    surfaceContainerHigh = Px.Paper,
    surfaceContainerHighest = Px.Sand,
    outline = Px.Ink,
    outlineVariant = Px.Dotted,
    error = Px.Error,
    onError = Px.Paper,
    inverseSurface = Px.Ink,
    inverseOnSurface = Px.Cream,
    inversePrimary = Px.GoldLight,
)

private val Type = Typography(
    displaySmall = Px.Number,
    headlineLarge = Px.TitleLarge,
    headlineMedium = Px.TitleLarge.copy(fontSize = 28.sp),
    headlineSmall = Px.TitleBar,
    titleLarge = Px.TitleBar,
    titleMedium = Px.ItemTitle,
    titleSmall = Px.ItemTitle.copy(fontSize = 16.sp),
    bodyLarge = Px.Body,
    bodyMedium = Px.BodySmall,
    bodySmall = Px.Secondary,
    labelLarge = Px.Button.copy(color = Color.Unspecified),
    labelMedium = Px.Caps.copy(color = Color.Unspecified),
    labelSmall = Px.Caps.copy(fontSize = 10.sp, color = Color.Unspecified),
)

/** Il design è pensato solo in chiaro: il tema non segue il tema scuro di sistema. */
@Composable
fun ChevinoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, shapes = androidx.compose.material3.Shapes(
        extraSmall = androidx.compose.foundation.shape.CutCornerShape(0.dp),
        small = androidx.compose.foundation.shape.CutCornerShape(0.dp),
        medium = androidx.compose.foundation.shape.CutCornerShape(0.dp),
        large = androidx.compose.foundation.shape.CutCornerShape(0.dp),
        extraLarge = androidx.compose.foundation.shape.CutCornerShape(0.dp),
    ), content = content)
}

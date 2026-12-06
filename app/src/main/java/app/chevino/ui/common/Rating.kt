package app.chevino.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.Rating
import app.chevino.ui.theme.Px
import java.text.NumberFormat

/** "3,5" o "3.5" secondo la lingua del telefono; le stelle intere senza decimali. */
fun formatStars(stars: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1; minimumFractionDigits = 0 }.format(stars)

private val STAR_FULL = parseRects("M5 0h2v2H5z M4 2h4v1H4z M0 3h12v1H0z M1 4h10v1H1z M2 5h8v1H2z M3 6h6v2H3z M2 8h8v1H2z M2 9h3v1H2z M7 9h3v1H7z M1 10h3v1H1z M8 10h3v1H8z")
private val STAR_LEFT = parseRects("M5 0h1v2H5z M4 2h2v1H4z M0 3h6v1H0z M1 4h5v1H1z M2 5h4v1H2z M3 6h3v2H3z M2 8h4v1H2z M2 9h3v1H2z M1 10h3v1H1z")

/** Stella pixel: [filledHalves] 0 = vuota, 1 = mezza, 2 = piena. */
@Composable
private fun PixelStar(filledHalves: Int, size: Dp, fill: Color = Px.Gold, track: Color = Px.Track) {
    Canvas(Modifier.size(size)) {
        drawPixelRects(STAR_FULL, if (filledHalves >= 2) fill else track)
        if (filledHalves == 1) drawPixelRects(STAR_LEFT, fill)
    }
}

/**
 * Stelline pixel in sola lettura. [halves] può essere una media non arrotondata: si arrotonda al mezzo punto.
 * Taglie consigliate: 12 (liste), 24 (scheda vino), 36 (voto grande).
 */
@Composable
fun RatingStars(
    halves: Double,
    modifier: Modifier = Modifier,
    size: Dp = 12.dp,
    showNumber: Boolean = true,
    numberStyle: TextStyle = Px.ItemTitle.copy(fontSize = (if (size >= 24.dp) 20 else 14).sp),
) {
    val rating = Rating.fromStars(halves / 2.0)
    val label = stringResource(R.string.rating_cd, formatStars(rating.stars))
    Row(
        modifier.semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (size >= 24.dp) 4.dp else 2.dp),
    ) {
        repeat(5) { i -> PixelStar((rating.halves - i * 2).coerceIn(0, 2), size) }
        if (showNumber) Text(" " + formatStars(rating.stars), style = numberStyle)
    }
}

/**
 * Voto modificabile: toccando la metà sinistra di una stella si dà il mezzo punto,
 * la metà destra il punto intero. Si può anche trascinare il dito.
 */
@Composable
fun RatingBar(rating: Rating, onChange: (Rating) -> Unit, modifier: Modifier = Modifier, starSize: Dp = 36.dp, showNumber: Boolean = true) {
    val current by rememberUpdatedState(onChange)
    val gap = 4.dp
    val stepPx = with(LocalDensity.current) { (starSize + gap).toPx() }
    val starPx = with(LocalDensity.current) { starSize.toPx() }
    fun pick(x: Float) {
        val star = (x / stepPx).toInt()
        val within = x - star * stepPx
        val halves = star * 2 + if (within < starPx / 2f) 1 else 2
        current(Rating(halves.coerceIn(Rating.MIN_HALVES, Rating.MAX_HALVES)))
    }
    val label = stringResource(R.string.rating_cd, formatStars(rating.stars))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier
                .width(starSize * 5 + gap * 4)
                .semantics { contentDescription = label }
                .pointerInput(Unit) { detectTapGestures { pick(it.x) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> pick(change.position.x) } },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                repeat(5) { i -> PixelStar((rating.halves - i * 2).coerceIn(0, 2), starSize) }
            }
        }
        if (showNumber) Text(formatStars(rating.stars), style = Px.Number)
    }
}

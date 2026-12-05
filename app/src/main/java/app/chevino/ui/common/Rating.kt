package app.chevino.ui.common

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalDensity
import app.chevino.R
import app.chevino.core.model.Rating
import java.text.NumberFormat

/** "3,5" o "3.5" secondo la lingua del telefono; le stelle intere senza decimali. */
fun formatStars(stars: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 1; minimumFractionDigits = 0 }.format(stars)

/** Stelline in sola lettura. [halves] può essere una media non arrotondata: si arrotonda al mezzo punto. */
@Composable
fun RatingStars(halves: Double, modifier: Modifier = Modifier, size: Dp = 16.dp, showNumber: Boolean = true) {
    val rating = Rating.fromStars(halves / 2.0)
    val label = stringResource(R.string.rating_cd, formatStars(rating.stars))
    Row(modifier.semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically) {
        repeat(5) { i -> StarIcon(i, rating.halves, size) }
        if (showNumber) {
            Text(
                " " + formatStars(rating.stars),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StarIcon(index: Int, halves: Int, size: Dp) {
    val filledHalves = halves - index * 2
    val icon = when {
        filledHalves >= 2 -> Icons.Filled.Star
        filledHalves == 1 -> Icons.AutoMirrored.Filled.StarHalf
        else -> Icons.Filled.StarBorder
    }
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(size))
}

/**
 * Voto modificabile: toccando la metà sinistra di una stella si dà il mezzo punto,
 * la metà destra il punto intero. Si può anche trascinare il dito.
 */
@Composable
fun RatingBar(rating: Rating, onChange: (Rating) -> Unit, modifier: Modifier = Modifier, starSize: Dp = 40.dp) {
    val current by rememberUpdatedState(onChange)
    val starPx = with(LocalDensity.current) { starSize.toPx() }
    fun pick(x: Float) {
        val halves = (x / (starPx / 2f)).toInt() + 1
        current(Rating(halves.coerceIn(Rating.MIN_HALVES, Rating.MAX_HALVES)))
    }
    val label = stringResource(R.string.rating_cd, formatStars(rating.stars))
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Box(
            Modifier
                .width(starSize * 5)
                .semantics { contentDescription = label }
                .pointerInput(Unit) { detectTapGestures { pick(it.x) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> pick(change.position.x) } },
        ) {
            Row { repeat(5) { i -> StarIcon(i, rating.halves, starSize) } }
        }
        Text(
            "  " + formatStars(rating.stars),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

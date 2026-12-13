package app.chevino.ui.common

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Testo che, se non entra nelle righe concesse o deve spezzare una parola a metà, rimpicciolisce il
 * carattere (e l'interlinea) fino a [minFontSize] prima di troncarsi: serve con caratteri e schermo
 * ingranditi dalle impostazioni di sistema. Il colore va messo nello [style].
 *
 * Non usa l'autoSize di Compose: nella 1.8 non considera "non entra" una parola spezzata a capo
 * né le righe oltre maxLines, e il testo restava grande e tagliato.
 * Misura con BoxWithConstraints: non va messo dentro IntrinsicSize.
 */
@Composable
fun ShrinkText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    minFontSize: TextUnit = 10.sp,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxWidth = constraints.maxWidth
        val fitted = remember(text, style, maxWidth, maxLines, minFontSize, measurer) {
            val max = style.fontSize
            if (maxWidth == Constraints.Infinity || !max.isSp || !minFontSize.isSp || max.value <= minFontSize.value) {
                style
            } else {
                var size = max.value
                var candidate = style
                while (true) {
                    candidate = style.scaledTo(size / max.value)
                    val layout = measurer.measure(text, candidate, constraints = Constraints(maxWidth = maxWidth))
                    if (layout.fits(text, maxLines) || size <= minFontSize.value) break
                    size = (size - 0.5f).coerceAtLeast(minFontSize.value)
                }
                candidate
            }
        }
        Text(text, style = fitted, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

private fun TextStyle.scaledTo(factor: Float): TextStyle =
    if (factor >= 1f) {
        this
    } else {
        copy(
            fontSize = fontSize * factor,
            lineHeight = if (lineHeight.isSp) lineHeight * factor else lineHeight,
        )
    }

/** Entra se sta nelle righe concesse e nessuna riga va a capo a metà di una parola. */
private fun TextLayoutResult.fits(text: String, maxLines: Int): Boolean {
    if (lineCount > maxLines || didOverflowWidth) return false
    for (line in 0 until lineCount - 1) {
        val end = getLineEnd(line)
        if (end <= 0 || end >= text.length) continue
        val before = text[end - 1]
        if (!before.isWhitespace() && before != '-' && !text[end].isWhitespace()) return false
    }
    return true
}

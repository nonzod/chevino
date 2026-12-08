package app.chevino.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Canvas
import app.chevino.ui.theme.LineKind
import app.chevino.ui.theme.Tokens
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------------------------
// Testi e decori
// ---------------------------------------------------------------------------------------------

/** Etichetta piccola (nel tema Pixel: maiuscola in Silkscreen). */
@Composable
fun CapsText(text: String, modifier: Modifier = Modifier, color: Color = Tokens.Muted, style: TextStyle = Tokens.Caps, maxLines: Int = Int.MAX_VALUE) {
    Text(Tokens.label(text), modifier, style = style.copy(color = color), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** Filetto sotto le intestazioni e tra le sezioni (nel tema Pixel: tratteggio oro a pixel). */
@Composable
fun Ornament(modifier: Modifier = Modifier, color: Color = Tokens.Accent) {
    val kind = Tokens.shapes.ornament
    if (kind == LineKind.None) return
    val h = if (kind == LineKind.Ornate) 8.dp else 4.dp
    Canvas(modifier.fillMaxWidth().height(h)) { drawLine(kind, color, 4.dp.toPx(), 1.dp.toPx()) }
}

/** Divisore tra le righe di una lista (nel tema Pixel: punteggiato da 2 dp). */
@Composable
fun AppDivider(modifier: Modifier = Modifier, color: Color = Tokens.Divider) {
    val kind = Tokens.shapes.divider
    if (kind == LineKind.None) return
    Canvas(modifier.fillMaxWidth().height(2.dp)) { drawLine(kind, color, 2.dp.toPx(), 1.dp.toPx()) }
}

/** Linea a tratti quadrati ([dash]) o piena (spessa [solid], centrata in altezza). */
private fun DrawScope.drawLine(kind: LineKind, color: Color, dash: Float, solid: Float) {
    when (kind) {
        LineKind.Dashed -> {
            var x = 0f
            while (x < size.width) {
                drawRect(color, Offset(x, 0f), Size(dash, size.height))
                x += dash * 2
            }
        }
        LineKind.Solid -> drawRect(color, Offset(0f, (size.height - solid) / 2f), Size(size.width, solid))
        LineKind.Ornate -> {
            // Filetto con un rombo al centro: linea, spazio, rombo, spazio, linea.
            val cy = size.height / 2f
            val r = size.height * 0.8f
            val gap = r + size.height * 0.6f
            val cx = size.width / 2f
            drawRect(color, Offset(0f, cy - solid / 2f), Size(cx - gap, solid))
            drawRect(color, Offset(cx + gap, cy - solid / 2f), Size(size.width - cx - gap, solid))
            drawPath(
                androidx.compose.ui.graphics.Path().apply {
                    moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
                },
                color,
            )
        }
        LineKind.None -> Unit
    }
}

/** Filo di separazione a tutta larghezza (spessore del bordo del tema). */
@Composable
fun AppRule(modifier: Modifier = Modifier, color: Color = Tokens.Outline) {
    Box(modifier.fillMaxWidth().height(Tokens.shapes.border).background(color))
}

/** Tre puntini che si accendono in sequenza, al posto dello spinner. */
@Composable
fun LoadingDots(modifier: Modifier = Modifier) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(350); step = (step + 1) % 3 } }
    val shape = if (Tokens.shapes.roundDots) CircleShape else androidx.compose.ui.graphics.RectangleShape
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(3) { Box(Modifier.size(8.dp).background(if (it == step) Tokens.Primary else Tokens.Track, shape)) }
    }
}

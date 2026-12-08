package app.chevino.ui.common

import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import kotlin.math.roundToInt
import app.chevino.core.model.WineColor
import app.chevino.ui.theme.ShadowKind
import app.chevino.ui.theme.Tokens
import app.chevino.ui.theme.WineTypeColors

/*
 * Componenti condivisi. Non contengono valori grafici fissi: colori, testi, angoli, bordi, ombre
 * e decori arrivano dal tema corrente ([Tokens]), così le schermate cambiano aspetto col tema.
 */

// ---------------------------------------------------------------------------------------------
// Modificatori
// ---------------------------------------------------------------------------------------------

/** Raggio degli angoli per un riquadro di queste dimensioni: i riquadri piccoli usano lo smallCorner. */
private fun Density.cornerFor(size: Size, corner: Dp = Tokens.shapes.corner, smallCorner: Dp = Tokens.shapes.smallCorner): Float {
    val min = minOf(size.width, size.height)
    val r = (if (min < 64.dp.toPx()) smallCorner else corner).toPx()
    return r.coerceAtMost(min / 2f)
}

/** La forma dei riquadri: rettangolo, o rettangolo arrotondato ([smallCorner] sotto i 64 dp). */
data class FrameShape(val corner: Dp, val smallCorner: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = density.cornerFor(size, corner, smallCorner)
        val rect = androidx.compose.ui.geometry.Rect(Offset.Zero, size)
        return if (r <= 0f) Outline.Rectangle(rect) else Outline.Rounded(RoundRect(rect, CornerRadius(r)))
    }
}

/**
 * Riquadro del tema: fondo pieno, bordo e (facoltativa) ombra. Nel tema Pixel l'ombra è piena in
 * basso a destra e disegnata fuori dai limiti: lascia almeno [shadow] di spazio a destra e sotto.
 * Con angoli arrotondati il contenuto viene ritagliato sulla forma.
 */
fun Modifier.frame(
    background: Color = Tokens.Surface,
    border: Color = Tokens.Outline,
    borderWidth: Dp = Tokens.shapes.border,
    shadow: Dp = 0.dp,
    shadowColor: Color = Tokens.Ink,
): Modifier {
    val shapes = Tokens.shapes
    val rounded = shapes.corner > 0.dp || shapes.smallCorner > 0.dp
    val behind = drawWithCache {
        // Il Paint dell'ombra morbida si crea una volta per dimensione, non a ogni frame.
        val softPaint = if (shapes.shadow == ShadowKind.Soft && shadow > 0.dp && background.alpha > 0f) {
            val sp = shadow.toPx()
            Paint().asFrameworkPaint().apply {
                isAntiAlias = true
                color = background.toArgb()
                setShadowLayer(sp * 1.6f, 0f, sp * 0.5f, shadowColor.copy(alpha = 0.16f).toArgb())
            }
        } else null
        onDrawBehind { drawFrameShadow(shapes.shadow, shadow, shadowColor, softPaint) }
    }
    return behind
        .then(if (rounded) Modifier.clip(FrameShape(shapes.corner, shapes.smallCorner)) else Modifier)
        .drawBehind { drawFrameBody(background, border, borderWidth) }
}

private fun DrawScope.drawFrameShadow(kind: ShadowKind, shadow: Dp, shadowColor: Color, softPaint: android.graphics.Paint?) {
    val s = shadow.toPx()
    if (s <= 0f) return
    val r = cornerFor(size)
    when (kind) {
        ShadowKind.Hard -> if (r <= 0f) {
            drawRect(shadowColor, Offset(s, s), size)
        } else {
            drawRoundRect(shadowColor, Offset(s, s), size, CornerRadius(r))
        }
        ShadowKind.Soft -> if (softPaint != null) drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, r, r, softPaint)
        }
        ShadowKind.None -> Unit
    }
}

private fun DrawScope.drawFrameBody(background: Color, border: Color, borderWidth: Dp) {
    val r = cornerFor(size)
    val b = borderWidth.toPx()
    if (r <= 0f) {
        drawRect(background)
        if (b > 0f && border != Color.Transparent) {
            drawRect(border, Offset.Zero, Size(size.width, b))
            drawRect(border, Offset(0f, size.height - b), Size(size.width, b))
            drawRect(border, Offset.Zero, Size(b, size.height))
            drawRect(border, Offset(size.width - b, 0f), Size(b, size.height))
        }
    } else {
        drawRoundRect(background, cornerRadius = CornerRadius(r))
        if (b > 0f && border != Color.Transparent) {
            drawRoundRect(
                border,
                topLeft = Offset(b / 2, b / 2),
                size = Size(size.width - b, size.height - b),
                cornerRadius = CornerRadius((r - b / 2).coerceAtLeast(0f)),
                style = Stroke(b),
            )
        }
    }
}

/**
 * Retino di puntini regolari (effetto "dither") sopra il fondo già disegnato, se il tema lo prevede.
 * Una sola tessera bitmap ripetuta, creata quando cambiano dimensioni o colore: disegnarla costa
 * come un rettangolo, invece di migliaia di puntini a ogni frame.
 */
fun Modifier.texture(dot: Color, step: Dp = 6.dp, dotSize: Dp = 1.dp): Modifier {
    if (!Tokens.shapes.texture) return this
    return drawWithCache {
        val st = step.toPx().roundToInt().coerceAtLeast(1)
        val d = dotSize.toPx().coerceAtLeast(1f)
        val tile = ImageBitmap(st, st)
        Canvas(tile).drawRect(Rect(Offset(st / 2f, st / 2f), Size(d, d)), Paint().apply { color = dot })
        val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
        onDrawBehind { drawRect(brush) }
    }
}

/**
 * Riquadro tratteggiato (aggiungi foto, bottiglie, posto libero): fondo [background] e tratteggio
 * [color] sulla forma del tema. Nel tema Pixel: rettangolo con tratti quadrati.
 */
fun Modifier.dashedFrame(color: Color, dash: Dp, gap: Dp, background: Color = Color.Transparent, width: Dp = 2.dp): Modifier {
    val shapes = Tokens.shapes
    return drawBehind {
        val w = (if (shapes.blocky) width else minOf(width, 1.5.dp)).toPx()
        val r = cornerFor(size)
        val effect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx()))
        if (r <= 0f) {
            if (background.alpha > 0f) drawRect(background)
            drawRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, pathEffect = effect))
        } else {
            if (background.alpha > 0f) drawRoundRect(background, cornerRadius = CornerRadius(r))
            drawRoundRect(
                color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(r - w / 2),
                style = Stroke(w, cap = StrokeCap.Round, pathEffect = effect),
            )
        }
    }
}

/** Colori di un tipo di vino (segnaposto senza foto, copertina del dettaglio). */
fun wineColors(color: WineColor?): WineTypeColors = Tokens.wineColor(color)

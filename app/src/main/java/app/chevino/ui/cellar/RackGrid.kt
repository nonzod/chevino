package app.chevino.ui.cellar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.data.db.RackEntity
import app.chevino.core.data.repo.CellarLayout
import app.chevino.core.data.repo.Slot
import app.chevino.core.model.WineColor
import app.chevino.ui.theme.Tokens
import kotlin.math.floor
import kotlin.math.sqrt

/** Come appare una casella. */
private enum class SlotKind { Empty, Free, Bottle, Selected, Conflict }

/**
 * Un portabottiglie visto di fronte: una cornice di legno con una casella per bottiglia, di cui si
 * vede il fondo colorato secondo il colore del vino. Il disegno segue il tema: a blocchi con
 * contorni d'inchiostro e ombra piena nel tema Pixel, legno sfumato con fondi lucidi e filetto d'oro
 * nel tema Classic.
 *
 * Le dimensioni sono quelle di [rack] (anche se diverse da quelle in [layout], per l'anteprima del
 * ridimensionamento); le bottiglie vengono da [layout].
 *
 * @param selected caselle scelte (bottiglie che si stanno collocando), disegnate col colore [selectedColor].
 * @param highlight se non null, solo queste bottiglie restano piene: le altre si attenuano.
 * @param focused casella con il cursore (quella toccata).
 * @param freeTappable le caselle libere mostrano un "+" e si possono toccare.
 */
@Composable
fun RackGrid(
    rack: RackEntity,
    layout: CellarLayout,
    modifier: Modifier = Modifier,
    selected: Set<Slot> = emptySet(),
    selectedColor: WineColor? = null,
    highlight: Set<Slot>? = null,
    focused: Slot? = null,
    freeTappable: Boolean = false,
    maxCell: Dp = 44.dp,
    minCell: Dp = 26.dp,
    onSlotClick: ((Slot) -> Unit)? = null,
) {
    val blocky = Tokens.shapes.blocky
    val measurer = rememberTextMeasurer()
    val labelStyle = Tokens.Caps.copy(fontSize = 9.sp, lineHeight = 10.sp, color = Tokens.Muted, letterSpacing = 0.sp)
    val bottles = layout.occupants.count { it.key.rackId == rack.id && it.key.row < rack.rows && it.key.col < rack.cols }
    val description = stringResource(R.string.rack_description, rack.name, rack.rows, rack.cols, bottles)
    val colors = RackColors.current()

    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val gutter = 16.dp
        val pad = if (blocky) 8.dp else 10.dp
        val shadow = if (blocky) 4.dp else 0.dp
        val fit = (maxWidth - gutter - pad * 2 - shadow) / rack.cols
        val cell = snap(fit.coerceIn(minCell, maxCell), blocky)
        val width = gutter + pad * 2 + cell * rack.cols + shadow
        val height = gutter + pad * 2 + cell * rack.rows + shadow

        val scroll = rememberScrollState()
        Box(Modifier.then(if (width > maxWidth) Modifier.horizontalScroll(scroll) else Modifier)) {
            val currentClick by rememberUpdatedState(onSlotClick)
            val tap = if (onSlotClick != null) {
                Modifier.pointerInput(rack.id, rack.rows, rack.cols, cell) {
                    detectTapGestures { p ->
                        val x = p.x - (gutter + pad).toPx()
                        val y = p.y - (gutter + pad).toPx()
                        if (x < 0 || y < 0) return@detectTapGestures
                        val col = (x / cell.toPx()).toInt()
                        val row = (y / cell.toPx()).toInt()
                        if (row < rack.rows && col < rack.cols) currentClick?.invoke(Slot(rack.id, row, col))
                    }
                }
            } else Modifier
            Canvas(Modifier.size(width, height).semantics { contentDescription = description }.then(tap)) {
                val g = gutter.toPx()
                val p = pad.toPx()
                val c = cell.toPx()
                drawLabels(measurer, labelStyle, rack, g, p, c)
                val frame = Rect(g, g, g + p * 2 + c * rack.cols, g + p * 2 + c * rack.rows)
                if (blocky) drawPixelFrame(frame, shadow.toPx(), colors) else drawClassicFrame(frame, colors)

                for (row in 0 until rack.rows) for (col in 0 until rack.cols) {
                    val slot = Slot(rack.id, row, col)
                    val occ = layout.occupants[slot].orEmpty()
                    val kind = when {
                        slot in selected -> SlotKind.Selected
                        occ.sumOf { it.quantity } > 1 -> SlotKind.Conflict
                        occ.isNotEmpty() -> SlotKind.Bottle
                        freeTappable -> SlotKind.Free
                        else -> SlotKind.Empty
                    }
                    val wine = if (kind == SlotKind.Selected) selectedColor else occ.firstOrNull()?.color
                    val dim = highlight != null && kind != SlotKind.Selected && occ.isNotEmpty() && slot !in highlight
                    val center = Offset(g + p + c * col + c / 2, g + p + c * row + c / 2)
                    if (blocky) drawPixelSlot(center, c, kind, wine, dim, slot == focused, colors)
                    else drawClassicSlot(center, c, kind, wine, dim, slot == focused, colors)
                }
            }
        }
    }
}

/** Colori del disegno, letti dal tema corrente. */
private data class RackColors(
    val wood: Color,
    val woodDark: Color,
    val ink: Color,
    val hole: Color,
    val gold: Color,
    val goldDark: Color,
    val plus: Color,
    val error: Color,
    val focus: Color,
) {
    companion object {
        fun current() = RackColors(
            wood = Tokens.Wood,
            woodDark = Tokens.WoodDark,
            ink = Tokens.Ink,
            hole = Tokens.Night,
            gold = Tokens.AccentOnDark,
            goldDark = Tokens.Accent,
            plus = Tokens.OnDarkMuted,
            error = Tokens.Error,
            focus = Tokens.Surface,
        )
    }
}

private data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
}

/** Nel tema Pixel la casella è un multiplo di 4 dp, così i "pixel" del disegno restano interi. */
private fun snap(cell: Dp, blocky: Boolean): Dp =
    if (!blocky) cell else (floor(cell.value / 4f) * 4f).coerceAtLeast(24f).dp

/** Numeri di colonna sopra e di riga a sinistra (da 1). */
private fun DrawScope.drawLabels(measurer: TextMeasurer, style: TextStyle, rack: RackEntity, g: Float, p: Float, c: Float) {
    // Con caselle strette si scrive un numero sì e uno no.
    val step = if (c < 30.dp.toPx() && maxOf(rack.rows, rack.cols) >= 10) 2 else 1
    for (col in 0 until rack.cols) {
        if ((col + 1) % step != 0 && col != 0) continue
        val t = measurer.measure((col + 1).toString(), style)
        drawText(t, topLeft = Offset(g + p + c * col + (c - t.size.width) / 2, (g - t.size.height) / 2))
    }
    for (row in 0 until rack.rows) {
        if ((row + 1) % step != 0 && row != 0) continue
        val t = measurer.measure((row + 1).toString(), style)
        drawText(t, topLeft = Offset((g - t.size.width) / 2, g + p + c * row + (c - t.size.height) / 2))
    }
}

// ---------------------------------------------------------------------------------------------
// Tema Pixel: blocchi pieni, contorni d'inchiostro, ombra piena, cerchi a gradini.
// ---------------------------------------------------------------------------------------------

private fun DrawScope.drawPixelFrame(f: Rect, shadow: Float, k: RackColors) {
    val b = 2.dp.toPx()
    val u = 2.dp.toPx()
    drawRect(k.ink, Offset(f.left + shadow, f.top + shadow), Size(f.width, f.height))
    drawRect(k.ink, Offset(f.left, f.top), Size(f.width, f.height))
    drawRect(k.wood, Offset(f.left + b, f.top + b), Size(f.width - b * 2, f.height - b * 2))
    // Venature: trattini orizzontali regolari, come in una texture a 8 bit.
    var y = f.top + b + u * 3
    var odd = false
    while (y < f.bottom - b - u) {
        var x = f.left + b + if (odd) u * 5 else u * 2
        while (x < f.right - b - u * 4) {
            drawRect(k.woodDark, Offset(x, y), Size(u * 3, u / 2 + 0.5f))
            x += u * 9
        }
        y += u * 5
        odd = !odd
    }
    // Luce in alto e ombra in basso dentro la cornice.
    drawRect(Color.White.copy(alpha = 0.18f), Offset(f.left + b, f.top + b), Size(f.width - b * 2, u))
    drawRect(k.woodDark, Offset(f.left + b, f.bottom - b - u), Size(f.width - b * 2, u))
}

/** Disco "a gradini" di raggio [r] fatto di righe di pixel da [u]. */
private fun DrawScope.pixelDisc(center: Offset, r: Float, u: Float, color: Color) {
    val n = floor(r / u).toInt().coerceAtLeast(1)
    val cx = floor(center.x / u) * u
    val cy = floor(center.y / u) * u
    for (i in -n until n) {
        val yMid = i + 0.5f
        val half = floor(sqrt((n * n - yMid * yMid).coerceAtLeast(0f))).toInt()
        if (half <= 0) continue
        drawRect(color, Offset(cx - half * u, cy + i * u), Size(half * 2 * u, u))
    }
}

private fun DrawScope.drawPixelSlot(center: Offset, c: Float, kind: SlotKind, wine: WineColor?, dim: Boolean, focused: Boolean, k: RackColors) {
    val u = 2.dp.toPx()
    val hole = c * 0.40f
    if (focused) {
        val s = c - u * 2
        drawRect(k.focus, Offset(center.x - s / 2, center.y - s / 2), Size(s, s), style = Stroke(u))
    }
    // Foro: anello scuro di legno e fondo quasi nero.
    pixelDisc(center, hole + u, u, k.woodDark)
    pixelDisc(center, hole, u, k.hole)
    when (kind) {
        SlotKind.Empty -> Unit
        SlotKind.Free -> {
            val a = u * 2
            drawRect(k.plus.copy(alpha = 0.7f), Offset(floor(center.x / u) * u - u / 2, floor(center.y / u) * u - a), Size(u, a * 2))
            drawRect(k.plus.copy(alpha = 0.7f), Offset(floor(center.x / u) * u - a, floor(center.y / u) * u - u / 2), Size(a * 2, u))
        }
        SlotKind.Bottle, SlotKind.Selected, SlotKind.Conflict -> {
            val tc = Tokens.wineColor(wine)
            val alpha = if (dim) 0.3f else 1f
            val r = hole - u
            val ring = when (kind) {
                SlotKind.Selected -> k.gold
                SlotKind.Conflict -> k.error
                else -> k.ink
            }
            pixelDisc(center, r + if (kind == SlotKind.Bottle) 0f else u, u, ring.copy(alpha = alpha))
            pixelDisc(center, r - u, u, tc.top.copy(alpha = alpha))
            // Fondo della bottiglia: il "punt" al centro e un riflesso in alto a sinistra.
            pixelDisc(center, (r - u) * 0.45f, u, k.ink.copy(alpha = 0.3f * alpha))
            val hx = floor((center.x - r * 0.55f) / u) * u
            val hy = floor((center.y - r * 0.55f) / u) * u
            drawRect(Color.White.copy(alpha = 0.55f * alpha), Offset(hx, hy), Size(u * 2, u))
            drawRect(Color.White.copy(alpha = 0.55f * alpha), Offset(hx, hy + u), Size(u, u))
            if (kind == SlotKind.Conflict) {
                drawRect(k.error, Offset(floor(center.x / u) * u - u / 2, center.y - u * 3), Size(u, u * 3))
                drawRect(k.error, Offset(floor(center.x / u) * u - u / 2, center.y + u), Size(u, u))
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tema Classic: legno sfumato, angoli morbidi, fondi lucidi con filetto d'oro.
// ---------------------------------------------------------------------------------------------

private fun DrawScope.drawClassicFrame(f: Rect, k: RackColors) {
    val r = 14.dp.toPx()
    // Ombra morbida: alcuni strati trasparenti sotto la cornice.
    for (i in 1..4) {
        val o = i * 1.5f.dp.toPx()
        drawRoundRect(Color.Black.copy(alpha = 0.035f), Offset(f.left, f.top + o), Size(f.width, f.height), CornerRadius(r + o))
    }
    drawRoundRect(
        Brush.verticalGradient(listOf(k.wood, lerp(k.wood, k.woodDark, 0.55f)), startY = f.top, endY = f.bottom),
        Offset(f.left, f.top), Size(f.width, f.height), CornerRadius(r),
    )
    // Venature leggere e sinuose.
    val step = 9.dp.toPx()
    var y = f.top + step
    var i = 0
    while (y < f.bottom - step / 2) {
        val wobble = if (i % 2 == 0) 0.6f else -0.6f
        drawLine(
            k.woodDark.copy(alpha = 0.18f),
            Offset(f.left + r * 0.6f, y), Offset(f.right - r * 0.6f, y + wobble.dp.toPx()),
            strokeWidth = 0.8f.dp.toPx(), cap = StrokeCap.Round,
        )
        y += step
        i++
    }
    // Filetto d'oro interno, come su un'etichetta.
    val inset = 4.dp.toPx()
    drawRoundRect(
        k.gold.copy(alpha = 0.7f), Offset(f.left + inset, f.top + inset), Size(f.width - inset * 2, f.height - inset * 2),
        CornerRadius(r - inset), style = Stroke(0.8f.dp.toPx()),
    )
}

private fun DrawScope.drawClassicSlot(center: Offset, c: Float, kind: SlotKind, wine: WineColor?, dim: Boolean, focused: Boolean, k: RackColors) {
    val hole = c * 0.40f
    if (focused) {
        val s = c - 3.dp.toPx()
        drawRoundRect(
            k.focus, Offset(center.x - s / 2, center.y - s / 2), Size(s, s), CornerRadius(s * 0.3f),
            style = Stroke(1.5f.dp.toPx()),
        )
    }
    // Foro: profondità con una sfumatura radiale dal nero al legno scuro.
    drawCircle(
        Brush.radialGradient(listOf(k.hole, k.hole.copy(alpha = 0.85f), k.woodDark), center = center, radius = hole),
        radius = hole, center = center,
    )
    drawCircle(Color.White.copy(alpha = 0.18f), radius = hole, center = center, style = Stroke(0.8f.dp.toPx()))
    when (kind) {
        SlotKind.Empty -> Unit
        SlotKind.Free -> {
            val a = hole * 0.35f
            val w = 1.2f.dp.toPx()
            drawLine(k.plus.copy(alpha = 0.75f), Offset(center.x - a, center.y), Offset(center.x + a, center.y), w, StrokeCap.Round)
            drawLine(k.plus.copy(alpha = 0.75f), Offset(center.x, center.y - a), Offset(center.x, center.y + a), w, StrokeCap.Round)
        }
        SlotKind.Bottle, SlotKind.Selected, SlotKind.Conflict -> {
            val tc = Tokens.wineColor(wine)
            val alpha = if (dim) 0.3f else 1f
            val r = hole * 0.86f
            drawCircle(
                Brush.radialGradient(
                    listOf(tc.top.copy(alpha = alpha), tc.bottom.copy(alpha = alpha)),
                    center = Offset(center.x - r * 0.3f, center.y - r * 0.3f), radius = r * 1.4f,
                ),
                radius = r, center = center,
            )
            // Il "punt" del fondo e un riflesso a mezzaluna.
            drawCircle(Color.Black.copy(alpha = 0.22f * alpha), radius = r * 0.38f, center = center)
            drawCircle(Color.White.copy(alpha = 0.10f * alpha), radius = r * 0.38f, center = center, style = Stroke(0.8f.dp.toPx()))
            drawArc(
                Color.White.copy(alpha = 0.45f * alpha), startAngle = 200f, sweepAngle = 70f, useCenter = false,
                topLeft = Offset(center.x - r * 0.72f, center.y - r * 0.72f), size = Size(r * 1.44f, r * 1.44f),
                style = Stroke(1.4f.dp.toPx(), cap = StrokeCap.Round),
            )
            val (ring, width) = when (kind) {
                SlotKind.Selected -> k.gold to 2.2f.dp.toPx()
                SlotKind.Conflict -> k.error to 2.2f.dp.toPx()
                else -> k.goldDark.copy(alpha = 0.8f * alpha) to 0.9f.dp.toPx()
            }
            drawCircle(ring, radius = r + width / 2, center = center, style = Stroke(width))
            if (kind == SlotKind.Conflict) {
                val w = 1.8f.dp.toPx()
                drawLine(k.error, Offset(center.x, center.y - r * 0.5f), Offset(center.x, center.y + r * 0.1f), w, StrokeCap.Round)
                drawCircle(k.error, radius = w * 0.7f, center = Offset(center.x, center.y + r * 0.42f))
            }
        }
    }
}

private fun lerp(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = a.alpha + (b.alpha - a.alpha) * t,
)


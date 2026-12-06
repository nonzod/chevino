package app.chevino.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import kotlin.math.floor

/**
 * Icone pixel su griglia 12×12, le stesse del canvas di design (Icon.dc.html).
 * Ogni icona è una lista di rettangoli "Mx yhWvH…z".
 */
enum class PxIcon(private val d: String) {
    Glass("M2 1h8v1H2z M2 2h1v1H2z M9 2h1v1H9z M2 3h8v2H2z M3 5h6v1H3z M5 6h2v3H5z M3 9h6v2H3z"),
    Bottle("M5 0h2v3H5z M4 3h4v1H4z M3 4h6v8H3z"),
    Search("M3 0h4v1H3z M2 1h1v1H2z M7 1h1v1H7z M1 2h1v4H1z M8 2h1v4H8z M2 6h1v1H2z M7 6h1v1H7z M3 7h4v1H3z M8 7h1v1H8z M9 8h1v1H9z M10 9h2v2H10z"),
    More("M1 5h2v2H1z M5 5h2v2H5z M9 5h2v2H9z"),
    Plus("M5 1h2v10H5z M1 5h10v2H1z"),
    Minus("M1 5h10v2H1z"),
    Back("M4 2h2v2H4z M2 4h2v4H2z M4 8h2v2H4z M4 5h7v2H4z"),
    ChevRight("M3 1h2v2H3z M5 3h2v2H5z M7 5h2v2H7z M5 7h2v2H5z M3 9h2v2H3z"),
    ChevDown("M1 3h2v2H1z M3 5h2v2H3z M5 7h2v2H5z M7 5h2v2H7z M9 3h2v2H9z"),
    ChevUp("M1 7h2v2H1z M3 5h2v2H3z M5 3h2v2H5z M7 5h2v2H7z M9 7h2v2H9z"),
    Close("M1 1h2v2H1z M3 3h2v2H3z M5 5h2v2H5z M7 7h2v2H7z M9 9h2v2H9z M9 1h2v2H9z M7 3h2v2H7z M3 7h2v2H3z M1 9h2v2H1z"),
    Gear("M5 0h2v2H5z M5 10h2v2H5z M0 5h2v2H0z M10 5h2v2H10z M1 1h2v2H1z M9 1h2v2H9z M1 9h2v2H1z M9 9h2v2H9z M3 2h6v2H3z M2 4h2v4H2z M8 4h2v4H8z M3 8h6v2H3z"),
    Edit("M9 0h2v1H9z M8 1h4v1H8z M7 2h4v1H7z M6 3h4v1H6z M5 4h4v1H5z M4 5h4v1H4z M3 6h4v1H3z M2 7h4v1H2z M1 8h4v1H1z M1 9h3v1H1z M0 10h3v2H0z"),
    Trash("M4 0h4v1H4z M1 1h10v2H1z M2 3h8v1H2z M2 4h1v8H2z M9 4h1v8H9z M3 11h6v1H3z M4 5h1v5H4z M7 5h1v5H7z"),
    Camera("M4 1h4v1H4z M0 2h12v1H0z M0 3h1v8H0z M11 3h1v8H11z M0 10h12v1H0z M4 4h4v1H4z M3 5h1v3H3z M8 5h1v3H8z M4 8h4v1H4z M5 6h2v1H5z"),
    Gallery("M0 1h12v1H0z M0 2h1v9H0z M11 2h1v9H11z M0 10h12v1H0z M8 3h2v2H8z M1 9h10v1H1z M2 8h3v1H2z M3 7h1v1H3z M6 8h4v1H6z M7 7h2v1H7z M8 6h1v1H8z"),
    Check("M10 2h2v2H10z M8 4h2v2H8z M6 6h2v2H6z M4 8h2v2H4z M2 6h2v2H2z M0 4h2v2H0z"),
    Alert("M5 1h2v6H5z M5 9h2v2H5z"),
    Lock("M4 0h4v1H4z M3 1h1v4H3z M8 1h1v4H8z M2 5h8v7H2z"),
    User("M4 0h4v1H4z M3 1h6v4H3z M4 5h4v1H4z M2 7h8v1H2z M1 8h10v4H1z"),
    People("M2 1h3v3H2z M7 1h3v3H7z M1 5h5v1H1z M6 5h5v1H6z M0 6h12v4H0z"),
    Chart("M0 11h12v1H0z M1 7h2v4H1z M4 4h2v7H4z M7 6h2v5H7z M10 2h2v9H10z"),
    Save("M0 0h10v1H0z M10 1h1v1H10z M0 1h1v11H0z M11 2h1v10H11z M1 11h10v1H1z M3 1h5v3H3z M3 7h6v4H3z"),
    Sparkle("M5 0h2v3H5z M5 9h2v3H5z M0 5h3v2H0z M9 5h3v2H9z M4 3h4v6H4z M3 4h6v4H3z M10 0h1v1H10z M1 10h1v1H1z"),
    Phone("M3 0h6v1H3z M3 1h1v11H3z M8 1h1v11H8z M3 11h6v1H3z M3 9h6v1H3z"),
    Calendar("M2 0h1v2H2z M9 0h1v2H9z M0 1h12v3H0z M0 4h1v8H0z M11 4h1v8H11z M0 11h12v1H0z M2 6h2v2H2z M5 6h2v2H5z M8 6h2v2H8z M2 9h2v1H2z M5 9h2v1H5z"),
    Swap("M3 0h2v1H3z M2 1h4v1H2z M1 2h6v1H1z M3 3h2v6H3z M7 3h2v6H7z M5 9h6v1H5z M6 10h4v1H6z M7 11h2v1H7z"),
    Download("M5 0h2v5H5z M2 4h8v1H2z M3 5h6v1H3z M4 6h4v1H4z M5 7h2v1H5z M0 9h1v3H0z M11 9h1v3H11z M0 11h12v1H0z"),
    Upload("M5 0h2v1H5z M4 1h4v1H4z M3 2h6v1H3z M2 3h8v1H2z M5 4h2v4H5z M0 9h1v3H0z M11 9h1v3H11z M0 11h12v1H0z"),
    Pause("M3 1h2v10H3z M7 1h2v10H7z"),
    Play("M3 1h2v10H3z M5 2h2v8H5z M7 4h2v4H7z M9 5h1v2H9z"),
    Grape("M6 0h1v2H6z M7 0h3v1H7z M2 2h2v2H2z M5 2h2v2H5z M8 2h2v2H8z M3 5h2v2H3z M6 5h2v2H6z M4 8h2v2H4z");

    internal val rects: List<IntArray> by lazy { parseRects(d) }
}

private val RECT = Regex("""M(\d+) (\d+)h(\d+)v(\d+)H\d+z""")

internal fun parseRects(d: String): List<IntArray> =
    RECT.findAll(d).map { m -> IntArray(4) { m.groupValues[it + 1].toInt() } }.toList()

/** Disegna i rettangoli di un'icona 12×12 su pixel interi, centrata nell'area. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPixelRects(rects: List<IntArray>, color: Color) {
    val unit = floor(minOf(size.width, size.height) / 12f).coerceAtLeast(1f)
    val ox = floor((size.width - unit * 12) / 2f)
    val oy = floor((size.height - unit * 12) / 2f)
    for (r in rects) {
        drawRect(color, Offset(ox + r[0] * unit, oy + r[1] * unit), Size(r[2] * unit, r[3] * unit))
    }
}

/** Icona pixel. [contentDescription] null = decorativa. Taglie consigliate: 12, 24, 36, 72 dp. */
@Composable
fun PixelIcon(
    icon: PxIcon,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
) {
    val sem = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription; role = Role.Image }
    } else Modifier
    Canvas(modifier.size(size).then(sem)) { drawPixelRects(icon.rects, tint) }
}

package app.chevino.ui.photo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.chevino.R
import app.chevino.core.model.PhotoHash
import app.chevino.ui.common.LocalPhotoFiles
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.frame
import app.chevino.ui.theme.Tokens
import coil3.compose.AsyncImage

/** Foto a schermo intero: pizzica per ingrandire, doppio tocco per tornare alla dimensione normale. */
@Composable
fun PhotoScreen(hash: PhotoHash, onBack: () -> Unit) {
    val files = LocalPhotoFiles.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = files.file(hash),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = 1f; offset = Offset.Zero }) }
                .transformable(transform)
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
        )
        // Pulsante chiudi: quadrato con bordo crema su fondo scuro semitrasparente.
        Box(
            Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(start = 12.dp, top = 16.dp)
                .size(48.dp)
                .frame(Color.Black.copy(alpha = 0.4f), border = Tokens.OnDark)
                .clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { GlyphIcon(Glyph.Close, stringResource(R.string.close), tint = Tokens.OnDark) }
        Text(
            Tokens.label(stringResource(R.string.detail_photo_hint)),
            style = Tokens.Caps.copy(color = Tokens.OnDarkMuted.copy(alpha = 0.75f), fontSize = 10.sp, letterSpacing = 0.1.em, textAlign = TextAlign.Center),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 28.dp, start = 16.dp, end = 16.dp),
        )
    }
}

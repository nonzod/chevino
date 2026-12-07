package app.chevino.ui.common

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.chevino.R
import app.chevino.ui.theme.Tokens

/** Mostra [content] se c'è il permesso della fotocamera, altrimenti lo chiede. */
@Composable
fun WithCameraPermission(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(Manifest.permission.CAMERA) }

    if (granted) {
        content()
    } else {
        Column(
            modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            androidx.compose.foundation.layout.Box(
                Modifier.padding(end = 6.dp, bottom = 6.dp).size(104.dp).frame(Tokens.PrimaryDark, shadow = 6.dp).texture(Tokens.AccentOnDark.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.Camera, null, size = 72.dp, tint = Tokens.AccentOnDark) }
            Text(stringResource(R.string.camera_permission), textAlign = TextAlign.Center, style = Tokens.Body)
            AppButton(stringResource(R.string.camera_allow), onClick = { launcher.launch(Manifest.permission.CAMERA) })
        }
    }
}

/** Anteprima della fotocamera posteriore con gli use case CameraX indicati (scatto e/o analisi). */
@Composable
fun CameraPreview(
    modifier: Modifier = Modifier,
    imageCapture: ImageCapture? = null,
    imageAnalysis: ImageAnalysis? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        // TextureView: si disegna nell'ordine dei composable, così i fondi scuri del design non la coprono.
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
    } }

    DisposableEffect(lifecycleOwner, imageCapture, imageAnalysis) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        val useCases = mutableListOf<UseCase>()
        providerFuture.addListener({
            val p = providerFuture.get()
            provider = p
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            useCases += preview
            imageCapture?.let { useCases += it }
            imageAnalysis?.let { useCases += it }
            runCatching {
                p.unbindAll()
                p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, *useCases.toTypedArray())
            }
        }, ContextCompat.getMainExecutor(context))
        onDispose { provider?.unbind(*useCases.toTypedArray()) }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

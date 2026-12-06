package app.chevino.ui.common

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.chevino.ui.theme.Px
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.chevino.R
import app.chevino.core.data.repo.WineRepository
import app.chevino.core.model.WineType
import java.io.File

@Composable
fun wineTypeLabel(type: WineType): String = stringResource(
    when (type) {
        WineType.ROSSO -> R.string.type_rosso
        WineType.BIANCO -> R.string.type_bianco
        WineType.ROSATO -> R.string.type_rosato
        WineType.BOLLICINE -> R.string.type_bollicine
        WineType.DOLCE -> R.string.type_dolce
        WineType.FORTIFICATO -> R.string.type_fortificato
    },
)

@Composable
fun yearLabel(year: Int?): String = year?.toString() ?: stringResource(R.string.vintage_nv)

/** true se la lingua del telefono è l'italiano (per le etichette dei descrittori). */
@Composable
fun isItalian(): Boolean = LocalContext.current.resources.configuration.locales[0].language == "it"

@Composable
fun ConfirmDialog(
    title: String,
    text: String? = null,
    confirmLabel: String = stringResource(R.string.delete),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    PixelDialog(
        title = title,
        onDismiss = onDismiss,
        confirmLabel = confirmLabel,
        onConfirm = { onConfirm(); onDismiss() },
        dismissLabel = stringResource(R.string.cancel),
        icon = PxIcon.Trash,
        content = text?.let { t -> { Text(t, style = Px.Body) } },
    )
}

/** Dialogo per scegliere l'anno di un'annata (o "senza annata"). */
@Composable
fun YearDialog(onConfirm: (Int?) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var nv by rememberSaveable { mutableStateOf(false) }
    val year = text.toIntOrNull()
    val valid = nv || (year != null && year in WineRepository.MIN_YEAR..WineRepository.MAX_YEAR)
    val showError = !nv && text.length == 4 && !valid
    PixelDialog(
        title = stringResource(R.string.vintage_add),
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.ok),
        onConfirm = { onConfirm(if (nv) null else year); onDismiss() },
        confirmEnabled = valid,
        dismissLabel = stringResource(R.string.cancel),
    ) {
        PixelTextField(
            value = text,
            onValueChange = { v -> text = v.filter(Char::isDigit).take(4) },
            label = stringResource(R.string.vintage_year),
            enabled = !nv,
            isError = showError,
            supportingText = if (showError) stringResource(R.string.vintage_invalid) else null,
            background = Color.White,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            PixelCheckbox(checked = nv, onCheckedChange = { nv = it })
            Text(stringResource(R.string.vintage_is_nv), style = Px.Body)
        }
    }
}

/** Stato per aggiungere una foto da fotocamera di sistema o galleria. */
class PhotoPicker internal constructor(
    val openCamera: () -> Unit,
    val openGallery: () -> Unit,
)

@Composable
fun rememberPhotoPicker(onPicked: (Uri) -> Unit): PhotoPicker {
    val context = LocalContext.current
    var pendingCapture by rememberSaveable { mutableStateOf<String?>(null) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = pendingCapture
        pendingCapture = null
        if (ok && path != null) onPicked(Uri.fromFile(File(path)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    return remember(context) {
        PhotoPicker(
            openCamera = {
                val dir = File(context.cacheDir, "captures").apply { mkdirs() }
                val file = File.createTempFile("capture_", ".jpg", dir)
                pendingCapture = file.absolutePath
                camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.files", file))
            },
            openGallery = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
        )
    }
}

/** Menu "Scatta una foto / Scegli dalla galleria" ancorato all'elemento che lo apre. */
@Composable
fun PhotoSourceMenu(expanded: Boolean, picker: PhotoPicker, onDismiss: () -> Unit) {
    PixelDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        PixelMenuItem(stringResource(R.string.photo_camera), icon = PxIcon.Camera, onClick = { onDismiss(); picker.openCamera() })
        PixelMenuItem(stringResource(R.string.photo_gallery), icon = PxIcon.Gallery, onClick = { onDismiss(); picker.openGallery() })
    }
}

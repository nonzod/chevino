package app.chevino.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import app.chevino.core.domain.PhotoFiles

/** Dove stanno i file delle foto: fornito da MainActivity, così le schermate non dipendono dai dati. */
val LocalPhotoFiles = staticCompositionLocalOf<PhotoFiles> { error("LocalPhotoFiles non fornito") }

package app.chevino

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import app.chevino.core.domain.PhotoFiles
import app.chevino.navigation.ChevinoNavHost
import app.chevino.ui.common.LocalPhotoFiles
import app.chevino.ui.theme.ChevinoTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var photoFiles: PhotoFiles

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Fondo crema: icone di sistema scure anche col tema scuro del telefono.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            CompositionLocalProvider(LocalPhotoFiles provides photoFiles) {
                ChevinoTheme {
                    ChevinoNavHost()
                }
            }
        }
    }
}

package app.chevino

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.chevino.core.domain.PhotoFiles
import app.chevino.navigation.AppLinks
import app.chevino.navigation.ChevinoNavHost
import app.chevino.reminder.BackupReminderWorker
import app.chevino.ui.common.LocalPhotoFiles
import app.chevino.ui.theme.ChevinoTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var photoFiles: PhotoFiles

    /** Schermata da aprire, da una notifica toccata. */
    private var routeToOpen by mutableStateOf<Any?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Solo al primo avvio: ruotando lo schermo l'intent resta lo stesso.
        if (savedInstanceState == null) {
            routeToOpen = AppLinks.routeFrom(intent)
            BackupReminderWorker.schedule(this)
        }
        // Fondo crema: icone di sistema scure anche col tema scuro del telefono.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            CompositionLocalProvider(LocalPhotoFiles provides photoFiles) {
                ChevinoTheme {
                    ChevinoNavHost(routeToOpen, onRouteOpened = { routeToOpen = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        AppLinks.routeFrom(intent)?.let { routeToOpen = it }
    }
}

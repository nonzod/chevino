package app.chevino

import android.app.Application
import app.chevino.ui.theme.ThemeState
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class ChevinoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeState.init(this)
    }
}

package app.chevino.ui.common

import android.content.pm.PackageManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * true se tutti i [permissions] sono concessi. Si ricontrolla a ogni ritorno sulla schermata:
 * l'utente può concederli o revocarli dalle impostazioni di sistema mentre l'app è in background.
 */
@Composable
fun rememberPermissionsGranted(permissions: List<String>): MutableState<Boolean> {
    val context = LocalContext.current
    fun check() = permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    val state = remember(permissions) { mutableStateOf(check()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.value = check() }
    return state
}

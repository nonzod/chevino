package app.chevino.ui.backup

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.chevino.R
import app.chevino.core.domain.BackupReminder
import app.chevino.reminder.BackupReminderNotification
import app.chevino.ui.common.AppDialog
import app.chevino.ui.common.Glyph
import app.chevino.ui.theme.Tokens
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@HiltViewModel
class BackupReminderViewModel @Inject constructor(
    private val reminder: BackupReminder,
    private val notification: BackupReminderNotification,
) : ViewModel() {
    private val _due = MutableStateFlow(false)
    val due: StateFlow<Boolean> = _due.asStateFlow()

    /** Un controllo partito prima di [seen] non deve far ricomparire il promemoria. */
    private val lock = Mutex()

    fun check() = viewModelScope.launch {
        lock.withLock {
            _due.value = reminder.isDue()
            // Il messaggio in app prende il posto della notifica.
            if (_due.value) notification.cancel()
        }
    }

    /** Promemoria visto (messaggio chiuso o notifica toccata). */
    fun seen() = viewModelScope.launch {
        _due.value = false
        lock.withLock {
            reminder.snooze()
            _due.value = false
        }
    }

    val canNotify: Boolean get() = notification.allowed
}

/** Promemoria mensile del backup, all'apertura dell'app o al ritorno in Home. */
@Composable
fun BackupReminderDialog(viewModel: BackupReminderViewModel, onOpenBackup: () -> Unit) {
    val due by viewModel.due.collectAsStateWithLifecycle()
    // Senza permesso resta comunque il messaggio in app.
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.check() }
    if (!due) return
    AppDialog(
        title = stringResource(R.string.reminder_title),
        onDismiss = {
            viewModel.seen()
            if (Build.VERSION.SDK_INT >= 33 && !viewModel.canNotify) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        },
        confirmLabel = stringResource(R.string.reminder_open),
        onConfirm = { viewModel.seen(); onOpenBackup() },
        dismissLabel = stringResource(R.string.reminder_later),
        icon = Glyph.Save,
    ) {
        Text(stringResource(R.string.reminder_body), style = Tokens.Body)
    }
}

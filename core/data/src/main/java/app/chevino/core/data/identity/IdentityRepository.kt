package app.chevino.core.data.identity

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.chevino.core.model.Identity
import app.chevino.core.model.Ids
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.identityStore: DataStore<Preferences> by preferencesDataStore(name = "identity")

/**
 * Identità locale: creata una sola volta all'onboarding. L'ID non cambia mai,
 * il nome visualizzato sì.
 */
@Singleton
class IdentityRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val USER_ID = stringPreferencesKey("user_id")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
    }

    /** `null` finché l'utente non ha completato l'onboarding. */
    val identity: Flow<Identity?> = context.identityStore.data.map { prefs ->
        val userId = prefs[Keys.USER_ID] ?: return@map null
        Identity(
            userId = userId,
            deviceId = prefs[Keys.DEVICE_ID] ?: userId,
            displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
        )
    }

    suspend fun current(): Identity? = identity.first()

    /** Crea l'identità se non esiste; se esiste già aggiorna solo il nome. */
    suspend fun register(displayName: String): Identity {
        val name = normalizeName(displayName)
        require(name.isNotEmpty()) { "Il nome non può essere vuoto" }
        context.identityStore.edit { prefs ->
            if (prefs[Keys.USER_ID] == null) {
                prefs[Keys.USER_ID] = Ids.newId()
                prefs[Keys.DEVICE_ID] = Ids.newId()
            }
            prefs[Keys.DISPLAY_NAME] = name
        }
        return checkNotNull(current())
    }

    /** Riprende l'identità di un backup (nuovo telefono o reinstallazione). Il deviceId resta quello attuale. */
    suspend fun adopt(userId: String, displayName: String) {
        require(Ids.isValid(userId)) { "userId non valido" }
        context.identityStore.edit {
            it[Keys.USER_ID] = userId
            it[Keys.DISPLAY_NAME] = normalizeName(displayName).ifEmpty { it[Keys.DISPLAY_NAME].orEmpty() }
            if (it[Keys.DEVICE_ID] == null) it[Keys.DEVICE_ID] = Ids.newId()
        }
    }

    suspend fun rename(displayName: String) {
        val name = normalizeName(displayName)
        require(name.isNotEmpty()) { "Il nome non può essere vuoto" }
        context.identityStore.edit { it[Keys.DISPLAY_NAME] = name }
    }

    companion object {
        const val MAX_NAME_LENGTH = 40
        fun normalizeName(raw: String): String =
            raw.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH)
    }
}

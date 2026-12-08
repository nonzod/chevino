package app.chevino.core.data.identity

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.model.DisplayName
import app.chevino.core.model.Identity
import app.chevino.core.model.Ids
import app.chevino.core.model.Outcome
import app.chevino.core.model.ProfileError
import app.chevino.core.model.asFailure
import app.chevino.core.model.asSuccess
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.identityStore: DataStore<Preferences> by preferencesDataStore(name = "identity")

/**
 * Identità locale su DataStore: creata una sola volta all'onboarding. L'ID cambia solo quando un
 * ripristino adotta l'identità di un backup; il nome visualizzato si può cambiare quando si vuole.
 */
@Singleton
class IdentityStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : IdentityRepository {
    private object Keys {
        val USER_ID = stringPreferencesKey("user_id")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val DISPLAY_NAME = stringPreferencesKey("display_name")
    }

    override val identity: Flow<Identity?> = context.identityStore.data.map { prefs ->
        val userId = prefs[Keys.USER_ID] ?: return@map null
        Identity(
            userId = userId,
            deviceId = prefs[Keys.DEVICE_ID] ?: userId,
            displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
        )
    }.distinctUntilChanged()

    override suspend fun current(): Identity? = identity.first()

    override suspend fun register(displayName: String): Outcome<ProfileError, Identity> {
        val name = DisplayName.normalize(displayName)
        if (name.isEmpty()) return ProfileError.EmptyName.asFailure()
        context.identityStore.edit { prefs ->
            if (prefs[Keys.USER_ID] == null) {
                prefs[Keys.USER_ID] = Ids.newId()
                prefs[Keys.DEVICE_ID] = Ids.newId()
            }
            prefs[Keys.DISPLAY_NAME] = name
        }
        return checkNotNull(current()).asSuccess()
    }

    /** Riprende l'identità di un backup (nuovo telefono o reinstallazione). Il deviceId resta quello attuale. */
    suspend fun adopt(userId: String, displayName: String) {
        require(Ids.isValid(userId)) { "userId non valido" }
        context.identityStore.edit {
            it[Keys.USER_ID] = userId
            it[Keys.DISPLAY_NAME] = DisplayName.normalize(displayName).ifEmpty { it[Keys.DISPLAY_NAME].orEmpty() }
            if (it[Keys.DEVICE_ID] == null) it[Keys.DEVICE_ID] = Ids.newId()
        }
    }

    override suspend fun rename(displayName: String): Outcome<ProfileError, Unit> {
        val name = DisplayName.normalize(displayName)
        if (name.isEmpty()) return ProfileError.EmptyName.asFailure()
        context.identityStore.edit { it[Keys.DISPLAY_NAME] = name }
        return Outcome.success()
    }
}

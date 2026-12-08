package app.chevino.core.domain.usecase

import app.chevino.core.domain.AppStrings
import app.chevino.core.domain.CellarRepository
import app.chevino.core.domain.DescriptorRepository
import app.chevino.core.domain.IdentityRepository
import app.chevino.core.domain.UserRepository
import app.chevino.core.model.Outcome
import app.chevino.core.model.ProfileError
import app.chevino.core.model.onSuccess
import app.chevino.core.model.map
import javax.inject.Inject

/**
 * Prepara i dati di base all'avvio (descrittori predefiniti, riga utente, cantina personale).
 * Restituisce true se l'utente ha già completato l'onboarding.
 */
class PrepareApp @Inject constructor(
    private val identity: IdentityRepository,
    private val descriptors: DescriptorRepository,
    private val profile: CompleteProfile,
) {
    suspend operator fun invoke(): Boolean {
        descriptors.ensureSeeded()
        val registered = identity.current() != null
        if (registered) profile()
        return registered
    }
}

/** Dopo l'onboarding o un cambio di nome: riga utente aggiornata e cantina personale presente. */
class CompleteProfile @Inject constructor(
    private val users: UserRepository,
    private val cellars: CellarRepository,
    private val strings: AppStrings,
) {
    suspend operator fun invoke() {
        users.syncSelf()
        cellars.ensureDefaultCellar(strings.defaultCellarName)
    }
}

/** Onboarding: crea l'identità e i dati di base. */
class Register @Inject constructor(
    private val identity: IdentityRepository,
    private val profile: CompleteProfile,
) {
    suspend operator fun invoke(displayName: String): Outcome<ProfileError, Unit> =
        identity.register(displayName).onSuccess { profile() }.map { }
}

/** Cambio del nome visualizzato. */
class Rename @Inject constructor(
    private val identity: IdentityRepository,
    private val users: UserRepository,
) {
    suspend operator fun invoke(displayName: String): Outcome<ProfileError, Unit> =
        identity.rename(displayName).onSuccess { users.syncSelf() }
}

package app.chevino.navigation

import kotlinx.serialization.Serializable

@Serializable object OnboardingRoute
@Serializable object HomeRoute
@Serializable object ProfileRoute
@Serializable object ThemeRoute
@Serializable data class WineDetailRoute(val wineId: String)
@Serializable data class WineEditRoute(val wineId: String? = null)
@Serializable data class TastingEditRoute(
    val wineId: String,
    val tastingId: String? = null,
    val vintageId: String? = null,
)
@Serializable data class MergeWineRoute(val wineId: String)
@Serializable data class PhotoRoute(val sha256: String)
@Serializable object CellarsRoute
@Serializable object ScanRoute
@Serializable object SyncRoute
@Serializable object StatsRoute
@Serializable object BackupRoute
@Serializable object AiModelRoute

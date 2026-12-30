package app.chevino.navigation

import app.chevino.core.model.PhotoHash
import app.chevino.ui.aimodel.AiModelScreen
import app.chevino.ui.stats.StatsScreen
import app.chevino.ui.backup.BackupReminderDialog
import app.chevino.ui.backup.BackupReminderViewModel
import app.chevino.ui.backup.BackupScreen
import app.chevino.ui.sync.SyncScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import app.chevino.ui.common.GlyphIcon
import app.chevino.ui.common.Glyph
import app.chevino.ui.common.texture
import app.chevino.ui.theme.Tokens
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.chevino.ui.cellar.CellarsScreen
import app.chevino.ui.home.HomeScreen
import app.chevino.ui.onboarding.OnboardingScreen
import app.chevino.ui.photo.PhotoScreen
import app.chevino.ui.scan.ScanScreen
import app.chevino.ui.settings.ProfileScreen
import app.chevino.ui.settings.ThemeScreen
import app.chevino.ui.tasting.TastingEditScreen
import app.chevino.ui.wine.MergeWineScreen
import app.chevino.ui.wine.WineDetailScreen
import app.chevino.ui.wine.WineEditScreen

/** [routeToOpen]: schermata da aprire sopra quella attuale (notifica toccata, vedi [AppLinks]). */
@Composable
fun ChevinoNavHost(
    routeToOpen: Any?,
    onRouteOpened: () -> Unit,
    viewModel: StartViewModel = hiltViewModel(),
    reminder: BackupReminderViewModel = hiltViewModel(),
) {
    val start by viewModel.state.collectAsStateWithLifecycle()

    when (start) {
        StartState.Loading -> Box(Modifier.fillMaxSize().background(Tokens.PrimaryDark).texture(Tokens.AccentOnDark.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            GlyphIcon(Glyph.Glass, null, size = 72.dp, tint = Tokens.AccentOnDark)
        }
        StartState.NeedsOnboarding, StartState.Ready -> {
            val nav = rememberNavController()
            val startDestination: Any =
                if (start == StartState.Ready) HomeRoute else OnboardingRoute
            NavHost(navController = nav, startDestination = startDestination) {
                composable<OnboardingRoute> {
                    OnboardingScreen(onDone = {
                        nav.navigate(HomeRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                    })
                }
                composable<HomeRoute> {
                    HomeScreen(
                        onOpenProfile = { nav.navigate(ProfileRoute) },
                        onOpenTheme = { nav.navigate(ThemeRoute) },
                        onOpenSync = { nav.navigate(SyncRoute) },
                        onOpenStats = { nav.navigate(StatsRoute) },
                        onOpenBackup = { nav.navigate(BackupRoute) },
                        onOpenAiModel = { nav.navigate(AiModelRoute) },
                        onOpenWine = { nav.navigate(WineDetailRoute(it.value)) },
                        onAddWine = { nav.navigate(ScanRoute) },
                        onManageCellars = { nav.navigate(CellarsRoute) },
                    )
                    BackupReminderDialog(reminder, onOpenBackup = { nav.navigate(BackupRoute) })
                }
                composable<ScanRoute> {
                    ScanScreen(
                        onBack = { nav.popBackStack() },
                        onManual = { nav.navigate(WineEditRoute()) { popUpTo<ScanRoute> { inclusive = true } } },
                        onSaved = { id -> nav.navigate(WineDetailRoute(id.value)) { popUpTo<ScanRoute> { inclusive = true } } },
                    )
                }
                composable<CellarsRoute> {
                    CellarsScreen(onBack = { nav.popBackStack() })
                }
                composable<AiModelRoute> {
                    AiModelScreen(onBack = { nav.popBackStack() })
                }
                composable<StatsRoute> {
                    StatsScreen(onBack = { nav.popBackStack() }, onOpenWine = { nav.navigate(WineDetailRoute(it.value)) })
                }
                composable<BackupRoute> {
                    BackupScreen(onBack = { nav.popBackStack() })
                }
                composable<SyncRoute> {
                    SyncScreen(onBack = { nav.popBackStack() })
                }
                composable<ThemeRoute> {
                    ThemeScreen(onBack = { nav.popBackStack() })
                }
                composable<ProfileRoute> {
                    ProfileScreen(onBack = { nav.popBackStack() })
                }
                composable<WineEditRoute> {
                    WineEditScreen(
                        onBack = { nav.popBackStack() },
                        onSaved = { saved ->
                            if (saved.isNew) {
                                // Dal form di creazione si passa alla scheda, senza lasciare il form nello stack.
                                nav.navigate(WineDetailRoute(saved.id.value)) { popUpTo<WineEditRoute> { inclusive = true } }
                            } else {
                                nav.popBackStack()
                            }
                        },
                    )
                }
                composable<WineDetailRoute> {
                    WineDetailScreen(
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate(WineEditRoute(it.value)) },
                        onAddTasting = { wineId, vintageId -> nav.navigate(TastingEditRoute(wineId.value, vintageId = vintageId?.value)) },
                        onOpenTasting = { wineId, tastingId -> nav.navigate(TastingEditRoute(wineId.value, tastingId = tastingId.value)) },
                        onOpenPhoto = { nav.navigate(PhotoRoute(it.hex)) },
                        onMerge = { nav.navigate(MergeWineRoute(it.value)) },
                    )
                }
                composable<MergeWineRoute> {
                    MergeWineScreen(
                        onBack = { nav.popBackStack() },
                        // La scheda di partenza può non esistere più: al suo posto quella del vino rimasto.
                        onMerged = { id -> nav.navigate(WineDetailRoute(id.value)) { popUpTo<WineDetailRoute> { inclusive = true } } },
                    )
                }
                composable<TastingEditRoute> {
                    TastingEditScreen(onBack = { nav.popBackStack() })
                }
                composable<PhotoRoute> { entry ->
                    PhotoScreen(PhotoHash(entry.toRoute<PhotoRoute>().sha256), onBack = { nav.popBackStack() })
                }
            }
            LaunchedEffect(routeToOpen) {
                if (routeToOpen == null) return@LaunchedEffect
                if (routeToOpen == BackupRoute) reminder.seen()
                val current = nav.currentBackStackEntry
                val alreadyOpen = when (routeToOpen) {
                    is WineDetailRoute -> current?.destination?.hasRoute<WineDetailRoute>() == true && current.toRoute<WineDetailRoute>() == routeToOpen
                    else -> current?.destination?.hasRoute(routeToOpen::class) == true
                }
                // Senza identità non c'è niente da aprire.
                if (start == StartState.Ready && !alreadyOpen) nav.navigate(routeToOpen)
                onRouteOpened()
            }
        }
    }
}

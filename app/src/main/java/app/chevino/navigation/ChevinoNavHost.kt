package app.chevino.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.chevino.ui.home.HomeScreen
import app.chevino.ui.onboarding.OnboardingScreen
import app.chevino.ui.settings.ProfileScreen

@Composable
fun ChevinoNavHost(viewModel: StartViewModel = hiltViewModel()) {
    val start by viewModel.state.collectAsStateWithLifecycle()

    when (start) {
        StartState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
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
                    HomeScreen(onOpenProfile = { nav.navigate(ProfileRoute) })
                }
                composable<ProfileRoute> {
                    ProfileScreen(onBack = { nav.popBackStack() })
                }
            }
        }
    }
}

package io.github.abdelrahmanzaher74.karbona.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.abdelrahmanzaher74.karbona.core.Language
import io.github.abdelrahmanzaher74.karbona.data.PhoneData
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable data object WelcomeRoute
@Serializable data object SignInRoute
@Serializable data object TodayRoute
@Serializable data class VisitRoute(val id: String)
@Serializable data class SignRoute(val id: String)
@Serializable data class ReportRoute(val id: String)
@Serializable data class HistoryRoute(val customer: String)
@Serializable data object UnsentRoute
@Serializable data object SettingsRoute

@HiltViewModel
class RootViewModel @Inject constructor(data: PhoneData) : ViewModel() {
    /** Null until the database has answered. */
    val signedIn = data.account.map { it != null }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.Eagerly, null)
}

@Composable
fun KarbonaNavigation(onLanguage: (Language) -> Unit, model: RootViewModel = hiltViewModel()) {
    val signedIn by model.signedIn.collectAsStateWithLifecycle()
    when (signedIn) {
        null -> Unit
        false -> Entry(onLanguage)
        true -> Work(onLanguage)
    }
}

@Composable
private fun Entry(onLanguage: (Language) -> Unit) {
    val navigation = rememberNavController()
    NavHost(navigation, WelcomeRoute, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
        composable<WelcomeRoute> { WelcomeScreen({ navigation.navigate(SignInRoute) }, onLanguage) }
        composable<SignInRoute> { SignInScreen(navigation::back) }
    }
}

@Composable
private fun Work(onLanguage: (Language) -> Unit) {
    val navigation = rememberNavController()
    NavHost(navigation, TodayRoute, enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
        composable<TodayRoute> {
            TodayScreen({ navigation.navigate(VisitRoute(it)) }, { navigation.navigate(UnsentRoute) }, { navigation.navigate(SettingsRoute) }, { navigation.navigate(SignInRoute) })
        }
        composable<VisitRoute> { entry ->
            val model: VisitViewModel = hiltViewModel(entry)
            VisitScreen(navigation::back, { navigation.navigate(SignRoute(model.id)) }, { navigation.navigate(ReportRoute(model.id)) }, { navigation.navigate(HistoryRoute(it)) }, model)
        }
        composable<SignRoute> { entry ->
            SignScreen(navigation::back, {
                navigation.popBackStack()
                navigation.navigate(ReportRoute(entry.toRoute<SignRoute>().id)) { launchSingleTop = true }
            })
        }
        composable<ReportRoute> { ReportScreen(navigation::back) }
        composable<HistoryRoute> { HistoryScreen(navigation::back) }
        composable<UnsentRoute> { UnsentScreen(navigation::back, { navigation.navigate(VisitRoute(it)) }) }
        composable<SettingsRoute> { SettingsScreen(navigation::back, onLanguage) }
        composable<SignInRoute> { SignInScreen(navigation::back) }
    }
}

/** Two quick taps must not leave an empty screen. */
private fun NavController.back() {
    if (previousBackStackEntry != null) popBackStack()
}

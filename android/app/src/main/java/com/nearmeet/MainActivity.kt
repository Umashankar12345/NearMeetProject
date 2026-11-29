package com.nearmeet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Event
import com.nearmeet.ui.components.NearMeetBottomBar
import com.nearmeet.ui.components.NearMeetTopBar
import com.nearmeet.ui.screens.*
import com.nearmeet.ui.theme.NearMeetTheme
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationHelper
import kotlinx.coroutines.launch

private enum class Route { Login, Signup, Main, EventDetail, CreateMeetup }

/** Screen state that survives configuration changes like screen rotation. */
class AppState : ViewModel() {
    var selectedEvent by mutableStateOf<Event?>(null)
    var activeTab by mutableStateOf("discover")
    var userLocation by mutableStateOf(LocationHelper.DEFAULT)
    var locationName by mutableStateOf("Locating...")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setOnExitAnimationListener { it.remove() }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            NearMeetTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NearMeetApp()
                }
            }
        }
    }
}

@Composable
fun NearMeetApp() {
    val context = LocalContext.current
    val isAlreadyLoggedIn = FirebaseRepository.currentUser != null
    var route by rememberSaveable { mutableStateOf(if (isAlreadyLoggedIn) Route.Main else Route.Login) }
    var isLoading by remember { mutableStateOf(false) }

    val appState: AppState = viewModel()
    var selectedEvent by appState::selectedEvent
    var activeTab by appState::activeTab
    var userLocation by appState::userLocation
    var locationName by appState::locationName

    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showIntro by rememberSaveable { mutableStateOf(true) }

    fun refreshLocation() {
        scope.launch {
            val loc = LocationHelper.currentLocation(context)
            if (loc != null) {
                userLocation = loc
                locationName = LocationHelper.getAddressName(context, loc.latitude, loc.longitude)
            } else {
                locationName = "Lower East Side, NYC"
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshLocation()
    }

    LaunchedEffect(Unit) {
        if (!LocationHelper.hasPermission(context)) {
            permissionLauncher.launch(LocationHelper.PERMISSIONS)
        } else {
            refreshLocation()
        }
    }

    fun signOut(message: String? = null) {
        FirebaseRepository.signOut()
        selectedEvent = null
        route = Route.Login
        if (message != null) scope.launch { snackbarHostState.showSnackbar(message) }
    }

    BackHandler(enabled = route == Route.Signup) { route = Route.Login }
    BackHandler(enabled = route == Route.EventDetail || route == Route.CreateMeetup) { route = Route.Main }

    val shownRoute = if (route == Route.EventDetail && selectedEvent == null) Route.Main else route

    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = shownRoute,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "routes"
        ) { current ->
            when (current) {
                Route.Login -> LoginScreen(
                    onLoginClick = { email, password ->
                        if (isLoading) return@LoginScreen
                        scope.launch {
                            isLoading = true
                            val error = try {
                                FirebaseRepository.signIn(email, password)
                                route = Route.Main
                                null
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                e.message ?: "Incorrect email or password."
                            } finally {
                                isLoading = false
                            }
                            if (error != null) {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(error)
                            }
                        }
                    },
                    onNavigateToSignup = { route = Route.Signup },
                    isLoading = isLoading
                )
                Route.Signup -> SignupScreen(
                    onSignupClick = { name, email, password ->
                        if (isLoading) return@SignupScreen
                        scope.launch {
                            isLoading = true
                            val error = try {
                                FirebaseRepository.signUp(name, email, password)
                                route = Route.Main
                                null
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                e.message ?: "Could not create your account."
                            } finally {
                                isLoading = false
                            }
                            if (error != null) {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(error)
                            }
                        }
                    },
                    onNavigateToLogin = { route = Route.Login },
                    isLoading = isLoading
                )
                Route.Main -> {
                    Scaffold(
                        topBar = {
                            NearMeetTopBar(
                                currentLocation = locationName,
                                onNotificationClick = {
                                    scope.launch { snackbarHostState.showSnackbar("You're all caught up!") }
                                },
                                onProfileClick = {
                                    signOut("Logged out of NearMeet")
                                }
                            )
                        },
                        bottomBar = {
                            NearMeetBottomBar(
                                currentTab = activeTab,
                                onTabSelected = { activeTab = it },
                                onCreateClick = { route = Route.CreateMeetup }
                            )
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (activeTab) {
                                "radar" -> LiveRadarMapScreen(
                                    userLocation = userLocation,
                                    onNavigateToDetail = { event ->
                                        selectedEvent = event
                                        route = Route.EventDetail
                                    }
                                )
                                "hype" -> HypeRadarScreen(
                                    userLocation = userLocation,
                                    onNavigateToDetail = { event ->
                                        selectedEvent = event
                                        route = Route.EventDetail
                                    }
                                )
                                else -> DiscoverFeedScreen(
                                    userLocation = userLocation,
                                    onNavigateToDetail = { event ->
                                        selectedEvent = event
                                        route = Route.EventDetail
                                    }
                                )
                            }
                        }
                    }
                }
                Route.EventDetail -> selectedEvent?.let { event ->
                    EventDetailsRsvpScreen(
                        event = event,
                        onBack = { route = Route.Main }
                    )
                }
                Route.CreateMeetup -> CreateMeetupScreen(
                    userLocation = userLocation,
                    locationName = locationName,
                    onMeetupCreated = {
                        route = Route.Main
                        scope.launch { snackbarHostState.showSnackbar("Your meetup is now live on the radar.") }
                    },
                    onBack = { route = Route.Main }
                )
            }
        }

        AnimatedVisibility(
            visible = showIntro,
            enter = EnterTransition.None,
            exit = fadeOut(tween(320))
        ) {
            IntroSplash(onFinished = { showIntro = false })
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = if (route == Route.Main) 72.dp else 8.dp)
        )
    }
}

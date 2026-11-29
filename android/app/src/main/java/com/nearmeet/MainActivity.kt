package com.nearmeet

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Event
import com.nearmeet.ui.components.FeedState
import com.nearmeet.ui.components.NearMeetBottomBar
import com.nearmeet.ui.components.NearMeetTopBar
import com.nearmeet.ui.screens.*
import com.nearmeet.ui.theme.NearMeetTheme
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.ErrorUtils
import com.nearmeet.util.GoogleSignInHelper
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationHelper
import com.nearmeet.util.LocationStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class Route { Login, Signup, Main, EventDetail, CreateMeetup, EditMeetup }

/** App-wide state that survives configuration changes. Owns the single nearby-events load. */
class AppState : ViewModel() {
    var selectedEvent by mutableStateOf<Event?>(null)
    var activeTab by mutableStateOf("discover")
    var userLocation by mutableStateOf<LatLng?>(null)
    var locationStatus by mutableStateOf(LocationStatus.Locating)
    var locationName by mutableStateOf("Locating…")
    /** When the current [userLocation] was read (epoch ms); 0 = never. */
    var lastFixAt by mutableStateOf(0L)
    var feed by mutableStateOf(FeedState())
        private set

    private var loadJob: Job? = null

    fun loadEvents() {
        val loc = userLocation ?: return
        if (FirebaseRepository.currentUser == null) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            feed = feed.copy(isLoading = true, error = null)
            feed = try {
                FeedState(events = FirebaseRepository.getNearbyEvents(loc.latitude, loc.longitude))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                feed.copy(isLoading = false, error = ErrorUtils.fromException(e))
            }
        }
    }

    fun clearSession() {
        loadJob?.cancel()
        selectedEvent = null
        activeTab = "discover"
        feed = FeedState()
    }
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
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showIntro by rememberSaveable { mutableStateOf(true) }
    var showSignOutDialog by remember { mutableStateOf(false) }
    // Android stops showing the permission dialog after the user denies it twice ("don't ask again").
    var permissionBlocked by rememberSaveable { mutableStateOf(false) }

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    /** [force] = take a brand-new reading (location pill, "center on me") instead of a recent one. */
    fun refreshLocation(force: Boolean = false) {
        if (!LocationHelper.hasPermission(context)) {
            appState.locationStatus = LocationStatus.PermissionDenied
            appState.locationName = "Location off"
            return
        }
        scope.launch {
            if (appState.userLocation == null) appState.locationStatus = LocationStatus.Locating
            if (force) appState.locationName = "Updating…"
            val loc = LocationHelper.currentLocation(context, maxAgeMs = if (force) 0 else LocationHelper.DEFAULT_MAX_AGE_MS)
            if (loc != null) {
                val previous = appState.userLocation
                // Ignore GPS jitter: only reload the feed when you've actually moved (> 50 m).
                val moved = previous == null ||
                    DistanceUtils.meters(previous.latitude, previous.longitude, loc.latitude, loc.longitude) > 50
                appState.userLocation = loc
                appState.lastFixAt = System.currentTimeMillis()
                appState.locationStatus = LocationStatus.Ready
                if (moved || appState.feed.events.isEmpty()) appState.loadEvents()
                appState.locationName = LocationHelper.getAddressName(context, loc.latitude, loc.longitude)
            } else if (appState.userLocation != null) {
                // Keep the last good position, but restore its name after "Updating…".
                val prev = appState.userLocation!!
                appState.locationName = LocationHelper.getAddressName(context, prev.latitude, prev.longitude)
                if (force) showMessage("Couldn't get a new location fix. Showing your last known position.")
            } else {
                appState.locationStatus = LocationStatus.Unavailable
                appState.locationName = "Location unavailable"
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (!LocationHelper.hasPermission(context)) {
            val activity = context as? Activity
            permissionBlocked = activity != null && LocationHelper.PERMISSIONS.none {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }
        }
        refreshLocation()
    }

    fun enableLocation() {
        when {
            LocationHelper.hasPermission(context) -> {
                if (appState.locationStatus == LocationStatus.Unavailable) {
                    // Permission is fine, the device's location services are off.
                    runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                }
                refreshLocation(force = true)
            }
            permissionBlocked -> runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                )
            }
            else -> permissionLauncher.launch(LocationHelper.PERMISSIONS)
        }
    }

    LaunchedEffect(Unit) {
        if (!LocationHelper.hasPermission(context)) {
            permissionLauncher.launch(LocationHelper.PERMISSIONS)
        } else {
            refreshLocation()
        }
    }

    // Coming back to the app: pick up a newly granted permission / enabled GPS, or re-check a
    // position that's gone stale (you may have moved while the app was in the background).
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
            val stale = System.currentTimeMillis() - appState.lastFixAt > LocationHelper.STALE_AFTER_MS
            when (appState.locationStatus) {
                LocationStatus.Locating -> Unit
                LocationStatus.Ready -> if (stale) refreshLocation()
                else -> refreshLocation()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun onSignedIn() {
        route = Route.Main
        appState.loadEvents()
    }

    fun signInWithGoogle() {
        if (isLoading) return
        scope.launch {
            isLoading = true
            try {
                // null = the user closed Google's account chooser; nothing to report.
                val idToken = GoogleSignInHelper.requestIdToken(context) ?: return@launch
                FirebaseRepository.signInWithGoogle(idToken)
                onSignedIn()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(ErrorUtils.fromException(e))
            } finally {
                isLoading = false
            }
        }
    }

    fun signOut() {
        scope.launch { GoogleSignInHelper.clearState(context) }
        FirebaseRepository.signOut()
        appState.clearSession()
        route = Route.Login
        showMessage("Logged out of NearMeet")
    }

    fun openEvent(event: Event) {
        appState.selectedEvent = event
        route = Route.EventDetail
    }

    BackHandler(enabled = route == Route.Signup) { route = Route.Login }
    BackHandler(enabled = route == Route.CreateMeetup) { route = Route.Main }
    // Same as the on-screen back arrow: reload so RSVP / comment changes show in the lists.
    BackHandler(enabled = route == Route.EventDetail) {
        route = Route.Main
        appState.loadEvents()
    }
    BackHandler(enabled = route == Route.EditMeetup) { route = Route.EventDetail }

    val needsEvent = route == Route.EventDetail || route == Route.EditMeetup
    val shownRoute = if (needsEvent && appState.selectedEvent == null) Route.Main else route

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
                            try {
                                FirebaseRepository.signIn(email, password)
                                onSignedIn()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage(ErrorUtils.fromException(e))
                            } finally {
                                isLoading = false
                            }
                        }
                    },
                    onForgotPassword = { email ->
                        scope.launch {
                            try {
                                FirebaseRepository.sendPasswordReset(email)
                                showMessage("Password reset email sent to ${email.trim()}.")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage(ErrorUtils.fromException(e))
                            }
                        }
                    },
                    onGoogleClick = { signInWithGoogle() },
                    onNavigateToSignup = { route = Route.Signup },
                    isLoading = isLoading
                )
                Route.Signup -> SignupScreen(
                    onSignupClick = { name, email, password ->
                        if (isLoading) return@SignupScreen
                        scope.launch {
                            isLoading = true
                            try {
                                FirebaseRepository.signUp(name, email, password)
                                onSignedIn()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage(ErrorUtils.fromException(e))
                            } finally {
                                isLoading = false
                            }
                        }
                    },
                    onGoogleClick = { signInWithGoogle() },
                    onNavigateToLogin = { route = Route.Login },
                    isLoading = isLoading
                )
                Route.Main -> {
                    Scaffold(
                        topBar = {
                            NearMeetTopBar(
                                currentLocation = appState.locationName,
                                userName = FirebaseRepository.currentUserName,
                                onLocationClick = { enableLocation() },
                                onProfileClick = { appState.activeTab = "profile" }
                            )
                        },
                        bottomBar = {
                            NearMeetBottomBar(
                                currentTab = appState.activeTab,
                                onTabSelected = { appState.activeTab = it },
                                onCreateClick = { route = Route.CreateMeetup }
                            )
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (appState.activeTab) {
                                "radar" -> LiveRadarMapScreen(
                                    feed = appState.feed,
                                    userLocation = appState.userLocation,
                                    locationStatus = appState.locationStatus,
                                    onRetry = appState::loadEvents,
                                    onEnableLocation = { enableLocation() },
                                    onRecenter = { refreshLocation(force = true) },
                                    onNavigateToDetail = ::openEvent
                                )
                                "hype" -> HypeRadarScreen(
                                    feed = appState.feed,
                                    locationStatus = appState.locationStatus,
                                    onRetry = appState::loadEvents,
                                    onEnableLocation = { enableLocation() },
                                    onNavigateToDetail = ::openEvent
                                )
                                "profile" -> ProfileScreen(
                                    userLocation = appState.userLocation,
                                    onNavigateToDetail = ::openEvent,
                                    onCreateClick = { route = Route.CreateMeetup },
                                    onBrowseClick = { appState.activeTab = "discover" },
                                    onSignOutClick = { showSignOutDialog = true },
                                    onAccountDeleted = {
                                        appState.clearSession()
                                        route = Route.Login
                                        showMessage("Your account has been deleted.")
                                    },
                                    onMessage = ::showMessage
                                )
                                else -> DiscoverFeedScreen(
                                    feed = appState.feed,
                                    locationStatus = appState.locationStatus,
                                    onRetry = appState::loadEvents,
                                    onEnableLocation = { enableLocation() },
                                    onCreateClick = { route = Route.CreateMeetup },
                                    onNavigateToDetail = ::openEvent
                                )
                            }
                        }
                    }
                }
                Route.EventDetail -> appState.selectedEvent?.let { event ->
                    EventDetailsRsvpScreen(
                        event = event,
                        onBack = {
                            route = Route.Main
                            appState.loadEvents() // pick up RSVP / comment changes
                        },
                        onEdit = { route = Route.EditMeetup },
                        onDeleted = {
                            appState.selectedEvent = null
                            route = Route.Main
                            appState.loadEvents()
                            showMessage("Meetup deleted.")
                        }
                    )
                }
                Route.EditMeetup -> appState.selectedEvent?.let { event ->
                    CreateMeetupScreen(
                        existing = event,
                        userLocation = appState.userLocation,
                        locationName = appState.locationName,
                        onEnableLocation = { enableLocation() },
                        onMeetupCreated = {},
                        onMeetupUpdated = { updated ->
                            appState.selectedEvent = updated
                            route = Route.EventDetail
                            appState.loadEvents()
                            showMessage("Changes saved.")
                        },
                        onBack = { route = Route.EventDetail }
                    )
                }
                Route.CreateMeetup -> CreateMeetupScreen(
                    userLocation = appState.userLocation,
                    locationName = appState.locationName,
                    onEnableLocation = { enableLocation() },
                    onMeetupCreated = {
                        route = Route.Main
                        appState.loadEvents()
                        showMessage("Your meetup is now live on the radar.")
                    },
                    onBack = { route = Route.Main }
                )
            }
        }

        if (showSignOutDialog) {
            AlertDialog(
                onDismissRequest = { showSignOutDialog = false },
                title = { Text("Log out?") },
                text = { Text("You're signed in as ${FirebaseRepository.currentUser?.email ?: FirebaseRepository.currentUserName}.") },
                confirmButton = {
                    TextButton(onClick = {
                        showSignOutDialog = false
                        signOut()
                    }) { Text("Log out") }
                },
                dismissButton = {
                    TextButton(onClick = { showSignOutDialog = false }) { Text("Cancel") }
                }
            )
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

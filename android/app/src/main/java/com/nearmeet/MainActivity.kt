package com.nearmeet

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import com.google.firebase.firestore.ListenerRegistration
import com.nearmeet.models.AppNotification
import com.nearmeet.models.Event
import com.nearmeet.notifications.InboxWorker
import com.nearmeet.notifications.NotificationHelper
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

private enum class Route { Login, Signup, Main, EventDetail, CreateMeetup, EditMeetup, Inbox }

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

    // ─── Notification inbox (live while the app is open) ───
    var notifications by mutableStateOf<List<AppNotification>>(emptyList())
        private set
    val unreadCount: Int get() = notifications.count { !it.read }
    private var inboxListener: ListenerRegistration? = null

    fun startInbox() {
        if (inboxListener != null) return
        inboxListener = FirebaseRepository.listenToNotifications { notifications = it }
    }

    private fun stopInbox() {
        inboxListener?.remove()
        inboxListener = null
        notifications = emptyList()
    }

    fun markRead(ids: List<String>) {
        viewModelScope.launch { runCatching { FirebaseRepository.markNotificationsRead(ids) } }
    }

    fun clearNotifications() {
        viewModelScope.launch { runCatching { FirebaseRepository.clearNotifications() } }
    }

    fun clearSession() {
        loadJob?.cancel()
        stopInbox()
        selectedEvent = null
        activeTab = "discover"
        feed = FeedState()
    }

    override fun onCleared() {
        stopInbox()
    }
}

class MainActivity : ComponentActivity() {
    /** Meetup to open, set when the app is launched from a notification. */
    private val openEventId = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setOnExitAnimationListener { it.remove() }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openEventId.value = intent?.getStringExtra(NotificationHelper.EXTRA_EVENT_ID)
        setContent {
            NearMeetTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NearMeetApp(
                        openEventId = openEventId.value,
                        onOpenEventHandled = { openEventId.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(NotificationHelper.EXTRA_EVENT_ID)?.let { openEventId.value = it }
    }
}

@Composable
fun NearMeetApp(openEventId: String? = null, onOpenEventHandled: () -> Unit = {}) {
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

    // Permission prompts wait until the user is signed in (not on the login screen), and run one
    // at a time: Android drops a second request made while the first dialog is still showing.
    val signedIn = route != Route.Login && route != Route.Signup
    var locationPromptDone by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        locationPromptDone = true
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

    LaunchedEffect(signedIn) {
        if (!signedIn) return@LaunchedEffect
        if (!LocationHelper.hasPermission(context)) {
            permissionLauncher.launch(LocationHelper.PERMISSIONS)
        } else {
            locationPromptDone = true
            refreshLocation()
        }
    }

    // Coming back to the app: pick up a newly granted permission / enabled GPS, or re-check a
    // position that's gone stale (you may have moved while the app was in the background).
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentlySignedIn by rememberUpdatedState(signedIn)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event != Lifecycle.Event.ON_RESUME || !currentlySignedIn) return@LifecycleEventObserver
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

    // ─── Notifications ───
    var notificationsEnabled by remember { mutableStateOf(NotificationHelper.canNotify(context)) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled = NotificationHelper.canNotify(context)
    }

    fun askForNotificationPermission(force: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            if (force && !NotificationHelper.canNotify(context)) {
                // Pre-Android 13: notifications were switched off in system settings.
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                }
            }
            return
        }
        val prefs = context.getSharedPreferences("nearmeet_ui", Context.MODE_PRIVATE)
        val alreadyAsked = prefs.getBoolean("asked_notifications", false)
        if (!force && alreadyAsked) return
        prefs.edit().putBoolean("asked_notifications", true).apply()
        val activity = context as? Activity
        // Asked before and Android no longer shows the dialog ("don't ask again"): only Settings can turn it on.
        val blocked = alreadyAsked && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        if (force && blocked && !NotificationHelper.canNotify(context)) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        } else {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Signed in: start the background inbox check and the live in-app inbox. */
    fun startNotifications() {
        InboxWorker.schedule(context)
        appState.startInbox()
    }

    LaunchedEffect(Unit) {
        if (FirebaseRepository.currentUser != null) startNotifications()
    }

    // Ask for notifications only once the location prompt (if any) has been answered.
    LaunchedEffect(signedIn, locationPromptDone) {
        if (signedIn && locationPromptDone) askForNotificationPermission(force = false)
    }

    // Re-check after returning from system settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) notificationsEnabled = NotificationHelper.canNotify(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun onSignedIn() {
        route = Route.Main
        appState.loadEvents()
        startNotifications()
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
        InboxWorker.cancel(context)
        FirebaseRepository.signOut()
        appState.clearSession()
        route = Route.Login
        showMessage("Logged out of NearMeet")
    }

    fun openEvent(event: Event) {
        appState.selectedEvent = event
        route = Route.EventDetail
    }

    /** Opens a meetup by id (from a notification or the inbox), or explains why it can't. */
    fun openEventById(eventId: String, cancelled: Boolean = false) {
        if (cancelled) {
            showMessage("That meetup was cancelled by its host.")
            return
        }
        scope.launch {
            try {
                openEvent(FirebaseRepository.getEvent(eventId, appState.userLocation))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(ErrorUtils.fromException(e))
            }
        }
    }

    // Launched from a tapped Android notification.
    LaunchedEffect(openEventId) {
        val id = openEventId ?: return@LaunchedEffect
        onOpenEventHandled()
        if (FirebaseRepository.currentUser != null) openEventById(id)
    }

    BackHandler(enabled = route == Route.Signup) { route = Route.Login }
    BackHandler(enabled = route == Route.CreateMeetup) { route = Route.Main }
    // Same as the on-screen back arrow: reload so RSVP / comment changes show in the lists.
    BackHandler(enabled = route == Route.EventDetail) {
        route = Route.Main
        appState.loadEvents()
    }
    BackHandler(enabled = route == Route.EditMeetup) { route = Route.EventDetail }
    BackHandler(enabled = route == Route.Inbox) { route = Route.Main }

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
                                unreadCount = appState.unreadCount,
                                onNotificationsClick = { route = Route.Inbox },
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
                                        InboxWorker.cancel(context)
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
                        },
                        onHostBlocked = { name ->
                            appState.selectedEvent = null
                            route = Route.Main
                            appState.loadEvents() // their meetups disappear from the feed and map
                            showMessage("$name is blocked.")
                        }
                    )
                }
                Route.Inbox -> InboxScreen(
                    notifications = appState.notifications,
                    notificationsEnabled = notificationsEnabled,
                    onEnableNotifications = { askForNotificationPermission(force = true) },
                    onOpen = { n -> openEventById(n.eventId, cancelled = n.type == "cancelled") },
                    onMarkRead = appState::markRead,
                    onClearAll = appState::clearNotifications,
                    onBack = { route = Route.Main }
                )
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

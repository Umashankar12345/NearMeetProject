package com.nearmeet.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Event
import com.nearmeet.network.RetrofitClient
import com.nearmeet.ui.components.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.ErrorUtils
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationHelper
import kotlinx.coroutines.launch
import java.util.Calendar

sealed interface FeedState {
    data object Loading : FeedState
    data class Loaded(val events: List<Event>) : FeedState
    data class Failed(val message: String) : FeedState
}

enum class FeedFilter(val label: String) { Upcoming("Upcoming"), Today("Today"), Week("This week") }

/** Why the feed is using the default area instead of the device location. */
enum class LocationIssue { PermissionDenied, Unavailable }

/**
 * Home feed state, owned by the app root so it survives trips to the detail and create screens
 * (no reload, no lost scroll position). Call [invalidate] when the data should be fetched again.
 */
class HomeFeed {
    var state by mutableStateOf<FeedState>(FeedState.Loading)
    var origin by mutableStateOf<LatLng?>(null)
    var locationIssue by mutableStateOf<LocationIssue?>(null)
    /** Set when a refresh failed but earlier results are still shown. */
    var refreshError by mutableStateOf<String?>(null)
    var isRefreshing by mutableStateOf(false)
    var filter by mutableStateOf(FeedFilter.Upcoming)
    var needsLoad by mutableStateOf(true)
    val listState = LazyListState()

    fun invalidate() { needsLoad = true }

    suspend fun load(context: Context) {
        // Note: needsLoad is cleared only at the end. HomeScreen's LaunchedEffect is keyed on it,
        // so clearing it up front would restart that effect and cancel this very load.
        val location = LocationHelper.currentLocation(context)
        locationIssue = when {
            location != null -> null
            !LocationHelper.hasPermission(context) -> LocationIssue.PermissionDenied
            else -> LocationIssue.Unavailable
        }
        val point = location ?: LocationHelper.DEFAULT
        origin = point
        val result = try {
            val response = RetrofitClient.instance.getNearbyEvents(point.latitude, point.longitude)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                FeedState.Loaded(body.sortedBy { DateUtils.parseIso(it.date_time)?.time ?: Long.MAX_VALUE })
            } else {
                FeedState.Failed(ErrorUtils.fromResponse(response, "We couldn't load events right now."))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FeedState.Failed(ErrorUtils.fromException(e))
        }
        // A failed refresh shouldn't wipe out events already on screen: keep them and say so.
        val current = state
        if (result is FeedState.Failed && current is FeedState.Loaded) {
            refreshError = result.message
        } else {
            refreshError = null
            state = result
        }
        isRefreshing = false
        needsLoad = false
    }
}

private fun locationAskedBefore(context: Context): Boolean =
    context.getSharedPreferences("nearmeet_prefs", Context.MODE_PRIVATE).getBoolean("location_asked", false)

private const val PAST_GRACE_MS = 2 * 60 * 60 * 1000L // keep events visible until 2h after start

private fun List<Event>.filteredBy(filter: FeedFilter): List<Event> {
    val now = System.currentTimeMillis()
    val endOfToday = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59)
    }.timeInMillis
    val endOfWeek = endOfToday + 6L * 24 * 60 * 60 * 1000
    return filter { event ->
        val t = DateUtils.parseIso(event.date_time)?.time ?: return@filter filter == FeedFilter.Upcoming
        if (t < now - PAST_GRACE_MS) return@filter false
        when (filter) {
            FeedFilter.Upcoming -> true
            FeedFilter.Today -> t <= endOfToday
            FeedFilter.Week -> t <= endOfWeek
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    feed: HomeFeed,
    userName: String?,
    onNavigateToCreateEvent: () -> Unit,
    onEventClick: (Event, LatLng?) -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    fun reload(showSkeleton: Boolean) {
        scope.launch {
            if (showSkeleton) feed.state = FeedState.Loading else feed.isRefreshing = true
            // The feed outlives this screen (rotation), so never leave the spinner stuck on if
            // this coroutine is cancelled; mark the feed for a reload instead.
            try {
                feed.load(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                feed.invalidate()
                throw e
            } finally {
                feed.isRefreshing = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { reload(showSkeleton = true) }

    LaunchedEffect(feed.needsLoad) {
        if (!feed.needsLoad) return@LaunchedEffect
        // Ask for location only once automatically; afterwards the banner's "Enable" button re-asks.
        val prefs = context.getSharedPreferences("nearmeet_prefs", Context.MODE_PRIVATE)
        if (!LocationHelper.hasPermission(context) && !prefs.getBoolean("location_asked", false)) {
            prefs.edit().putBoolean("location_asked", true).apply()
            feed.needsLoad = false
            permissionLauncher.launch(LocationHelper.PERMISSIONS)
        } else {
            // Keep existing results on screen during a background refresh (e.g. after publishing).
            if (feed.state is FeedState.Loaded) feed.isRefreshing = true
            feed.load(context)
        }
    }

    // Banners are inserted above the filter row; LazyColumn keeps the filter row anchored, which
    // would leave a new banner just off-screen. If the user is at the top, bring it into view.
    LaunchedEffect(feed.refreshError, feed.locationIssue) {
        if ((feed.refreshError != null || feed.locationIssue != null) && feed.listState.firstVisibleItemIndex <= 1) {
            feed.listState.animateScrollToItem(0)
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val fabExpanded by remember { derivedStateOf { feed.listState.firstVisibleItemIndex == 0 } }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        val firstName = userName?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotEmpty() }
                        if (scrollBehavior.state.collapsedFraction < 0.5f) {
                            Text(
                                if (firstName != null) "Hi, $firstName" else "Hello there",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("Events near you", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    Box(Modifier.padding(start = 16.dp, end = 4.dp)) { BrandMark(size = 34.dp, elevated = false) }
                },
                actions = {
                    Box(Modifier.padding(end = 8.dp)) {
                        IconButton(onClick = { menuOpen = true }) {
                            if (userName.isNullOrBlank()) {
                                Icon(Icons.Outlined.MoreVert, contentDescription = "Account menu")
                            } else {
                                Avatar(userName, size = 36.dp)
                            }
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (!userName.isNullOrBlank()) {
                                Text(
                                    "Signed in as $userName",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                                HorizontalDivider()
                            }
                            DropdownMenuItem(
                                text = { Text("Log out") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
                                onClick = { menuOpen = false; confirmLogout = true }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surface
                ),
                scrollBehavior = scrollBehavior
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToCreateEvent,
                expanded = fabExpanded,
                // The FAB's text isn't exposed to accessibility services (and is hidden when the
                // FAB collapses), so label the button itself for TalkBack.
                modifier = Modifier.semantics { contentDescription = "Create event" },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Create event") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = feed.isRefreshing,
            onRefresh = { reload(showSkeleton = false) },
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            when (val s = feed.state) {
                FeedState.Loading -> SkeletonList()
                is FeedState.Failed -> LazyColumn(Modifier.fillMaxSize()) {
                    // Scrollable so pull-to-refresh also works from the error state.
                    item {
                        StatusMessage(
                            icon = Icons.Outlined.CloudOff,
                            title = "Couldn't load events",
                            message = s.message,
                            isError = true,
                            actionLabel = "Try again",
                            onAction = { reload(showSkeleton = true) }
                        )
                    }
                }
                is FeedState.Loaded -> {
                    val visible = remember(s.events, feed.filter) { s.events.filteredBy(feed.filter) }
                    LazyColumn(
                        state = feed.listState,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        feed.refreshError?.let { message ->
                            item(key = "refresh-error") {
                                InfoBanner(
                                    icon = Icons.Outlined.CloudOff,
                                    text = "Couldn't refresh. $message",
                                    actionLabel = "Retry",
                                    onAction = { reload(showSkeleton = false) }
                                )
                            }
                        }
                        feed.locationIssue?.let { issue ->
                            item(key = "location-banner") {
                                when (issue) {
                                    LocationIssue.PermissionDenied -> InfoBanner(
                                        icon = Icons.Outlined.LocationOff,
                                        text = "Location access is off, so we're showing events near a default area.",
                                        actionLabel = "Enable",
                                        onAction = {
                                            val activity = context as? android.app.Activity
                                            val canAsk = activity != null && LocationHelper.PERMISSIONS.any {
                                                androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
                                            }
                                            // After a second denial Android stops showing the prompt, so send the
                                            // user to the app's settings page instead of a button that does nothing.
                                            if (canAsk || !locationAskedBefore(context)) {
                                                permissionLauncher.launch(LocationHelper.PERMISSIONS)
                                            } else {
                                                context.startActivity(
                                                    android.content.Intent(
                                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                        android.net.Uri.fromParts("package", context.packageName, null)
                                                    )
                                                )
                                            }
                                        }
                                    )
                                    LocationIssue.Unavailable -> InfoBanner(
                                        icon = Icons.Outlined.LocationOff,
                                        text = "We couldn't find your location, so we're showing events near a default area.",
                                        actionLabel = "Retry",
                                        onAction = { reload(showSkeleton = false) }
                                    )
                                }
                            }
                        }
                        item(key = "filters") {
                            FilterRow(selected = feed.filter, onSelect = { feed.filter = it })
                        }
                        if (visible.isEmpty()) {
                            item(key = "empty") {
                                val (title, message) = when {
                                    s.events.isEmpty() || feed.filter == FeedFilter.Upcoming ->
                                        "Nothing nearby yet" to "There are no upcoming events within 5 km. Be the first to host one for your neighbourhood."
                                    feed.filter == FeedFilter.Today ->
                                        "Nothing on today" to "No events are happening nearby today. Try looking at the whole week."
                                    else ->
                                        "A quiet week" to "No events nearby in the next 7 days. Why not host one?"
                                }
                                StatusMessage(
                                    icon = Icons.Outlined.EventBusy,
                                    title = title,
                                    message = message,
                                    actionLabel = "Host an event",
                                    onAction = onNavigateToCreateEvent
                                )
                            }
                        } else {
                            item(key = "count") {
                                Text(
                                    "${visible.size} ${if (visible.size == 1) "event" else "events"} within 5 km",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                            items(visible, key = { it._id }) { event ->
                                EventCard(
                                    event = event,
                                    origin = feed.origin,
                                    onClick = { onEventClick(event, feed.origin) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            icon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
            title = { Text("Log out?") },
            text = { Text("You'll need to log in again to create or join events.") },
            confirmButton = {
                TextButton(onClick = { confirmLogout = false; onLogout() }) { Text("Log out") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FilterRow(selected: FeedFilter, onSelect: (FeedFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        FeedFilter.entries.forEach { f ->
            val isSelected = f == selected
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(f) },
                label = { Text(f.label) },
                leadingIcon = if (isSelected) {
                    { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else null,
                shape = MaterialTheme.shapes.small,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                modifier = Modifier.heightIn(min = 40.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventCard(
    event: Event,
    origin: LatLng?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val date = remember(event.date_time) { DateUtils.parseIso(event.date_time) }
    val distance = remember(event.location, origin) { distanceLabel(event, origin) }

    ElevatedCard(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(16.dp)) {
            DateBadge(
                month = date?.let { DateUtils.monthShort(it) } ?: "—",
                day = date?.let { DateUtils.dayOfMonth(it) } ?: "?"
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    event.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                MetaRow(Icons.Outlined.Schedule, date?.let { DateUtils.friendly(it) } ?: event.date_time)
                if (distance != null) MetaRow(Icons.Outlined.Place, distance)

                if (event.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        event.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val tags = event.tags.orEmpty().filter { it.isNotBlank() }.take(3)
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) { tags.forEach { TagChip(it) } }
                }

                event.created_by?.name?.takeIf { it.isNotBlank() }?.let { host ->
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(host, size = 24.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Hosted by $host",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

internal fun distanceLabel(event: Event, origin: LatLng?): String? {
    val coords = event.location.coordinates
    if (origin == null || coords.size < 2) return null
    return DistanceUtils.format(DistanceUtils.meters(origin.latitude, origin.longitude, coords[1], coords[0]))
}

@Composable
internal fun DateBadge(month: String, day: String) {
    Column(
        modifier = Modifier
            .width(56.dp)
            .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.medium)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(month, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(day, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun MetaRow(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SkeletonList() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(4) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
                Row(Modifier.fillMaxWidth().padding(16.dp)) {
                    SkeletonBlock(Modifier.size(56.dp, 60.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBlock(Modifier.fillMaxWidth(0.8f).height(18.dp))
                        SkeletonBlock(Modifier.fillMaxWidth(0.5f).height(12.dp))
                        SkeletonBlock(Modifier.fillMaxWidth().height(12.dp))
                        SkeletonBlock(Modifier.fillMaxWidth(0.7f).height(12.dp))
                    }
                }
            }
        }
    }
}

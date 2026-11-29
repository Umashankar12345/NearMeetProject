package com.nearmeet.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Event
import com.nearmeet.ui.components.Avatar
import com.nearmeet.ui.components.TagChip
import com.nearmeet.util.DateUtils
import com.nearmeet.util.LatLng
import java.util.Date
import java.util.Locale

private const val DEFAULT_DURATION_MS = 2 * 60 * 60 * 1000L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EventDetailScreen(
    event: Event,
    origin: LatLng?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val date = remember(event.date_time) { DateUtils.parseIso(event.date_time) }
    val distance = remember(event, origin) { distanceLabel(event, origin) }
    val lat = event.location.coordinates.getOrNull(1)
    val lng = event.location.coordinates.getOrNull(0)
    val host = event.created_by?.name?.takeIf { it.isNotBlank() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { shareEvent(context, event, date) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share event")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 2.dp) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (date != null) {
                        FilledTonalButton(
                            onClick = { addToCalendar(context, event, date, lat, lng) },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f).height(54.dp)
                        ) {
                            Icon(Icons.Outlined.EventAvailable, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Add to calendar")
                        }
                    }
                    if (lat != null && lng != null) {
                        Button(
                            onClick = { openDirections(context, event.title, lat, lng) },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.weight(1f).height(54.dp)
                        ) {
                            Icon(Icons.Rounded.Directions, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Directions")
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            // Header band
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.background)
                        )
                    )
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)
            ) {
                DateBadge(
                    month = date?.let { DateUtils.monthShort(it) } ?: "—",
                    day = date?.let { DateUtils.dayOfMonth(it) } ?: "?"
                )
                Spacer(Modifier.height(16.dp))
                Text(event.title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
                val tags = event.tags.orEmpty().filter { it.isNotBlank() }
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) { tags.forEach { TagChip(it) } }
                }
            }

            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                InfoRow(
                    icon = Icons.Outlined.CalendarMonth,
                    title = date?.let { DateUtils.fullDate(it) } ?: "Date to be confirmed",
                    subtitle = date?.let { "Starts at ${DateUtils.time(it)}" }
                )
                if (lat != null && lng != null) {
                    InfoRow(
                        icon = Icons.Outlined.Place,
                        title = distance ?: "Event location",
                        subtitle = String.format(Locale.US, "%.4f, %.4f", lat, lng)
                    )
                }

                if (host != null) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.large,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(host, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("Hosted by", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(host, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text("About this event", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    event.description.ifBlank { "The host hasn't added a description yet." },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, subtitle: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
        Box(
            Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun launch(context: Context, intent: Intent, failure: String) {
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, failure, Toast.LENGTH_SHORT).show()
    }
}

private fun openDirections(context: Context, title: String, lat: Double, lng: Double) {
    val label = Uri.encode(title)
    val uri = Uri.parse("geo:$lat,$lng?q=$lat,$lng($label)")
    launch(context, Intent(Intent.ACTION_VIEW, uri), "No maps app found on this device")
}

private fun addToCalendar(context: Context, event: Event, date: Date, lat: Double?, lng: Double?) {
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
        putExtra(CalendarContract.Events.TITLE, event.title)
        putExtra(CalendarContract.Events.DESCRIPTION, event.description)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, date.time)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, date.time + DEFAULT_DURATION_MS)
        if (lat != null && lng != null) putExtra(CalendarContract.Events.EVENT_LOCATION, "$lat, $lng")
    }
    launch(context, intent, "No calendar app found on this device")
}

private fun shareEvent(context: Context, event: Event, date: Date?) {
    val text = buildString {
        append(event.title)
        if (date != null) append("\n").append(DateUtils.friendly(date))
        append("\n\nFound on NearMeet")
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, event.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    launch(context, Intent.createChooser(send, "Share event"), "Couldn't open sharing")
}

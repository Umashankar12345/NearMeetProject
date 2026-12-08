package com.nearmeet.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Event
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationStatus

private data class RangeFilter(val label: String, val meters: Double)

private val RANGES = listOf(
    RangeFilter("< 1 km", 1_000.0),
    RangeFilter("< 2 km", 2_000.0),
    RangeFilter("< 5 km", 5_000.0),
    RangeFilter("All (10 km)", 10_000.0),
)

/** Live map of nearby meetups on free OpenStreetMap tiles (MapLibre + OpenFreeMap). */
@Composable
fun LiveRadarMapScreen(
    feed: FeedState,
    userLocation: LatLng?,
    locationStatus: LocationStatus,
    onRetry: () -> Unit,
    onEnableLocation: () -> Unit,
    onRecenter: () -> Unit,
    onNavigateToDetail: (Event) -> Unit,
    modifier: Modifier = Modifier
) {
    var rangeIndex by rememberSaveable { mutableStateOf(1) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var recenterCount by remember { mutableStateOf(0) }
    val range = RANGES[rangeIndex]

    val inRange = remember(feed.events, rangeIndex) {
        feed.events.filter { (it.distance_m ?: Double.MAX_VALUE) <= range.meters }
    }
    val currentEvent = inRange.firstOrNull { it._id == selectedId }
    val outline = MaterialTheme.colorScheme.outline

    Box(modifier = modifier.fillMaxSize()) {
        if (userLocation != null) {
            EventMap(
                events = inRange,
                userLocation = userLocation,
                selectedId = currentEvent?._id,
                onSelect = { selectedId = it._id },
                fitRadiusMeters = range.meters,
                cameraKey = rangeIndex to recenterCount,
                // Room for the chips at the top and the sheet at the bottom.
                contentPadding = PaddingValues(start = 24.dp, top = 104.dp, end = 24.dp, bottom = 220.dp),
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant))
        }

        // Range chips + count
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(RANGES.size) { i ->
                    FilterPill(
                        label = RANGES[i].label,
                        isSelected = rangeIndex == i,
                        onClick = { rangeIndex = i },
                        icon = if (rangeIndex == i) Icons.Default.Place else null
                    )
                }
            }
            if (userLocation != null) {
                Surface(
                    color = BauhausBlack,
                    shape = RoundedCornerShape(2.dp),
                    border = BorderStroke(2.dp, Color.White)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PulsingDot(color = BauhausRed)
                        Text(
                            text = when {
                                feed.isLoading -> "SCANNING..."
                                else -> "${inRange.size} MEETUP${if (inRange.size == 1) "" else "S"} WITHIN ${range.label.removePrefix("< ").substringAfter("(").removeSuffix(")").uppercase()}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            }
        }

        // Recenter
        if (userLocation != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = if (currentEvent != null) 230.dp else 150.dp)
                    .padding(end = 3.dp, bottom = 3.dp)
            ) {
                Surface(
                    color = BauhausYellow,
                    shape = RoundedCornerShape(2.dp),
                    border = BorderStroke(2.dp, outline),
                    modifier = Modifier
                        .size(48.dp)
                        .bauhausShadow(3.dp, outline, 2.dp)
                        .clickable {
                            recenterCount++
                            onRecenter()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.MyLocation, contentDescription = "Center on my location", tint = BauhausBlack, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }

        // Bottom sheet
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        ) {
            HorizontalDivider(thickness = 2.dp, color = outline)
            when {
                currentEvent != null -> SelectedEventSheet(
                    event = currentEvent,
                    onOpen = { onNavigateToDetail(currentEvent) },
                    onClose = { selectedId = null }
                )
                userLocation != null && inRange.isNotEmpty() -> Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.TouchApp, contentDescription = null, tint = BauhausBlue)
                    Text("Tap a pin to see the meetup.", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                userLocation != null && feed.events.isNotEmpty() -> StatusMessage(
                    icon = Icons.Default.Radar,
                    title = "Nothing this close",
                    message = "No meetups within ${range.label.removePrefix("< ")}. Try a wider range.",
                    actionLabel = "Show all",
                    onAction = { rangeIndex = RANGES.lastIndex }
                )
                else -> FeedStateMessage(
                    feed = feed,
                    locationStatus = locationStatus,
                    onRetry = onRetry,
                    onEnableLocation = onEnableLocation,
                    emptyTitle = "No Active Meetups Nearby",
                    emptyMessage = "Be the first to host a meetup and light up the map in this area."
                )
            }
        }
    }
}

@Composable
private fun SelectedEventSheet(event: Event, onOpen: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val outline = MaterialTheme.colorScheme.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = BauhausRed,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(1.5.dp, outline)
            ) {
                Text(
                    eventWhen(event).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Close") }
        }
        Column(modifier = Modifier.padding(end = 4.dp)) {
            Text(
                event.title.uppercase(),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOfNotNull(
                    event.venue_name,
                    event.goingText,
                    "${event.hype_index} hype"
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(modifier = Modifier.weight(1f).padding(end = 3.dp, bottom = 3.dp)) {
                    Button(
                        onClick = onOpen,
                        colors = ButtonDefaults.buttonColors(containerColor = BauhausYellow, contentColor = BauhausBlack),
                        border = BorderStroke(2.dp, outline),
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(3.dp, outline, 2.dp)
                    ) {
                        Text("VIEW DETAILS & RSVP", fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelMedium)
                    }
                }
                event.distance_m?.let { meters ->
                    OutlinedButton(
                        onClick = { openWalkingDirections(context, event) },
                        border = BorderStroke(2.dp, outline),
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(Icons.Default.DirectionsWalk, contentDescription = "Walking directions", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${DistanceUtils.walkingMinutes(meters)} MIN", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/** Opens Google Maps (or any maps app) with walking directions. A plain link, so no API key. */
internal fun openWalkingDirections(context: Context, event: Event) {
    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${event.latitude},${event.longitude}&travelmode=walking")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
}

package com.nearmeet.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.models.Event
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationStatus
import kotlin.math.cos

private data class RangeFilter(val label: String, val meters: Double)

private val RANGES = listOf(
    RangeFilter("All (10 km)", 10_000.0),
    RangeFilter("< 500 m", 500.0),
    RangeFilter("< 1 km", 1_000.0),
    RangeFilter("< 2 km", 2_000.0),
)

private const val MAX_PINS = 8

/**
 * Radar-style overview: pins sit at each meetup's real direction and (scaled) distance from you.
 * TODO(phase 2): replace with a real Google Map (maps-compose) once the Maps API key is set up.
 */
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
    var rangeIndex by rememberSaveable { mutableStateOf(0) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val range = RANGES[rangeIndex]

    val inRange = remember(feed.events, rangeIndex) {
        feed.events.filter { (it.distance_m ?: Double.MAX_VALUE) <= range.meters }
    }
    val pins = inRange.take(MAX_PINS)
    val currentEvent = pins.firstOrNull { it._id == selectedId } ?: pins.firstOrNull()
    val radarRadius = 150.dp

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceDark)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.radialGradient(listOf(ElectricIndigoDark.copy(alpha = 0.5f), SurfaceDark), radius = 900f))
        ) {
            // Rings at 100%, 66% and 33% of the selected range
            listOf(1f, 0.66f, 0.33f).forEach { f ->
                Box(
                    modifier = Modifier
                        .size(radarRadius * 2 * f)
                        .align(Alignment.Center)
                        .border(1.dp, CoralSunset.copy(alpha = 0.25f + 0.3f * (1 - f)), CircleShape)
                )
            }
            Text(
                text = range.label.substringAfter("< ").substringAfter("(").removeSuffix(")"),
                fontSize = 10.sp,
                color = CoralSunset.copy(alpha = 0.7f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = -radarRadius - 8.dp)
            )

            if (userLocation != null) {
                pins.forEach { event ->
                    // Equirectangular projection is accurate enough at city scale.
                    val east = (event.longitude - userLocation.longitude) * 111_320 * cos(Math.toRadians(userLocation.latitude))
                    val north = (event.latitude - userLocation.latitude) * 110_540
                    val scale = (radarRadius.value / range.meters).toFloat()
                    MapPinItem(
                        title = event.title,
                        subtitle = event.distance_m?.let { DistanceUtils.format(it).removeSuffix(" away") } ?: "",
                        isSelected = event._id == currentEvent?._id,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(x = (east * scale).toFloat().dp, y = (-north * scale).toFloat().dp),
                        onClick = { selectedId = event._id }
                    )
                }
            }

            // You
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .align(Alignment.Center)
                    .background(Color.White, CircleShape)
                    .padding(3.dp)
                    .background(ElectricIndigo, CircleShape)
            )
        }

        // Top filter bar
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
                        onClick = { rangeIndex = i; selectedId = null },
                        icon = if (i == 0) Icons.Default.Place else null
                    )
                }
            }
            Surface(
                color = SurfaceContainerLowestLight.copy(alpha = 0.9f),
                shape = RoundedCornerShape(9999.dp),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PulsingDot(color = CoralSunset)
                    Text(
                        text = when {
                            feed.isLoading -> "Scanning…"
                            inRange.size > MAX_PINS -> "Showing top $MAX_PINS of ${inRange.size} meetups"
                            else -> "${inRange.size} meetup${if (inRange.size == 1) "" else "s"} in range"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricIndigoDark,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Recenter
        Surface(
            color = ElectricIndigo,
            shape = CircleShape,
            shadowElevation = 4.dp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp)
                .size(44.dp)
                .clickable(onClick = onRecenter)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MyLocation, contentDescription = "Refresh my location", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }

        // Bottom sheet: selected meetup, or the reason there is none
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
        ) {
            if (currentEvent != null) {
                SelectedEventSheet(currentEvent, onOpen = { onNavigateToDetail(currentEvent) })
            } else if (feed.events.isNotEmpty()) {
                StatusMessage(
                    icon = Icons.Default.Radar,
                    title = "Nothing this close",
                    message = "No meetups within ${range.label.removePrefix("< ")}. Try a wider range.",
                    actionLabel = "Show all",
                    onAction = { rangeIndex = 0 }
                )
            } else {
                FeedStateMessage(
                    feed = feed,
                    locationStatus = locationStatus,
                    onRetry = onRetry,
                    onEnableLocation = onEnableLocation,
                    emptyTitle = "No Active Meetups Nearby",
                    emptyMessage = "Be the first to host a meetup and light up the radar in this area."
                )
            }
        }
    }
}

@Composable
private fun SelectedEventSheet(event: Event, onOpen: () -> Unit) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp, 4.dp)
                .clip(CircleShape)
                .background(OutlineVariantLight)
                .align(Alignment.CenterHorizontally)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(eventWhen(event), style = MaterialTheme.typography.labelMedium, color = OutlineLight)
            Text(
                text = "${event.hype_index}% Hype · ${event.attendees_count} going",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricIndigoDark,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(event.title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        Text(
            text = event.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onOpen,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                shape = RoundedCornerShape(9999.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("View Details & RSVP", fontWeight = FontWeight.Bold)
            }
            event.distance_m?.let { meters ->
                OutlinedButton(
                    onClick = { openWalkingDirections(context, event) },
                    shape = RoundedCornerShape(9999.dp)
                ) {
                    Icon(Icons.Default.DirectionsWalk, contentDescription = "Walking directions")
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("${DistanceUtils.walkingMinutes(meters)} min")
                }
            }
        }
    }
}

/** Opens Google Maps (or any maps app) with walking directions to the event. */
internal fun openWalkingDirections(context: android.content.Context, event: Event) {
    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${event.latitude},${event.longitude}&travelmode=walking")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
}

@Composable
private fun MapPinItem(
    title: String,
    subtitle: String,
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = if (isSelected) CoralSunset else SurfaceContainerLowestLight,
        shape = RoundedCornerShape(9999.dp),
        shadowElevation = 6.dp,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 120.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) Color.White else OnSurfaceLight,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 9.sp,
                color = if (isSelected) Color.White.copy(alpha = 0.9f) else CoralSunset,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

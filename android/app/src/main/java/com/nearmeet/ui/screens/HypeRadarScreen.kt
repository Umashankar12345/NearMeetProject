package com.nearmeet.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Event
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationHelper
import kotlinx.coroutines.launch

@Composable
fun HypeRadarScreen(
    userLocation: LatLng = LocationHelper.DEFAULT,
    onNavigateToDetail: (Event) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf("Top Hype Right Now") }
    var events by remember { mutableStateOf<List<Event>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val coroutineScope = rememberCoroutineScope()

    val tabs = listOf(
        "Top Hype Right Now",
        "Spiking Fast",
        "Hidden Gems",
        "Weekend Plans"
    )

    LaunchedEffect(userLocation) {
        isLoading = true
        coroutineScope.launch {
            try {
                events = FirebaseRepository.getNearbyEvents(userLocation.latitude, userLocation.longitude)
            } catch (e: Exception) {
                events = emptyList()
            } finally {
                isLoading = false
            }
        }
    }

    val spikeEvent = events.maxByOrNull { it.hype_index ?: 0 }
    val rankedEvents = events.sortedByDescending { it.hype_index ?: 0 }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 90.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Header & Status Indicator
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Hype Radar",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Icon(
                            Icons.Default.Sensors,
                            contentDescription = null,
                            tint = ElectricIndigoDark,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Surface(
                        color = SurfaceContainerHighLight,
                        shape = RoundedCornerShape(9999.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingDot(color = CoralSunset)
                            Text(
                                text = "LIVE MAP ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricIndigoDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Text(
                    text = "Real-time sentiment and foot-traffic analytics within 2 miles",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Pulse Banner
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(SurfaceContainerHighLight),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Sensors,
                                contentDescription = null,
                                tint = ElectricIndigoDark,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (events.isNotEmpty()) "${events.size} active hotspots detected right now" else "Scanning area for sentiment momentum",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Live telemetry via geofence pulse",
                                style = MaterialTheme.typography.bodySmall,
                                color = OutlineLight
                            )
                        }

                        Icon(
                            Icons.Default.SignalCellularAlt,
                            contentDescription = null,
                            tint = CoralSunset,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Horizontal Segmented Tabs
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(tabs) { tab ->
                    FilterPill(
                        label = tab,
                        isSelected = selectedTab == tab,
                        onClick = { selectedTab = tab }
                    )
                }
            }
        }

        // Loading state
        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = ElectricIndigo)
                }
            }
        }

        // Empty state
        if (events.isEmpty() && !isLoading) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.TrendingUp,
                            contentDescription = null,
                            tint = OutlineLight,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "No Hype Surges Currently",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Hype rankings calculate based on RSVPs, comments, and attendee velocity. Check back once events start buzzing!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        // Spotlight: Spike of the Hour Card
        if (spikeEvent != null) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToDetail(spikeEvent) }
                ) {
                    Column {
                        // Accent Gradient Bar
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(CoralSunset, ElectricIndigo, AmberGold)
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    color = CoralSunset,
                                    shape = RoundedCornerShape(9999.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Bolt,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "SPIKE OF THE HOUR",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.TrendingUp,
                                        contentDescription = null,
                                        tint = CoralSunset,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "+${spikeEvent.hype_index ?: 85}% foot traffic",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CoralSunset,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            Text(
                                text = spikeEvent.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                text = "${spikeEvent.venue_name ?: "Local Venue"} · ${spikeEvent.date_time}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            // Real-time Density Wave Surge Graph
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Real-time Density Wave",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OutlineLight
                                        )
                                        Text(
                                            text = "Surge Peak",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CoralSunset,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))

                                    Canvas(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                    ) {
                                        val w = size.width
                                        val h = size.height

                                        val path = Path().apply {
                                            moveTo(0f, h * 0.75f)
                                            cubicTo(w * 0.25f, h * 0.7f, w * 0.4f, h * 0.45f, w * 0.6f, h * 0.4f)
                                            cubicTo(w * 0.75f, h * 0.35f, w * 0.85f, h * 0.15f, w, h * 0.05f)
                                            lineTo(w, h)
                                            lineTo(0f, h)
                                            close()
                                        }

                                        drawPath(
                                            path = path,
                                            brush = Brush.verticalGradient(
                                                listOf(CoralSunset.copy(alpha = 0.45f), Color.Transparent)
                                            ),
                                            style = Fill
                                        )

                                        val strokePath = Path().apply {
                                            moveTo(0f, h * 0.75f)
                                            cubicTo(w * 0.25f, h * 0.7f, w * 0.4f, h * 0.45f, w * 0.6f, h * 0.4f)
                                            cubicTo(w * 0.75f, h * 0.35f, w * 0.85f, h * 0.15f, w, h * 0.05f)
                                        }

                                        drawPath(
                                            path = strokePath,
                                            color = CoralSunset,
                                            style = Stroke(width = 3.dp.toPx())
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section Header: Live Hype Rankings
        if (rankedEvents.isNotEmpty()) {
            item {
                Text(
                    text = "Live Hype Rankings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }

            items(rankedEvents) { event ->
                val rankIndex = rankedEvents.indexOf(event) + 1
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToDetail(event) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Ranking number badge
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (rankIndex == 1) CoralSunset else if (rankIndex == 2) AmberGold else ElectricIndigo
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "#$rankIndex",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = event.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "${event.venue_name ?: "Venue"} · ${event.date_time}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${event.hype_index ?: 80}% Hype",
                                style = MaterialTheme.typography.labelMedium,
                                color = CoralSunset,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                text = "${event.attendees_count} going",
                                style = MaterialTheme.typography.bodySmall,
                                color = OutlineLight
                            )
                        }
                    }
                }
            }
        }
    }
}

package com.nearmeet.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
fun LiveRadarMapScreen(
    userLocation: LatLng = LocationHelper.DEFAULT,
    onNavigateToDetail: (Event) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by remember { mutableStateOf("Within 500m") }
    var isHeatmapActive by remember { mutableStateOf(true) }
    var selectedPinIndex by remember { mutableStateOf(0) }
    var events by remember { mutableStateOf<List<Event>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val coroutineScope = rememberCoroutineScope()

    val filterOptions = listOf("Within 500m", "1 mi", "Walking Only", "Biking")

    // Fetch dynamic nearby events from Firebase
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

    val currentEvent = events.getOrNull(selectedPinIndex) ?: events.firstOrNull()

    // Pin offset positions for radar mapping
    val pinOffsets = listOf(
        Pair(90.dp, (-70).dp),
        Pair((-95).dp, (-120).dp),
        Pair(40.dp, 110.dp),
        Pair((-70).dp, 60.dp),
        Pair(110.dp, 40.dp)
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SurfaceDark)
    ) {
        // Radar/Map Background Visualization
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ElectricIndigoDark.copy(alpha = 0.5f),
                            SurfaceDark
                        ),
                        radius = 900f
                    )
                )
        ) {
            // Concentric Radar Circles
            Box(
                modifier = Modifier
                    .size(340.dp)
                    .align(Alignment.Center)
                    .border(1.dp, CoralSunset.copy(alpha = 0.3f), CircleShape)
            )
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .align(Alignment.Center)
                    .border(1.5.dp, ElectricIndigo.copy(alpha = 0.45f), CircleShape)
            )
            Box(
                modifier = Modifier
                    .size(110.dp)
                    .align(Alignment.Center)
                    .background(CoralSunset.copy(alpha = 0.15f), CircleShape)
                    .border(1.5.dp, CoralSunset.copy(alpha = 0.7f), CircleShape)
            )

            // Dynamic Interactive Hotspot Pins from Backend
            if (events.isNotEmpty()) {
                events.take(pinOffsets.size).forEachIndexed { index, event ->
                    val (offsetX, offsetY) = pinOffsets[index]
                    MapPinItem(
                        title = event.title,
                        subtitle = "${event.hype_index ?: 80}% Hype",
                        isSelected = selectedPinIndex == index,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .offset(x = offsetX, y = offsetY),
                        onClick = { selectedPinIndex = index }
                    )
                }
            }

            // User location blue dot
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .align(Alignment.Center)
                    .background(Color.White, CircleShape)
                    .padding(3.dp)
                    .background(ElectricIndigo, CircleShape)
            )
        }

        // Top Floating Filter Bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filterOptions) { opt ->
                    FilterPill(
                        label = opt,
                        isSelected = selectedFilter == opt,
                        onClick = { selectedFilter = opt },
                        icon = if (opt.contains("500m")) Icons.Default.Place else null
                    )
                }
            }

            // Live Flow Banner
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
                        text = "HEATMAP: LIVE FLOW",
                        style = MaterialTheme.typography.labelSmall,
                        color = OnSurfaceLight,
                        fontWeight = FontWeight.Bold
                    )
                    Text(text = "|", color = OutlineLight)
                    Text(
                        text = if (events.isNotEmpty()) "${events.size} meetups active" else "Radar scanning",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricIndigoDark,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Right Rail Floating Controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FloatingMapButton(
                icon = Icons.Default.ViewInAr,
                isActive = false,
                onClick = {}
            )
            FloatingMapButton(
                icon = Icons.Default.LocalFireDepartment,
                isActive = isHeatmapActive,
                activeColor = CoralSunset,
                onClick = { isHeatmapActive = !isHeatmapActive }
            )
            FloatingMapButton(
                icon = Icons.Default.Layers,
                isActive = false,
                onClick = {}
            )
            FloatingMapButton(
                icon = Icons.Default.MyLocation,
                isActive = true,
                activeColor = ElectricIndigo,
                onClick = {}
            )
        }

        // Bottom Selected Event Preview Card or Empty State
        if (currentEvent != null) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .clickable { onNavigateToDetail(currentEvent) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    // Drag handle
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
                        HypeBadge(
                            text = currentEvent.trending_badge ?: "Trending",
                            badgeType = currentEvent.trending_badge ?: "Trending"
                        )
                        Text(
                            text = "${currentEvent.hype_index ?: 80}% Hype Index",
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricIndigoDark,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = currentEvent.title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Text(
                        text = currentEvent.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onNavigateToDetail(currentEvent) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                            shape = RoundedCornerShape(9999.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("View Details & RSVP", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {},
                            shape = RoundedCornerShape(9999.dp)
                        ) {
                            Icon(Icons.Default.DirectionsWalk, contentDescription = "Walk")
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("5 min")
                        }
                    }
                }
            }
        } else if (!isLoading) {
            // Clean empty state card when no events found
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Radar,
                        contentDescription = null,
                        tint = ElectricIndigo,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = "No Active Meetups Nearby",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Be the first to host a meetup and illuminate the radar in this area.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) Color.White else OnSurfaceLight,
                fontWeight = FontWeight.Bold,
                maxLines = 1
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

@Composable
private fun FloatingMapButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    activeColor: Color = ElectricIndigo,
    onClick: () -> Unit
) {
    Surface(
        color = if (isActive) activeColor else SurfaceContainerLowestLight.copy(alpha = 0.9f),
        shape = CircleShape,
        shadowElevation = 4.dp,
        modifier = modifier
            .size(44.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isActive) Color.White else OnSurfaceLight,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

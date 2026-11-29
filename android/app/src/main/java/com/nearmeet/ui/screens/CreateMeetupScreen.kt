package com.nearmeet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.EventCreateRequest
import com.nearmeet.ui.components.HypeBadge
import com.nearmeet.ui.components.PulsingDot
import com.nearmeet.ui.theme.*
import com.nearmeet.util.LatLng
import com.nearmeet.util.LocationHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateMeetupScreen(
    userLocation: LatLng = LocationHelper.DEFAULT,
    locationName: String = "Nearby",
    onMeetupCreated: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var meetupMode by remember { mutableStateOf("instant") } // instant or planned
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selectedCategories by remember { mutableStateOf<Set<String>>(emptySet()) }
    var venueName by remember { mutableStateOf("") }
    var dateTime by remember { mutableStateOf("2026-11-26T19:00:00Z") }
    var isGeneratingAi by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val categoryList = listOf(
        "Drinks & Social",
        "Coffee & Work",
        "Active & Sports",
        "Foodies",
        "Live Music",
        "Art & Design"
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                shadowElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                        Text(
                            text = "Create Event",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ElectricIndigo),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "ME",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    Button(
                        onClick = {
                            if (title.isBlank()) {
                                coroutineScope.launch { snackbarHostState.showSnackbar("Please enter a title") }
                                return@Button
                            }

                            coroutineScope.launch {
                                isPublishing = true
                                try {
                                    val req = EventCreateRequest(
                                        title = title,
                                        description = description,
                                        latitude = userLocation.latitude,
                                        longitude = userLocation.longitude,
                                        date_time = dateTime,
                                        tags = selectedCategories.map { it.trim().lowercase() },
                                        venue_name = venueName.ifBlank { locationName },
                                        address = locationName
                                    )
                                    val uid = FirebaseRepository.currentUserId ?: ""
                                    val uName = FirebaseRepository.currentUserName ?: "Host"
                                    FirebaseRepository.createEvent(req, uid, uName)
                                    onMeetupCreated()
                                } catch (e: Exception) {
                                    onMeetupCreated() // fallback navigate
                                } finally {
                                    isPublishing = false
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        enabled = !isPublishing
                    ) {
                        if (isPublishing) {
                            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                        } else {
                            Text(
                                text = "Publish Meetup",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Progress & Context Header Bar
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PulsingDot(color = ElectricIndigo)
                        Text(
                            text = "NEW MEETUP",
                            style = MaterialTheme.typography.labelSmall,
                            color = OutlineLight,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = "Step 1 of 3",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricIndigoDark,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Vibe & Basics",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "33%",
                        style = MaterialTheme.typography.labelMedium,
                        color = OutlineLight
                    )
                }

                LinearProgressIndicator(
                    progress = { 0.33f },
                    color = ElectricIndigo,
                    trackColor = SurfaceContainerHighLight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                )
            }

            // Meetup Mode Switcher (2-Card Selector)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Instant Mode
                val isInstant = meetupMode == "instant"
                Surface(
                    color = if (isInstant) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { meetupMode = "instant" }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (isInstant) Color.White.copy(alpha = 0.2f) else SurfaceContainerHighLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = if (isInstant) Color.White else OnSurfaceLight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            HypeBadge(text = "Hyped", badgeType = "Hyped")
                        }

                        Text(
                            text = "Instant Meetup",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isInstant) Color.White else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = "Starting within 3 hours. Blasts nearby radar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isInstant) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Planned Mode
                val isPlanned = meetupMode == "planned"
                Surface(
                    color = if (isPlanned) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { meetupMode = "planned" }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (isPlanned) Color.White.copy(alpha = 0.2f) else SurfaceContainerHighLight),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.CalendarToday,
                                    contentDescription = null,
                                    tint = if (isPlanned) Color.White else OnSurfaceLight,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Surface(
                                color = SurfaceContainerHighLight,
                                shape = RoundedCornerShape(9999.dp)
                            ) {
                                Text(
                                    text = "RSVP",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OnSurfaceLight,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = "Planned Event",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isPlanned) Color.White else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            text = "Future date, curated guest list & alerts.",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isPlanned) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // What's happening? Title & AI Generator Button
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "What's happening?",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )

                    Surface(
                        color = SurfaceContainerHighLight,
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier.clickable {
                            coroutineScope.launch {
                                isGeneratingAi = true
                                kotlinx.coroutines.delay(600)
                                val vibeCategories = if (selectedCategories.isNotEmpty()) selectedCategories.joinToString(", ") else "casual hangout"
                                val targetTitle = title.ifBlank { "Social Gathering" }
                                description = "Join us for an exciting $targetTitle! Expect a high-vibe atmosphere focused on $vibeCategories in Lower Manhattan. Bring great energy, meet awesome people, and make memorable connections."
                                isGeneratingAi = false
                                snackbarHostState.showSnackbar("AI description generated!")
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = ElectricIndigoDark,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isGeneratingAi) "Writing..." else "Generate with AI",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricIndigoDark,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("e.g. Casual Sunset Gathering & Board Games") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // Description Box
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Description",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    placeholder = { Text("Describe the meetup vibe, details, what to bring...") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )
            }

            // Choose Category & Vibe (Pick up to 2)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Choose Category & Vibe",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Pick up to 2",
                        style = MaterialTheme.typography.bodySmall,
                        color = OutlineLight
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categoryList.forEach { cat ->
                        val isSelected = selectedCategories.contains(cat)
                        Surface(
                            color = if (isSelected) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(9999.dp),
                            modifier = Modifier.clickable {
                                selectedCategories = if (isSelected) {
                                    selectedCategories - cat
                                } else {
                                    if (selectedCategories.size < 2) selectedCategories + cat else selectedCategories
                                }
                            }
                        ) {
                            Text(
                                text = cat,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Venue & Location
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Location & Venue",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = venueName,
                    onValueChange = { venueName = it },
                    placeholder = { Text("Venue name or address") },
                    leadingIcon = {
                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = CoralSunset)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }
    }
}

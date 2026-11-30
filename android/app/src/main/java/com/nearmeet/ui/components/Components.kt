package com.nearmeet.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.models.Event
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.LocationStatus

/** "Today · 6:30 PM", or "Happening now" while the event is on. */
fun eventWhen(event: Event): String {
    if (event.isLive()) return "Happening now"
    val date = event.startDate ?: return "Date to be announced"
    return DateUtils.friendly(date)
}

/** Everything the event tabs need to know about the shared nearby-events load. */
data class FeedState(
    val events: List<Event> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null,
)

/**
 * Shows the right message when there is nothing to list yet: no location, loading, an error with
 * retry, or an empty result. Renders nothing when [feed] has events to show.
 */
@Composable
fun FeedStateMessage(
    feed: FeedState,
    locationStatus: LocationStatus,
    onRetry: () -> Unit,
    onEnableLocation: () -> Unit,
    emptyTitle: String,
    emptyMessage: String,
    modifier: Modifier = Modifier,
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
) {
    when {
        locationStatus == LocationStatus.PermissionDenied -> StatusMessage(
            icon = Icons.Default.LocationOff,
            title = "Location is off",
            message = "NearMeet needs your location to find meetups around you.",
            actionLabel = "Allow location",
            onAction = onEnableLocation,
            modifier = modifier
        )
        locationStatus == LocationStatus.Unavailable -> StatusMessage(
            icon = Icons.Default.LocationSearching,
            title = "Can't find your location",
            message = "Turn on location services (GPS) and try again.",
            actionLabel = "Try again",
            onAction = onEnableLocation,
            modifier = modifier
        )
        locationStatus == LocationStatus.Locating || (feed.isLoading && feed.events.isEmpty()) -> Box(
            modifier = modifier.fillMaxWidth().padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = ElectricIndigo)
        }
        feed.error != null && feed.events.isEmpty() -> StatusMessage(
            icon = Icons.Default.CloudOff,
            title = "Couldn't load meetups",
            message = feed.error,
            isError = true,
            actionLabel = "Retry",
            onAction = onRetry,
            modifier = modifier
        )
        feed.events.isEmpty() -> StatusMessage(
            icon = Icons.Default.EventBusy,
            title = emptyTitle,
            message = emptyMessage,
            actionLabel = emptyActionLabel,
            onAction = onEmptyAction,
            modifier = modifier
        )
    }
}

@Composable
fun PulsingDot(
    modifier: Modifier = Modifier,
    color: Color = CoralSunset
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )

    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

@Composable
fun HypeBadge(
    text: String,
    badgeType: String = "Hyped", // Hyped, Trending, Spike, Spots
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor, icon) = when (badgeType.lowercase()) {
        "trending" -> Triple(AmberGold, Color.White, Icons.Default.TrendingUp)
        "spike" -> Triple(ElectricIndigo, Color.White, Icons.Default.Bolt)
        "spots" -> Triple(AmberGoldContainer, AmberGoldDark, Icons.Default.ConfirmationNumber)
        else -> Triple(CoralSunset, Color.White, Icons.Default.LocalFireDepartment)
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(9999.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun FilterPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    Surface(
        color = if (isSelected) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(9999.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@Composable
fun NearMeetTopBar(
    currentLocation: String,
    userName: String = "",
    onLocationClick: () -> Unit = {},
    unreadCount: Int = 0,
    onNotificationsClick: () -> Unit = {},
    onProfileClick: () -> Unit = {}
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Logo + Name
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BrandMark(size = 32.dp)
                Text(
                    text = "NearMeet",
                    style = MaterialTheme.typography.headlineSmall,
                    color = ElectricIndigoDark,
                    fontWeight = FontWeight.Bold
                )
            }

            // Location Selector
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                shape = RoundedCornerShape(9999.dp),
                modifier = Modifier.clickable(onClick = onLocationClick)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.LocationOn,
                        contentDescription = "Location",
                        tint = CoralSunset,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = currentLocation,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp)
                    )
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "Refresh location",
                        tint = OutlineLight,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // Bell (inbox, with unread count) + avatar (Profile)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onNotificationsClick) {
                    BadgedBox(
                        badge = {
                            if (unreadCount > 0) {
                                Badge(containerColor = CoralSunset) {
                                    Text(if (unreadCount > 9) "9+" else unreadCount.toString())
                                }
                            }
                        }
                    ) {
                        Icon(
                            if (unreadCount > 0) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                            contentDescription = if (unreadCount > 0) "Notifications, $unreadCount unread" else "Notifications",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Avatar(
                    name = userName,
                    size = 34.dp,
                    modifier = Modifier.clickable(onClick = onProfileClick)
                )
            }
        }
    }
}

@Composable
fun NearMeetBottomBar(
    currentTab: String,
    onTabSelected: (String) -> Unit,
    onCreateClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            BottomNavItem(
                icon = Icons.Outlined.Explore,
                activeIcon = Icons.Filled.Explore,
                label = "Discover",
                isSelected = currentTab == "discover",
                onClick = { onTabSelected("discover") }
            )

            BottomNavItem(
                icon = Icons.Outlined.Map,
                activeIcon = Icons.Filled.Map,
                label = "Live Radar",
                isSelected = currentTab == "radar",
                onClick = { onTabSelected("radar") }
            )

            // Centered Floating Add Button
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(ElectricIndigo, CoralSunset)))
                    .clickable(onClick = onCreateClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = "Create",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            BottomNavItem(
                icon = Icons.Outlined.Sensors,
                activeIcon = Icons.Filled.Sensors,
                label = "Hype Radar",
                isSelected = currentTab == "hype",
                onClick = { onTabSelected("hype") }
            )

            BottomNavItem(
                icon = Icons.Outlined.Person,
                activeIcon = Icons.Filled.Person,
                label = "Profile",
                isSelected = currentTab == "profile",
                onClick = { onTabSelected("profile") }
            )
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isSelected) activeIcon else icon,
            contentDescription = label,
            tint = if (isSelected) ElectricIndigo else OutlineLight,
            modifier = Modifier.size(22.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) ElectricIndigo else OutlineLight,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
fun NearMeetEventCard(
    event: Event,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        // Opaque: a translucent container lets the elevation shadow show through as a grey frame.
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 16:9 Image or Gradient banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                ElectricIndigo.copy(alpha = 0.85f),
                                CoralSunset.copy(alpha = 0.85f)
                            )
                        )
                    )
            ) {
                EventCoverImage(event = event, modifier = Modifier.fillMaxSize())

                // Top Left: real RSVP count, once anyone is going
                if (event.attendees_count > 0) {
                    HypeBadge(
                        text = "${event.attendees_count} going",
                        badgeType = "Hyped",
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    )
                }

                // Top Right: live indicator
                if (event.isLive()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            PulsingDot(color = CoralSunset)
                            Text("NOW", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Bottom Left distance pill
                event.distance_m?.let { meters ->
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.NearMe,
                                contentDescription = "Distance",
                                tint = CoralSunset,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = DistanceUtils.format(meters),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Body Metadata
            Column(modifier = Modifier.padding(14.dp)) {
                // Category Tag Pills
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val displayTags = event.tags.orEmpty().take(2)
                    displayTags.forEach { tag ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(9999.dp)
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = ElectricIndigoDark,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = event.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Footer: Time & Host
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Schedule,
                            contentDescription = "Time",
                            tint = OutlineLight,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = eventWhen(event),
                            style = MaterialTheme.typography.bodySmall,
                            color = OutlineLight
                        )
                    }

                    Text(
                        text = "By ${event.created_by?.name ?: "Host"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricIndigoDark,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
        }
    }
}

/** "──── or ────" followed by the Google button, for the login and signup screens. */
@Composable
fun GoogleSignInSection(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(modifier = Modifier.weight(1f))
            Text(
                "or",
                style = MaterialTheme.typography.bodySmall,
                color = OutlineLight,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            HorizontalDivider(modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(9999.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.nearmeet.R.drawable.ic_google_g),
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "Continue with Google",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// Legacy & Common Compatibility Components
@Composable
fun BrandMark(
    size: androidx.compose.ui.unit.Dp = 34.dp,
    elevated: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(size * 0.22f),
        color = Color.Transparent,
        shadowElevation = if (elevated) 4.dp else 0.dp
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(com.nearmeet.R.drawable.nearmeet_logo),
            contentDescription = "NearMeet Logo",
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun Wordmark(
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
    nearColor: Color = ElectricIndigoDark,
    meetColor: Color = CoralSunset
) {
    Row(modifier = modifier) {
        Text(
            text = "Near",
            style = style,
            color = nearColor,
            fontWeight = FontWeight.ExtraBold
        )
        Text(
            text = "Meet",
            style = style,
            color = meetColor,
            fontWeight = FontWeight.ExtraBold
        )
    }
}

@Composable
fun Avatar(
    name: String,
    size: androidx.compose.ui.unit.Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val initial = name.firstOrNull()?.uppercase() ?: "M"
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(ElectricIndigo),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun TagChip(
    tag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(9999.dp),
        modifier = modifier
    ) {
        Text(
            text = "#$tag",
            style = MaterialTheme.typography.labelSmall,
            color = ElectricIndigoDark,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    error: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLength: Int? = null,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    imeAction: androidx.compose.ui.text.input.ImeAction = androidx.compose.ui.text.input.ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            leadingIcon = leadingIcon?.let { { Icon(it, contentDescription = null) } },
            isError = error != null,
            singleLine = singleLine,
            minLines = minLines,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = imeAction
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onAny = { onImeAction?.invoke() }
            ),
            enabled = enabled,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp, top = 2.dp)
            )
        }
    }
}

@Composable
fun PickerField(
    label: String,
    value: String?,
    placeholder: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    error: String? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = ElectricIndigo)
            Column {
                Text(label, style = MaterialTheme.typography.labelSmall, color = OutlineLight)
                Text(
                    text = value ?: placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (value != null) MaterialTheme.colorScheme.onSurface else OutlineLight
                )
            }
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    isLoading: Boolean = loading
) {
    val isSpinning = loading || isLoading
    Button(
        onClick = onClick,
        enabled = enabled && !isSpinning,
        shape = RoundedCornerShape(9999.dp),
        colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
        modifier = modifier.height(50.dp)
    ) {
        if (isSpinning) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp))
        } else {
            Text(text, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun StatusMessage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isError) CoralSunset else OutlineLight,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = OutlineLight, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(9999.dp)) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun InfoBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon, contentDescription = null, tint = CoralSunset)
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) {
                    Text(actionLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    )
}


package com.nearmeet.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nearmeet.models.Event
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.LocationStatus

/** Solid Neo-Brutalist Bauhaus block offset shadow (no soft blur). */
internal fun Modifier.bauhausShadow(
    offset: Dp = 4.dp,
    color: Color = BauhausBlack,
    cornerRadius: Dp = 2.dp
): Modifier = this.drawBehind {
    val px = offset.toPx()
    val r = cornerRadius.toPx()
    if (r > 0f) {
        drawRoundRect(
            color = color,
            topLeft = Offset(px, px),
            size = size,
            cornerRadius = CornerRadius(r, r)
        )
    } else {
        drawRect(
            color = color,
            topLeft = Offset(px, px),
            size = size
        )
    }
}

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
            CircularProgressIndicator(color = MaterialTheme.colorScheme.outline)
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
    color: Color = BauhausRed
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
            .background(color.copy(alpha = alpha), RoundedCornerShape(1.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(1.dp))
    )
}

@Composable
fun HypeBadge(
    text: String,
    badgeType: String = "Hyped", // Hyped, Trending, Spike, Spots
    modifier: Modifier = Modifier
) {
    val (bgColor, textColor, icon) = when (badgeType.lowercase()) {
        "trending" -> Triple(BauhausYellow, BauhausBlack, Icons.Default.TrendingUp)
        "spike" -> Triple(BauhausBlue, Color.White, Icons.Default.Bolt)
        "spots" -> Triple(BauhausYellow, BauhausBlack, Icons.Default.ConfirmationNumber)
        else -> Triple(BauhausRed, Color.White, Icons.Default.LocalFireDepartment)
    }

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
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
                text = text.uppercase(),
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
    val outline = MaterialTheme.colorScheme.outline
    val bg = if (isSelected) BauhausYellow else MaterialTheme.colorScheme.surfaceContainerLowest
    val fg = if (isSelected) BauhausBlack else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier.padding(end = if (isSelected) 2.dp else 0.dp, bottom = if (isSelected) 2.dp else 0.dp)
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(2.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .then(if (isSelected) Modifier.bauhausShadow(2.dp, outline, 2.dp) else Modifier)
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = fg,
                    fontWeight = FontWeight.Bold
                )
            }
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
    val outline = MaterialTheme.colorScheme.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Logo, with the wordmark and the current location stacked beside it
            // (one line each, so the location gets the full width instead of a tiny pill).
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                BrandMark(size = 38.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NEARMEET",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.5.sp,
                        maxLines = 1
                    )
                    // Tap to refresh the location.
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClickLabel = "Refresh location", onClick = onLocationClick)
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Default.LocationOn,
                            contentDescription = null,
                            tint = BauhausRed,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = currentLocation,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(12.dp))

            // Bell (inbox, with unread count) + avatar (Profile)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(2.dp, outline),
                    modifier = Modifier
                        .size(38.dp)
                        .clickable(onClick = onNotificationsClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        BadgedBox(
                            badge = {
                                if (unreadCount > 0) {
                                    Badge(
                                        containerColor = BauhausRed,
                                        contentColor = Color.White
                                    ) {
                                        Text(
                                            if (unreadCount > 9) "9+" else unreadCount.toString(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(
                                if (unreadCount > 0) Icons.Filled.Notifications else Icons.Outlined.Notifications,
                                contentDescription = if (unreadCount > 0) "Notifications, $unreadCount unread" else "Notifications",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Avatar(
                    name = userName,
                    size = 38.dp,
                    modifier = Modifier.clickable(onClick = onProfileClick)
                )
            }
        }
        HorizontalDivider(thickness = 2.dp, color = outline)
    }
}

@Composable
fun NearMeetBottomBar(
    currentTab: String,
    onTabSelected: (String) -> Unit,
    onCreateClick: () -> Unit
) {
    val outline = MaterialTheme.colorScheme.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        HorizontalDivider(thickness = 2.dp, color = outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 8.dp),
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

            // Centered Bauhaus Create Button
            Box(modifier = Modifier.padding(end = 3.dp, bottom = 3.dp)) {
                Surface(
                    color = BauhausYellow,
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(2.dp, outline),
                    modifier = Modifier
                        .size(46.dp)
                        .bauhausShadow(3.dp, outline, 4.dp)
                        .clickable(onClick = onCreateClick)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Create",
                            tint = BauhausBlack,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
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
    val activeTint = MaterialTheme.colorScheme.onSurface
    val inactiveTint = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (isSelected) activeIcon else icon,
            contentDescription = label,
            tint = if (isSelected) BauhausRed else inactiveTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = if (isSelected) activeTint else inactiveTint,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun NearMeetEventCard(
    event: Event,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 4.dp, bottom = 4.dp)
    ) {
        Card(
            shape = RoundedCornerShape(4.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
            border = BorderStroke(2.dp, outline),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(4.dp, outline, 4.dp)
                .clickable(onClick = onClick)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Cover photo, or the logo watermark when the meetup has none
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                ) {
                    EventCoverImage(event = event, modifier = Modifier.fillMaxSize())

                    // Top Left: real RSVP count (with the limit, if any), once anyone is going
                    if (event.attendees_count > 0 || event.capacity != null) {
                        HypeBadge(
                            text = event.goingText,
                            badgeType = "Trending",
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                        )
                    }

                    // Bottom Right: "Ask to join" meetups (host approves guests; exact spot after approval)
                if (event.requiresApproval) {
                    Surface(
                        color = BauhausYellow,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.HowToReg, contentDescription = null, tint = BauhausBlack, modifier = Modifier.size(12.dp))
                            Text("ASK TO JOIN", style = MaterialTheme.typography.labelSmall, color = BauhausBlack, fontWeight = FontWeight.Black)
                        }
                    }
                }

                // Top Right: live indicator
                    if (event.isLive()) {
                        Surface(
                            color = BauhausBlack,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.5.dp, Color.White),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                PulsingDot(color = BauhausRed)
                                Text("NOW", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    // Bottom Left distance pill
                    event.distance_m?.let { meters ->
                        Surface(
                            color = BauhausBlack,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.dp, Color.White),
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
                                    tint = BauhausYellow,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = DistanceUtils.format(meters).uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 2.dp, color = outline)

                // Body Metadata
                Column(modifier = Modifier.padding(14.dp)) {
                    // Category Tag Pills
                    val displayTags = event.tags.orEmpty().take(2)
                    if (displayTags.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            displayTags.forEachIndexed { idx, tag ->
                                Surface(
                                    color = if (idx == 0) BauhausBlue else MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(2.dp),
                                    border = BorderStroke(1.5.dp, outline)
                                ) {
                                    Text(
                                        text = "#${tag.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (idx == 0) Color.White else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Text(
                        text = event.title.uppercase(),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.ExtraBold,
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

                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                    Spacer(modifier = Modifier.height(8.dp))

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
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = eventWhen(event).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Text(
                            text = "BY ${(event.created_by?.name ?: "HOST").uppercase()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = BauhausBlue,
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
}

/** "──── or ────" followed by the Google button, for the login and signup screens. */
@Composable
fun GoogleSignInSection(onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    val outline = MaterialTheme.colorScheme.outline
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(thickness = 2.dp, color = outline, modifier = Modifier.weight(1f))
            Text(
                "OR",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            HorizontalDivider(thickness = 2.dp, color = outline, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
            OutlinedButton(
                onClick = onClick,
                enabled = enabled,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(2.dp, outline),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .bauhausShadow(4.dp, outline, 2.dp)
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(com.nearmeet.R.drawable.ic_google_g),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    "CONTINUE WITH GOOGLE",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
            }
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
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier = modifier.padding(
            end = if (elevated) 4.dp else 0.dp,
            bottom = if (elevated) 4.dp else 0.dp
        )
    ) {
        Surface(
            modifier = Modifier
                .size(size)
                .then(if (elevated) Modifier.bauhausShadow(4.dp, outline, 4.dp) else Modifier),
            shape = RoundedCornerShape(4.dp),
            color = BauhausWhite,
            border = BorderStroke(2.dp, outline),
            shadowElevation = 0.dp
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(com.nearmeet.R.drawable.nearmeet_logo),
                contentDescription = "NearMeet Logo",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
            )
        }
    }
}

@Composable
fun Wordmark(
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
    nearColor: Color = BauhausBlack,
    meetColor: Color = BauhausRed
) {
    Row(modifier = modifier) {
        Text(
            text = "NEAR",
            style = style,
            color = nearColor,
            fontWeight = FontWeight.Black
        )
        Text(
            text = "MEET",
            style = style,
            color = meetColor,
            fontWeight = FontWeight.Black
        )
    }
}

@Composable
fun Avatar(
    name: String,
    size: androidx.compose.ui.unit.Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val outline = MaterialTheme.colorScheme.outline
    val initial = name.firstOrNull()?.uppercase() ?: "M"
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(4.dp))
            .background(BauhausBlue)
            .border(2.dp, outline, RoundedCornerShape(4.dp)),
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
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
    ) {
        Text(
            text = "#${tag.uppercase()}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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
            label = { Text(label.uppercase(), style = MaterialTheme.typography.labelSmall) },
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
            shape = RoundedCornerShape(2.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                focusedBorderColor = MaterialTheme.colorScheme.outline,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            ),
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Text(
                text = error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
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
    val outline = MaterialTheme.colorScheme.outline
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(2.dp, if (error != null) MaterialTheme.colorScheme.error else outline),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = BauhausBlue)
            Column {
                Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = value ?: placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (value != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (value != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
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
    val outline = MaterialTheme.colorScheme.outline
    Box(modifier = modifier.padding(end = 4.dp, bottom = 4.dp)) {
        Button(
            onClick = onClick,
            enabled = enabled && !isSpinning,
            shape = RoundedCornerShape(2.dp),
            border = BorderStroke(2.dp, outline),
            colors = ButtonDefaults.buttonColors(
                containerColor = BauhausYellow,
                contentColor = BauhausBlack
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .bauhausShadow(4.dp, outline, 2.dp)
        ) {
            if (isSpinning) {
                CircularProgressIndicator(color = BauhausBlack, modifier = Modifier.size(20.dp))
            } else {
                Text(text.uppercase(), fontWeight = FontWeight.Black)
            }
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
    val outline = MaterialTheme.colorScheme.outline
    Box(modifier = modifier.fillMaxWidth().padding(16.dp).padding(end = 4.dp, bottom = 4.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(4.dp, outline, 4.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .background(if (isError) BauhausRed else BauhausYellow, RoundedCornerShape(2.dp))
                        .border(2.dp, outline, RoundedCornerShape(2.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (isError) Color.White else BauhausBlack,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    title.uppercase(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                if (actionLabel != null && onAction != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onAction,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BauhausYellow,
                            contentColor = BauhausBlack
                        ),
                        modifier = Modifier.bauhausShadow(3.dp, outline, 2.dp)
                    ) {
                        Text(actionLabel.uppercase(), fontWeight = FontWeight.Bold)
                    }
                }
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
    val outline = MaterialTheme.colorScheme.outline
    Box(modifier = modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
        Surface(
            color = BauhausYellow,
            shape = RoundedCornerShape(2.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(3.dp, outline, 2.dp)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(BauhausBlack, RoundedCornerShape(2.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Text(text, style = MaterialTheme.typography.bodySmall, color = BauhausBlack, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (actionLabel != null && onAction != null) {
                    Button(
                        onClick = onAction,
                        shape = RoundedCornerShape(2.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BauhausBlack, contentColor = Color.White),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(actionLabel.uppercase(), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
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
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp))
    )
}

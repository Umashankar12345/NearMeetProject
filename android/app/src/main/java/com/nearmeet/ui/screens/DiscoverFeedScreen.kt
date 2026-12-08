package com.nearmeet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import com.nearmeet.R
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Categories
import com.nearmeet.models.Event
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.LocationStatus

private const val CHIP_TRENDING = "Trending"
private const val CHIP_SOON = "Starting Soon"
private const val SOON_WINDOW_MS = 3 * 60 * 60 * 1000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverFeedScreen(
    feed: FeedState,
    locationStatus: LocationStatus,
    onRetry: () -> Unit,
    onEnableLocation: () -> Unit,
    onCreateClick: () -> Unit,
    onNavigateToDetail: (Event) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedChip by rememberSaveable { mutableStateOf(CHIP_TRENDING) }
    var showAssistant by rememberSaveable { mutableStateOf(false) }

    if (showAssistant) {
        AiAssistantSheet(
            events = feed.events,
            onDismiss = { showAssistant = false },
            onOpenEvent = { event ->
                showAssistant = false
                onNavigateToDetail(event)
            }
        )
    }
    val chips = remember { listOf(CHIP_TRENDING, CHIP_SOON) + Categories.all }

    val now = System.currentTimeMillis()
    val filtered = remember(feed.events, searchQuery, selectedChip) {
        val q = searchQuery.trim().lowercase()
        feed.events
            .filter { e ->
                q.isEmpty() || listOfNotNull(e.title, e.description, e.venue_name, e.address)
                    .any { it.lowercase().contains(q) } || e.tags.orEmpty().any { it.contains(q) }
            }
            .filter { e ->
                when (selectedChip) {
                    CHIP_TRENDING, CHIP_SOON -> true
                    else -> Categories.tagFor(selectedChip) in e.tags.orEmpty()
                }
            }
            .let { list ->
                if (selectedChip == CHIP_SOON) list.sortedBy { it.startDate?.time ?: Long.MAX_VALUE } else list
            }
    }
    val isBrowsingDefault = selectedChip == CHIP_TRENDING && searchQuery.isBlank()
    val startingSoon = feed.events.filter { e ->
        val start = e.startDate?.time ?: return@filter false
        e.isLive(now) || start - now in 0..SOON_WINDOW_MS
    }
    val topPick = feed.events.firstOrNull() // already sorted by hype
    val outline = MaterialTheme.colorScheme.outline

    PullToRefreshBox(
        isRefreshing = feed.isLoading && feed.events.isNotEmpty(),
        onRefresh = onRetry,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Search
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .padding(end = 3.dp, bottom = 3.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(3.dp, outline, 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text("Search meetups, venues, tags…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    disabledContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search", tint = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                            // Ask NearMeet AI
                            Surface(
                                color = BauhausYellow,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(2.dp, outline),
                                modifier = Modifier.clickable(onClickLabel = "Ask NearMeet AI") { showAssistant = true }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = BauhausBlack, modifier = Modifier.size(14.dp))
                                    Text("ASK AI", style = MaterialTheme.typography.labelSmall, color = BauhausBlack, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    }
                }
            }

            // Filter chips
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(chips) { chip ->
                        FilterPill(label = chip, isSelected = selectedChip == chip, onClick = { selectedChip = chip })
                    }
                }
            }

            // Load failed but older results are still on screen.
            if (feed.error != null && feed.events.isNotEmpty()) {
                item {
                    InfoBanner(
                        icon = Icons.Default.CloudOff,
                        text = feed.error,
                        actionLabel = "Retry",
                        onAction = onRetry,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            // Location / loading / error / empty states
            item {
                FeedStateMessage(
                    feed = feed,
                    locationStatus = locationStatus,
                    onRetry = onRetry,
                    onEnableLocation = onEnableLocation,
                    emptyTitle = "No meetups nearby yet",
                    emptyMessage = "Nothing is happening within 10 km right now. Host the first one!",
                    emptyActionLabel = "Host a meetup",
                    onEmptyAction = onCreateClick
                )
            }

            if (feed.events.isNotEmpty()) {
                // Top pick: the most hyped meetup nearby
                if (isBrowsingDefault && topPick != null) {
                    item { TopPickCard(event = topPick, total = feed.events.size, onClick = { onNavigateToDetail(topPick) }) }
                }

                // Starting soon carousel
                if (isBrowsingDefault && startingSoon.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PulsingDot(color = BauhausRed)
                                Text(
                                    text = "HAPPENING SOON",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(startingSoon, key = { it._id }) { event ->
                                    NearMeetEventCard(
                                        event = event,
                                        onClick = { onNavigateToDetail(event) },
                                        modifier = Modifier.width(280.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                searchQuery.isNotBlank() -> "RESULTS"
                                selectedChip == CHIP_TRENDING -> "POPULAR NEAR YOU"
                                else -> selectedChip.uppercase()
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Black
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.5.dp, outline)
                        ) {
                            Text(
                                text = "${filtered.size} MEETUP${if (filtered.size == 1) "" else "S"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item {
                        StatusMessage(
                            icon = Icons.Default.SearchOff,
                            title = "No matches",
                            message = "Try a different search or filter.",
                            actionLabel = "Clear filters",
                            onAction = { searchQuery = ""; selectedChip = CHIP_TRENDING }
                        )
                    }
                }

                items(filtered, key = { it._id }) { event ->
                    Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                        NearMeetEventCard(event = event, onClick = { onNavigateToDetail(event) })
                    }
                }
            }
        }
    }
}

@Composable
private fun TopPickCard(event: Event, total: Int, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(end = 4.dp, bottom = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(4.dp, outline, 4.dp)
                .background(BauhausYellow, RoundedCornerShape(4.dp))
                .border(2.dp, outline, RoundedCornerShape(4.dp))
                .clickable(onClick = onClick)
        ) {
            Icon(
                painter = painterResource(R.drawable.logo_watermark),
                contentDescription = null,
                tint = BauhausBlack.copy(alpha = 0.08f),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(width = 100.dp, height = 112.dp)
            )
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = BauhausBlack,
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = BauhausYellow, modifier = Modifier.size(14.dp))
                            Text("TOP PICK NEAR YOU", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Black)
                        }
                    }
                    Surface(
                        color = BauhausWhite,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(1.5.dp, outline)
                    ) {
                        Text(
                            text = "$total ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = BauhausBlack,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Text(
                    text = event.title.uppercase(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = BauhausBlack,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${eventWhen(event)} · ${event.goingText} · ${event.hype_index} hype",
                    style = MaterialTheme.typography.bodySmall,
                    color = BauhausBlack,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = listOfNotNull(event.venue_name, event.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = BauhausBlack,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        color = BauhausBlack,
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            text = "EXPLORE ->",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

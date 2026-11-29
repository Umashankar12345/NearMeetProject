package com.nearmeet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Event
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.LocationStatus

private const val TAB_HYPE = "Top Hype"
private const val TAB_GOING = "Most Going"
private const val TAB_WEEKEND = "This Weekend"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HypeRadarScreen(
    feed: FeedState,
    locationStatus: LocationStatus,
    onRetry: () -> Unit,
    onEnableLocation: () -> Unit,
    onNavigateToDetail: (Event) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by rememberSaveable { mutableStateOf(TAB_HYPE) }
    val tabs = listOf(TAB_HYPE, TAB_GOING, TAB_WEEKEND)

    val ranked = remember(feed.events, selectedTab) {
        when (selectedTab) {
            TAB_GOING -> feed.events.sortedWith(compareByDescending<Event> { it.attendees_count }.thenByDescending { it.hype_index })
            TAB_WEEKEND -> feed.events.filter { e -> e.startDate?.let { DateUtils.isThisWeekend(it) } == true }
            else -> feed.events // repository already sorts by hype
        }
    }
    val leader = ranked.firstOrNull()

    PullToRefreshBox(
        isRefreshing = feed.isLoading && feed.events.isNotEmpty(),
        onRefresh = onRetry,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                        Icon(Icons.Default.Sensors, contentDescription = null, tint = ElectricIndigoDark, modifier = Modifier.size(24.dp))
                    }
                    Text(
                        text = "Meetups within 10 km, ranked by RSVPs and comments. Every RSVP adds 3 hype points and every comment adds 1.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(tabs) { tab ->
                        FilterPill(label = tab, isSelected = selectedTab == tab, onClick = { selectedTab = tab })
                    }
                }
            }

            item {
                FeedStateMessage(
                    feed = feed,
                    locationStatus = locationStatus,
                    onRetry = onRetry,
                    onEnableLocation = onEnableLocation,
                    emptyTitle = "No hype yet",
                    emptyMessage = "Rankings appear once meetups near you get RSVPs and comments."
                )
            }

            if (feed.events.isNotEmpty() && ranked.isEmpty()) {
                item {
                    StatusMessage(
                        icon = Icons.Default.Weekend,
                        title = "Nothing this weekend yet",
                        message = "No meetups near you are scheduled for Saturday or Sunday."
                    )
                }
            }

            if (leader != null) {
                item { LeaderCard(event = leader, tab = selectedTab, onClick = { onNavigateToDetail(leader) }) }

                item {
                    Text(
                        text = "Rankings",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }

                itemsIndexed(ranked, key = { _, e -> e._id }) { index, event ->
                    RankRow(rank = index + 1, event = event, onClick = { onNavigateToDetail(event) })
                }
            }
        }
    }
}

@Composable
private fun LeaderCard(event: Event, tab: String, onClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(Brush.horizontalGradient(listOf(CoralSunset, ElectricIndigo, AmberGold)))
            )
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(color = CoralSunset, shape = RoundedCornerShape(9999.dp)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text(
                            text = if (tab == TAB_WEEKEND) "#1 THIS WEEKEND" else "#1 NEAR YOU",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = listOfNotNull(event.venue_name, eventWhen(event)).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Hype meter
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Hype score", style = MaterialTheme.typography.labelSmall, color = OutlineLight)
                        Text(
                            text = "${event.hype_index}/100 · ${event.attendees_count} going",
                            style = MaterialTheme.typography.labelSmall,
                            color = CoralSunset,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { event.hype_index.coerceIn(0, 100) / 100f },
                        color = CoralSunset,
                        trackColor = SurfaceContainerHighLight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun RankRow(rank: Int, event: Event, onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        shape = RoundedCornerShape(16.dp),
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        when (rank) {
                            1 -> CoralSunset
                            2 -> AmberGold
                            else -> ElectricIndigo
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text("#$rank", style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.ExtraBold)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(eventWhen(event), event.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                Text("${event.hype_index}% Hype", style = MaterialTheme.typography.labelMedium, color = CoralSunset, fontWeight = FontWeight.ExtraBold)
                Text("${event.attendees_count} going", style = MaterialTheme.typography.bodySmall, color = OutlineLight)
            }
        }
    }
}

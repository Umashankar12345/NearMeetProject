package com.nearmeet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = BauhausRed,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            PulsingDot(color = BauhausYellow)
                            Text("LIVE RADAR ACTIVE", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Black)
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "HYPE RADAR",
                            style = MaterialTheme.typography.displayLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Black
                        )
                        Icon(Icons.Default.Sensors, contentDescription = null, tint = BauhausBlue, modifier = Modifier.size(28.dp))
                    }
                    Text(
                        text = "Meetups within 10 km, ranked by real engagement: each RSVP adds 3 hype points and each comment adds 1 (max 100).",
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
                        text = "CURRENT STANDINGS",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black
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
    val outline = MaterialTheme.colorScheme.outline
    Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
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
            Column {
                // Bauhaus 3-block primary color bar (no gradient)
                Row(modifier = Modifier.fillMaxWidth().height(8.dp)) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight().background(BauhausRed))
                    Box(modifier = Modifier.weight(1f).fillMaxHeight().background(BauhausYellow))
                    Box(modifier = Modifier.weight(1f).fillMaxHeight().background(BauhausBlue))
                }
                HorizontalDivider(thickness = 2.dp, color = outline)
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = BauhausRed,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(1.5.dp, outline)
                    ) {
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
                                fontWeight = FontWeight.Black
                            )
                        }
                    }
                    Text(
                        text = event.title.uppercase(),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = listOfNotNull(event.venue_name, eventWhen(event)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Bauhaus Hype Meter
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("HYPE SCORE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                text = "${event.hype_index}/100 · ${event.goingText.uppercase()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = BauhausRed,
                                fontWeight = FontWeight.Black
                            )
                        }
                        val fraction = (event.hype_index.coerceIn(0, 100) / 100f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(14.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp))
                                .border(2.dp, outline, RoundedCornerShape(2.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .background(BauhausYellow)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RankRow(rank: Int, event: Event, onClick: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    val isFirst = rank == 1
    val rowBg = if (isFirst) BauhausYellow else MaterialTheme.colorScheme.surfaceContainerLowest
    val rankText = "#${rank.toString().padStart(2, '0')}"

    Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
        Surface(
            color = rowBg,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(3.dp, outline, 4.dp)
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    rankText,
                    fontSize = 22.sp,
                    color = if (isFirst) BauhausBlack else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = event.title.uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isFirst) BauhausBlack else MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(eventWhen(event), event.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFirst) BauhausBlack.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "${event.hype_index} HYPE",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isFirst) BauhausRed else BauhausBlue,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        event.goingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isFirst) BauhausBlack else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

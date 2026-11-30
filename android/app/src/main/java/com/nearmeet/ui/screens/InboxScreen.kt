package com.nearmeet.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.AppNotification
import com.nearmeet.ui.components.StatusMessage
import com.nearmeet.ui.theme.*

/** In-app notification inbox. Everything shown is marked read when you open it. */
@Composable
fun InboxScreen(
    notifications: List<AppNotification>,
    notificationsEnabled: Boolean,
    onEnableNotifications: () -> Unit,
    onOpen: (AppNotification) -> Unit,
    onMarkRead: (List<String>) -> Unit,
    onClearAll: () -> Unit,
    onBack: () -> Unit,
) {
    var showClearDialog by remember { mutableStateOf(false) }

    // Mark what's on screen as read (the unread dots stay visible until you leave).
    val unreadIds = remember(notifications) { notifications.filterNot { it.read }.map { it.id } }
    LaunchedEffect(unreadIds) {
        if (unreadIds.isNotEmpty()) onMarkRead(unreadIds)
    }

    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                    Text(
                        "Notifications",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (notifications.isNotEmpty()) {
                        TextButton(onClick = { showClearDialog = true }) { Text("Clear all") }
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            if (!notificationsEnabled) {
                item {
                    Surface(
                        color = ElectricIndigoContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Default.NotificationsOff, contentDescription = null, tint = ElectricIndigo)
                            Text(
                                "Notifications are off, so you'll only see these inside the app.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onEnableNotifications) { Text("Turn on", fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }

            if (notifications.isEmpty()) {
                item {
                    StatusMessage(
                        icon = Icons.Default.NotificationsNone,
                        title = "No notifications yet",
                        message = "You'll hear about RSVPs and comments on your meetups, and changes to meetups you're going to."
                    )
                }
            }

            items(notifications, key = { it.id }) { n ->
                InboxRow(n, onClick = { onOpen(n) })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

            if (notifications.isNotEmpty()) {
                item {
                    Text(
                        "Checked about every 15 minutes in the background, and live while the app is open.",
                        style = MaterialTheme.typography.labelSmall,
                        color = OutlineLight,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear all notifications?") },
            confirmButton = {
                TextButton(onClick = { showClearDialog = false; onClearAll() }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { showClearDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun InboxRow(n: AppNotification, onClick: () -> Unit) {
    val (icon, tint) = iconFor(n.type)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (n.read) MaterialTheme.colorScheme.surface else ElectricIndigoContainer.copy(alpha = 0.25f))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                n.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (n.read) FontWeight.Medium else FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                n.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(timeAgo(n.createdAtMillis), style = MaterialTheme.typography.labelSmall, color = OutlineLight)
        }
        if (!n.read) {
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(CoralSunset)
            )
        }
    }
}

private fun iconFor(type: String): Pair<ImageVector, androidx.compose.ui.graphics.Color> = when (type) {
    "rsvp" -> Icons.Default.EventAvailable to ElectricIndigo
    "comment" -> Icons.Default.ChatBubble to AmberGoldDark
    "updated" -> Icons.Default.EditCalendar to ElectricIndigoDark
    "cancelled" -> Icons.Default.EventBusy to CoralSunset
    else -> Icons.Default.Notifications to ElectricIndigo
}

private fun timeAgo(millis: Long): String {
    val mins = (System.currentTimeMillis() - millis) / 60_000
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        mins < 1440 -> "${mins / 60}h ago"
        else -> "${mins / 1440}d ago"
    }
}

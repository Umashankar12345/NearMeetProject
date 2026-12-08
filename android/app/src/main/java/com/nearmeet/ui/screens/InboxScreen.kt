package com.nearmeet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.AppNotification
import com.nearmeet.ui.components.StatusMessage
import com.nearmeet.ui.components.bauhausShadow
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
    val outline = MaterialTheme.colorScheme.outline

    // Mark what's on screen as read (the unread dots stay visible until you leave).
    val unreadIds = remember(notifications) { notifications.filterNot { it.read }.map { it.id } }
    LaunchedEffect(unreadIds) {
        if (unreadIds.isNotEmpty()) onMarkRead(unreadIds)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier.size(40.dp).clickable(onClick = onBack)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                        }
                    }
                    Text(
                        "NOTIFICATIONS",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    if (notifications.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(2.dp, outline),
                            modifier = Modifier.clickable { showClearDialog = true }
                        ) {
                            Text(
                                "CLEAR ALL",
                                style = MaterialTheme.typography.labelSmall,
                                color = BauhausRed,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 2.dp, color = outline)
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!notificationsEnabled) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
                        Surface(
                            color = BauhausYellow,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(2.dp, outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bauhausShadow(4.dp, outline, 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(BauhausBlack, RoundedCornerShape(2.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.NotificationsOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                Text(
                                    "Notifications are off, so you'll only see these inside the app.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = BauhausBlack,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = onEnableNotifications,
                                    shape = RoundedCornerShape(2.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = BauhausBlack, contentColor = Color.White),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("ENABLE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                                }
                            }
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
            }

            if (notifications.isNotEmpty()) {
                item {
                    Text(
                        "Checked about every 15 minutes in the background, and live while the app is open.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("CLEAR ALL NOTIFICATIONS?", fontWeight = FontWeight.Black) },
            confirmButton = {
                TextButton(onClick = { showClearDialog = false; onClearAll() }) {
                    Text("CLEAR", fontWeight = FontWeight.Bold, color = BauhausRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("CANCEL", fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun InboxRow(n: AppNotification, onClick: () -> Unit) {
    val (icon, bgTint, iconTint) = styleFor(n.type)
    val outline = MaterialTheme.colorScheme.outline
    Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(3.dp, outline, 4.dp)
                .clickable(onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(bgTint, RoundedCornerShape(2.dp))
                        .border(2.dp, outline, RoundedCornerShape(2.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            timeAgo(n.createdAtMillis).uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!n.read) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .background(BauhausRed, RoundedCornerShape(1.dp))
                                    .border(1.dp, outline, RoundedCornerShape(1.dp))
                            )
                        }
                    }
                    Text(
                        n.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (n.read) FontWeight.Bold else FontWeight.Black,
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
                }
            }
        }
    }
}

private fun styleFor(type: String): Triple<ImageVector, Color, Color> = when (type) {
    "rsvp" -> Triple(Icons.Default.EventAvailable, BauhausBlue, Color.White)
    "comment" -> Triple(Icons.Default.ChatBubble, BauhausYellow, BauhausBlack)
    "updated" -> Triple(Icons.Default.EditCalendar, BauhausYellow, BauhausBlack)
    "cancelled" -> Triple(Icons.Default.EventBusy, BauhausRed, Color.White)
    "request" -> Triple(Icons.Default.HowToReg, BauhausYellow, BauhausBlack)
    "approved" -> Triple(Icons.Default.CheckCircle, BauhausBlue, Color.White)
    "declined" -> Triple(Icons.Default.DoNotDisturbOn, BauhausRed, Color.White)
    "removed" -> Triple(Icons.Default.PersonRemove, BauhausRed, Color.White)
    else -> Triple(Icons.Default.Notifications, BauhausBlue, Color.White)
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

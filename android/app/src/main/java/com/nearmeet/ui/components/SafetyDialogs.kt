package com.nearmeet.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.BlockedUser
import com.nearmeet.models.ReportReason
import com.nearmeet.ui.theme.BauhausBlue
import com.nearmeet.ui.theme.BauhausRed
import com.nearmeet.util.ErrorUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What's being reported: a meetup, or a comment, written by [userId]. */
data class ReportTarget(
    val kind: String, // "event" | "comment"
    val eventId: String,
    val userId: String,
    val userName: String,
    val content: String,
    val commentId: String? = null,
)

/**
 * Report a meetup or comment: pick a reason, add optional details, and optionally block the person
 * too. [onDone] gets whether they were blocked.
 */
@Composable
fun ReportDialog(target: ReportTarget, onDismiss: () -> Unit, onDone: (blocked: Boolean) -> Unit) {
    var reason by remember { mutableStateOf<ReportReason?>(null) }
    var details by remember { mutableStateOf("") }
    var alsoBlock by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val what = if (target.kind == "event") "meetup" else "comment"

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        shape = RoundedCornerShape(4.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("REPORT THIS ${what.uppercase()}", fontWeight = FontWeight.Black) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Reports are private: ${target.userName} won't know it was you.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                ReportReason.entries.forEach { r ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(selected = reason == r, role = Role.RadioButton, onClick = { reason = r })
                            .padding(vertical = 2.dp)
                    ) {
                        RadioButton(selected = reason == r, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(r.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = details,
                    onValueChange = { if (it.length <= 500) details = it },
                    label = { Text("More details (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(2.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .toggleable(value = alsoBlock, role = Role.Checkbox, onValueChange = { alsoBlock = it })
                ) {
                    Checkbox(checked = alsoBlock, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Also block ${target.userName}", style = MaterialTheme.typography.bodyMedium)
                }
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = reason != null && !sending,
                onClick = {
                    val r = reason ?: return@TextButton
                    scope.launch {
                        sending = true
                        error = null
                        try {
                            FirebaseRepository.report(
                                kind = target.kind,
                                eventId = target.eventId,
                                targetUserId = target.userId,
                                targetName = target.userName,
                                content = target.content,
                                reason = r,
                                details = details,
                                commentId = target.commentId,
                            )
                            if (alsoBlock) FirebaseRepository.blockUser(target.userId, target.userName)
                            onDone(alsoBlock)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = ErrorUtils.fromException(e)
                        } finally {
                            sending = false
                        }
                    }
                }
            ) { Text(if (sending) "SENDING..." else "REPORT", fontWeight = FontWeight.Bold, color = BauhausRed) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !sending) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
    )
}

/** Confirms blocking [name]; [onBlocked] runs after it's saved. */
@Composable
fun BlockDialog(userId: String, name: String, onDismiss: () -> Unit, onBlocked: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        shape = RoundedCornerShape(4.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("BLOCK ${name.uppercase()}?", fontWeight = FontWeight.Black) },
        text = {
            Column {
                Text(
                    "You won't see their meetups, comments, join requests or notifications. " +
                        "They can't join, comment on or ask to join your meetups. They aren't told.\n\n" +
                        "You can unblock them any time in Profile → Blocked people."
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        try {
                            FirebaseRepository.blockUser(userId, name)
                            onBlocked()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = ErrorUtils.fromException(e)
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(if (busy) "BLOCKING..." else "BLOCK", fontWeight = FontWeight.Bold, color = BauhausRed) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
    )
}

/** Profile → Blocked people, with Unblock. [onChanged] runs after someone is unblocked. */
@Composable
fun BlockedUsersDialog(onDismiss: () -> Unit, onChanged: () -> Unit) {
    var users by remember { mutableStateOf<List<BlockedUser>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        try {
            users = FirebaseRepository.getBlockedUsers()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = ErrorUtils.fromException(e)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(4.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("BLOCKED PEOPLE", fontWeight = FontWeight.Black) },
        text = {
            val list = users
            when {
                error != null -> Text(error ?: "", color = MaterialTheme.colorScheme.error)
                list == null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
                list.isEmpty() -> Text("You haven't blocked anyone.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 400.dp)) {
                    items(list, key = { it.userId }) { u ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Avatar(name = u.name, size = 30.dp)
                            Text(u.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(
                                enabled = busy == null,
                                onClick = {
                                    scope.launch {
                                        busy = u.userId
                                        try {
                                            FirebaseRepository.unblockUser(u.userId)
                                            users = users?.filterNot { it.userId == u.userId }
                                            onChanged()
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            error = ErrorUtils.fromException(e)
                                        } finally {
                                            busy = null
                                        }
                                    }
                                }
                            ) { Text(if (busy == u.userId) "..." else "UNBLOCK", fontWeight = FontWeight.Bold, color = BauhausBlue) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("CLOSE", fontWeight = FontWeight.Bold) } }
    )
}

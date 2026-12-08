package com.nearmeet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Event
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.ErrorUtils
import com.nearmeet.util.GoogleSignInHelper
import androidx.compose.ui.platform.LocalContext
import com.nearmeet.util.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val TAB_HOSTING = "Hosting"
private const val TAB_GOING = "Going"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    userLocation: LatLng?,
    onNavigateToDetail: (Event) -> Unit,
    onCreateClick: () -> Unit,
    onBrowseClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onAccountDeleted: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var tab by rememberSaveable { mutableStateOf(TAB_HOSTING) }
    var hosted by remember { mutableStateOf<List<Event>>(emptyList()) }
    var going by remember { mutableStateOf<List<Event>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var displayName by remember { mutableStateOf(FirebaseRepository.currentUserName) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val outline = MaterialTheme.colorScheme.outline

    fun load() {
        scope.launch {
            loading = true
            error = null
            try {
                coroutineScope {
                    val h = async { FirebaseRepository.getHostedEvents(userLocation) }
                    val g = async { FirebaseRepository.getGoingEvents(userLocation) }
                    hosted = h.await()
                    going = g.await()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = ErrorUtils.fromException(e)
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { load() }

    val list = if (tab == TAB_HOSTING) hosted else going
    val upcoming = list.filterNot { it.hasEnded() }
    val past = list.filter { it.hasEnded() }

    PullToRefreshBox(
        isRefreshing = loading && (hosted.isNotEmpty() || going.isNotEmpty()),
        onRefresh = { load() },
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 90.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(4.dp, outline, 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Avatar(name = displayName, size = 60.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(displayName.uppercase(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                                    Text(
                                        FirebaseRepository.currentUser?.email ?: "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = BauhausBlue,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    shape = RoundedCornerShape(2.dp),
                                    border = BorderStroke(2.dp, outline),
                                    modifier = Modifier.size(38.dp).clickable { showRename = true }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Edit, contentDescription = "Edit name", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                StatTile(
                                    label = "Hosting",
                                    value = hosted.count { !it.hasEnded() },
                                    caption = "upcoming",
                                    bg = BauhausYellow,
                                    fg = BauhausBlack,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    label = "Going",
                                    value = going.count { !it.hasEnded() },
                                    caption = "upcoming",
                                    bg = BauhausBlue,
                                    fg = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                                StatTile(
                                    label = "Hosted",
                                    value = hosted.size,
                                    caption = "all time",
                                    bg = MaterialTheme.colorScheme.surfaceContainerLow,
                                    fg = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Tabs
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill(label = "$TAB_HOSTING (${hosted.size})", isSelected = tab == TAB_HOSTING, onClick = { tab = TAB_HOSTING })
                    FilterPill(label = "$TAB_GOING (${going.size})", isSelected = tab == TAB_GOING, onClick = { tab = TAB_GOING })
                }
            }

            when {
                loading && list.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = outline)
                    }
                }
                error != null && list.isEmpty() -> item {
                    StatusMessage(
                        icon = Icons.Default.CloudOff,
                        title = "Couldn't load your meetups",
                        message = error ?: "",
                        isError = true,
                        actionLabel = "Retry",
                        onAction = { load() }
                    )
                }
                list.isEmpty() && tab == TAB_HOSTING -> item {
                    StatusMessage(
                        icon = Icons.Default.Celebration,
                        title = "You haven't hosted yet",
                        message = "Start something: a coffee, a run, a board game night.",
                        actionLabel = "Host a meetup",
                        onAction = onCreateClick
                    )
                }
                list.isEmpty() -> item {
                    StatusMessage(
                        icon = Icons.Default.EventAvailable,
                        title = "No RSVPs yet",
                        message = "Meetups you RSVP to will show up here.",
                        actionLabel = "Browse nearby",
                        onAction = onBrowseClick
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                item { SectionTitle("Upcoming") }
                items(upcoming, key = { "u_" + it._id }) { e ->
                    NearMeetEventCard(event = e, onClick = { onNavigateToDetail(e) })
                }
            }
            if (past.isNotEmpty()) {
                item { SectionTitle("Past") }
                items(past, key = { "p_" + it._id }) { e ->
                    NearMeetEventCard(event = e, onClick = { onNavigateToDetail(e) }, modifier = Modifier.alpha(0.65f))
                }
            }

            // Account
            item {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SectionTitle("Account")
                    Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
                        OutlinedButton(
                            onClick = { showBlocked = true },
                            border = BorderStroke(2.dp, outline),
                            shape = RoundedCornerShape(2.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .bauhausShadow(3.dp, outline, 2.dp)
                        ) {
                            Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("BLOCKED PEOPLE", fontWeight = FontWeight.Black)
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
                        OutlinedButton(
                            onClick = onSignOutClick,
                            border = BorderStroke(2.dp, outline),
                            shape = RoundedCornerShape(2.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .bauhausShadow(3.dp, outline, 2.dp)
                        ) {
                            Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("LOG OUT", fontWeight = FontWeight.Black)
                        }
                    }
                    Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
                        Button(
                            onClick = { showDelete = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BauhausRed,
                                contentColor = Color.White
                            ),
                            border = BorderStroke(2.dp, outline),
                            shape = RoundedCornerShape(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .bauhausShadow(4.dp, outline, 2.dp)
                        ) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("DELETE ACCOUNT", fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
        }
    }

    if (showRename) {
        RenameDialog(
            current = displayName,
            onDismiss = { showRename = false },
            onSaved = { name ->
                showRename = false
                displayName = name
                onMessage("Name updated.")
                load()
            }
        )
    }

    if (showBlocked) {
        BlockedUsersDialog(
            onDismiss = { showBlocked = false },
            onChanged = { onMessage("Unblocked. Pull to refresh the feed to see their meetups again.") }
        )
    }

    if (showDelete) {
        DeleteAccountDialog(
            hostedCount = hosted.size,
            onDismiss = { showDelete = false },
            onDeleted = {
                showDelete = false
                onAccountDeleted()
            }
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun StatTile(
    label: String,
    value: Int,
    caption: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier
) {
    val outline = MaterialTheme.colorScheme.outline
    Surface(
        color = bg,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(2.dp, outline),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.85f))
            Text("$value", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = fg)
            Text(caption, style = MaterialTheme.typography.bodySmall, color = fg.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSaved: (String) -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(current, TextRange(current.length))) }
    val name = field.text
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val valid = name.trim().length in 1..60

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        shape = RoundedCornerShape(4.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        title = { Text("YOUR NAME", fontWeight = FontWeight.Black) },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { if (it.text.length <= 60) field = it },
                singleLine = true,
                isError = error != null,
                supportingText = { Text(error ?: "Shown on meetups you host and comments you post") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                enabled = valid && !saving,
                onClick = {
                    scope.launch {
                        saving = true
                        try {
                            FirebaseRepository.updateDisplayName(name)
                            onSaved(name.trim())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = ErrorUtils.fromException(e)
                        } finally {
                            saving = false
                        }
                    }
                }
            ) { Text(if (saving) "SAVING..." else "SAVE", fontWeight = FontWeight.Bold, color = BauhausBlue) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
    )
}

@Composable
private fun DeleteAccountDialog(hostedCount: Int, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    var password by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val usesPassword = remember { FirebaseRepository.hasPassword }

    AlertDialog(
        onDismissRequest = { if (!deleting) onDismiss() },
        shape = RoundedCornerShape(4.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text("DELETE YOUR ACCOUNT?", fontWeight = FontWeight.Black) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    buildString {
                        append("This permanently deletes your account")
                        if (hostedCount > 0) append(", the $hostedCount meetup${if (hostedCount == 1) "" else "s"} you host")
                        append(", your RSVPs and your comments. This can't be undone.")
                    }
                )
                if (usesPassword) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("CONFIRM WITH YOUR PASSWORD", style = MaterialTheme.typography.labelSmall) },
                        singleLine = true,
                        enabled = !deleting,
                        isError = error != null,
                        supportingText = error?.let { { Text(it) } },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        "You'll be asked to pick your Google account to confirm.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = (!usesPassword || password.isNotEmpty()) && !deleting,
                onClick = {
                    scope.launch {
                        deleting = true
                        error = null
                        try {
                            val credential = if (usesPassword) {
                                FirebaseRepository.passwordCredential(password)
                            } else {
                                val token = GoogleSignInHelper.requestIdToken(context) ?: return@launch
                                FirebaseRepository.googleCredential(token)
                            }
                            FirebaseRepository.deleteAccount(credential)
                            onDeleted()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = ErrorUtils.fromException(e)
                        } finally {
                            deleting = false
                        }
                    }
                }
            ) {
                if (deleting) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Text("DELETE FOREVER", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !deleting) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
    )
}

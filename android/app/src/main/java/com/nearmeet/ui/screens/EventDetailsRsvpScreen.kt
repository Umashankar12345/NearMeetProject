package com.nearmeet.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Comment
import com.nearmeet.models.Event
import com.nearmeet.models.JoinRequest
import com.nearmeet.models.UserData
import androidx.compose.ui.graphics.compositeOver
import com.nearmeet.ui.components.*
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.ErrorUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventDetailsRsvpScreen(
    event: Event,
    onBack: () -> Unit,
    onEdit: (Event) -> Unit,
    onDeleted: () -> Unit,
    /** The user blocked this meetup's host: leave the screen (their meetups are now hidden). */
    onHostBlocked: (name: String) -> Unit,
    modifier: Modifier = Modifier
) {
    var reportTarget by remember { mutableStateOf<ReportTarget?>(null) }
    var blockTarget by remember { mutableStateOf<UserData?>(null) }
    var meetupMenuOpen by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var isRsvped by remember { mutableStateOf(false) }
    var rsvpKnown by remember { mutableStateOf(false) }
    var rsvpInFlight by remember { mutableStateOf(false) }
    var goingCount by remember { mutableStateOf(event.attendees_count) }
    var live by remember { mutableStateOf(event) }
    var comments by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var commentsLoading by remember { mutableStateOf(true) }
    var commentsError by remember { mutableStateOf<String?>(null) }
    var commentsListenKey by remember { mutableIntStateOf(0) } // bump to re-subscribe after an error
    var commentInput by remember { mutableStateOf("") }
    var sendingComment by remember { mutableStateOf(false) }
    var editingComment by remember { mutableStateOf<Comment?>(null) }
    var deletingComment by remember { mutableStateOf<Comment?>(null) }
    var guests by remember { mutableStateOf<List<UserData>?>(null) }
    var guestsError by remember { mutableStateOf<String?>(null) }
    var showAllGuests by remember { mutableStateOf(false) }
    // Ask to join
    var requestPending by remember { mutableStateOf(false) }
    var requests by remember { mutableStateOf<List<JoinRequest>>(emptyList()) }
    var requestBusy by remember { mutableStateOf<String?>(null) } // request being approved/declined
    var removingGuest by remember { mutableStateOf<UserData?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val myId = FirebaseRepository.currentUserId
    val isHost = event.created_by?._id == myId
    val ended = event.hasEnded()
    val capacity = live.capacity
    val full = capacity != null && goingCount >= capacity
    val goingLabel = if (capacity != null) "$goingCount / $capacity going" else "$goingCount going"
    val outline = MaterialTheme.colorScheme.outline
    val needsApproval = live.requiresApproval
    val removedMe = live.removedMe && !isRsvped

    // Live comments: new, edited and deleted comments appear while the screen is open.
    DisposableEffect(event._id, commentsListenKey) {
        commentsLoading = true
        commentsError = null
        val registration = FirebaseRepository.listenToComments(
            event._id,
            onChange = { comments = it; commentsLoading = false; commentsError = null },
            onError = { commentsError = ErrorUtils.fromException(it); commentsLoading = false },
        )
        onDispose { registration?.remove() }
    }

    fun loadGuests(count: Int) {
        coroutineScope.launch {
            guestsError = null
            try {
                guests = FirebaseRepository.getGuestList(event._id, count)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                guestsError = ErrorUtils.fromException(e)
            }
        }
    }

    fun loadRequests() {
        coroutineScope.launch {
            runCatching { FirebaseRepository.getJoinRequests(event._id) }.onSuccess { requests = it }
        }
    }

    /** After an approval/removal: fresh counts, guest list and (for the host) requests. */
    fun refreshPeople(newCount: Int) {
        goingCount = newCount
        live = live.copy(attendees_count = newCount)
        loadGuests(newCount)
        if (isHost) loadRequests()
    }

    LaunchedEffect(event._id) {
        // The event passed in may be a stale list copy; fetch current counts, photo version and,
        // for approved guests of an "Ask to join" meetup, the exact spot.
        launch {
            val fresh = runCatching { FirebaseRepository.getEvent(event._id) }.getOrNull()
            if (fresh != null) {
                // Keep the list's distance unless we now know the exact spot.
                live = if (fresh.exactLocation && !event.exactLocation) fresh else fresh.copy(distance_m = event.distance_m)
                goingCount = fresh.attendees_count
            }
            loadGuests(goingCount)
            // Hosts see pending requests (even if they've since switched "Ask to join" off).
            if (isHost) loadRequests()
            else if (live.requiresApproval) {
                requestPending = runCatching { FirebaseRepository.hasPendingRequest(event._id) }.getOrDefault(false)
            }
        }
        launch {
            try {
                isRsvped = FirebaseRepository.isRsvped(event._id)
                rsvpKnown = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(ErrorUtils.fromException(e))
            }
        }
    }

    fun toggleRsvp() {
        if (rsvpInFlight) return
        coroutineScope.launch {
            rsvpInFlight = true
            try {
                val result = FirebaseRepository.toggleRsvp(event._id)
                isRsvped = result.isGoing
                rsvpKnown = true
                goingCount = result.attendeesCount
                loadGuests(result.attendeesCount)
                snackbarHostState.showSnackbar(if (result.isGoing) "RSVP confirmed! See you there." else "RSVP cancelled.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Refresh the count (e.g. the last spot was just taken by someone else).
                runCatching { FirebaseRepository.getEvent(event._id) }.getOrNull()?.let { fresh ->
                    live = fresh.copy(distance_m = event.distance_m)
                    goingCount = fresh.attendees_count
                }
                snackbarHostState.showSnackbar("Couldn't update your RSVP. ${ErrorUtils.fromException(e)}")
            } finally {
                rsvpInFlight = false
            }
        }
    }

    /** Not going yet on an "Ask to join" meetup: send the request, or withdraw a pending one. */
    fun toggleRequest() {
        if (rsvpInFlight) return
        coroutineScope.launch {
            rsvpInFlight = true
            try {
                if (requestPending) {
                    FirebaseRepository.cancelRequest(event._id)
                    requestPending = false
                    snackbarHostState.showSnackbar("Request withdrawn.")
                } else {
                    FirebaseRepository.requestToJoin(event._id)
                    requestPending = true
                    snackbarHostState.showSnackbar("Request sent! You'll get a notification when the host replies.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(ErrorUtils.fromException(e))
            } finally {
                rsvpInFlight = false
            }
        }
    }

    fun answerRequest(req: JoinRequest, approve: Boolean) {
        if (requestBusy != null) return
        coroutineScope.launch {
            requestBusy = req.userId
            try {
                if (approve) {
                    val count = FirebaseRepository.approveRequest(event._id, req.userId)
                    refreshPeople(count)
                    snackbarHostState.showSnackbar("${req.name} is in. They can now see the exact spot.")
                } else {
                    FirebaseRepository.declineRequest(event._id, req.userId)
                    requests = requests.filterNot { it.userId == req.userId }
                    snackbarHostState.showSnackbar("Request declined.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loadRequests() // e.g. withdrawn in the meantime
                snackbarHostState.showSnackbar(ErrorUtils.fromException(e))
            } finally {
                requestBusy = null
            }
        }
    }

    fun sendComment() {
        val text = commentInput.trim()
        if (text.isEmpty() || sendingComment) return
        commentInput = ""
        coroutineScope.launch {
            sendingComment = true
            try {
                // The live listener shows the comment right away (marked "Sending…" until it's on the server).
                FirebaseRepository.addComment(event._id, text)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Give the text back so nothing the user typed is lost.
                if (commentInput.isEmpty()) commentInput = text
                snackbarHostState.showSnackbar("Comment not posted. ${ErrorUtils.fromException(e)}")
            } finally {
                sendingComment = false
            }
        }
    }

    fun runCommentAction(failure: String, action: suspend () -> Unit) {
        coroutineScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("$failure ${ErrorUtils.fromException(e)}")
            }
        }
    }

    editingComment?.let { target ->
        var draft by remember(target._id) { mutableStateOf(target.text) }
        AlertDialog(
            onDismissRequest = { editingComment = null },
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("EDIT COMMENT", fontWeight = FontWeight.Black) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(FirebaseRepository.MAX_COMMENT_LENGTH) },
                    maxLines = 6,
                    shape = RoundedCornerShape(2.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = draft.isNotBlank() && draft.trim() != target.text,
                    onClick = {
                        editingComment = null
                        runCommentAction("Couldn't edit the comment.") {
                            FirebaseRepository.editComment(event._id, target._id, draft)
                        }
                    }
                ) { Text("SAVE", fontWeight = FontWeight.Bold, color = BauhausBlue) }
            },
            dismissButton = { TextButton(onClick = { editingComment = null }) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
        )
    }

    deletingComment?.let { target ->
        val mine = target.user?._id == myId
        AlertDialog(
            onDismissRequest = { deletingComment = null },
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("DELETE COMMENT?", fontWeight = FontWeight.Black) },
            text = { Text(if (mine) "Your comment will be removed for everyone." else "You're the host: this removes ${target.user?.name ?: "their"}'s comment for everyone.") },
            confirmButton = {
                TextButton(onClick = {
                    deletingComment = null
                    runCommentAction("Couldn't delete the comment.") {
                        FirebaseRepository.deleteComment(event._id, target._id)
                    }
                }) { Text("DELETE", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingComment = null }) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
        )
    }

    removingGuest?.let { guest ->
        AlertDialog(
            onDismissRequest = { removingGuest = null },
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("REMOVE ${guest.name.uppercase()}?", fontWeight = FontWeight.Black) },
            text = {
                Text(
                    "They'll be taken off the guest list and told they were removed. They won't be able " +
                        "to RSVP or ask to join this meetup again." +
                        if (needsApproval) " They'll also lose access to the exact spot." else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    removingGuest = null
                    runCommentAction("Couldn't remove them.") {
                        val count = FirebaseRepository.removeGuest(event._id, guest._id)
                        refreshPeople(count)
                        snackbarHostState.showSnackbar("${guest.name} was removed.")
                    }
                }) { Text("REMOVE", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removingGuest = null }) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
        )
    }

    // Legacy RSVPs (from before the guest list existed) have no real id, so they can't be removed here.
    val removeAction: (UserData) -> (() -> Unit)? = { g ->
        if (isHost && !ended && !g._id.startsWith("legacy-")) ({ removingGuest = g }) else null
    }

    if (showAllGuests) {
        AlertDialog(
            onDismissRequest = { showAllGuests = false },
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("WHO'S GOING (${guests?.size ?: goingCount})", fontWeight = FontWeight.Black) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 420.dp)) {
                    items(guests.orEmpty(), key = { it._id }) { GuestRow(it, isMe = it._id == myId, onRemove = removeAction(it)) }
                }
            },
            confirmButton = { TextButton(onClick = { showAllGuests = false }) { Text("CLOSE", fontWeight = FontWeight.Bold) } }
        )
    }

    val hostId = event.created_by?._id.orEmpty()
    val hostName = event.created_by?.name?.takeIf { it.isNotBlank() } ?: "the host"

    /** After blocking [who]: leave if it's the host, otherwise just hide their comments. */
    fun afterBlocked(who: UserData) {
        if (who._id == hostId) onHostBlocked(who.name)
        else {
            comments = comments.filterNot { it.user?._id == who._id }
            commentsListenKey++ // re-subscribe so the filter applies to live updates too
            coroutineScope.launch { snackbarHostState.showSnackbar("${who.name} is blocked.") }
        }
    }

    reportTarget?.let { target ->
        ReportDialog(
            target = target,
            onDismiss = { reportTarget = null },
            onDone = { blocked ->
                reportTarget = null
                if (blocked) afterBlocked(UserData(target.userId, target.userName, ""))
                else coroutineScope.launch { snackbarHostState.showSnackbar("Thanks. We'll review your report.") }
            }
        )
    }

    blockTarget?.let { who ->
        BlockDialog(
            userId = who._id,
            name = who.name,
            onDismiss = { blockTarget = null },
            onBlocked = { blockTarget = null; afterBlocked(who) }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("DELETE THIS MEETUP?", fontWeight = FontWeight.Black) },
            text = { Text("\"${event.title}\" will be removed for everyone, along with its comments and photo. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    coroutineScope.launch {
                        deleting = true
                        try {
                            FirebaseRepository.deleteEvent(event._id)
                            onDeleted()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            snackbarHostState.showSnackbar("Couldn't delete the meetup. ${ErrorUtils.fromException(e)}")
                        } finally {
                            deleting = false
                        }
                    }
                }) { Text("DELETE", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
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
                            text = if (isHost) "YOUR MEETUP" else "EVENT DETAILS",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isHost) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(2.dp, outline),
                                modifier = Modifier.size(40.dp).clickable(enabled = !deleting) { onEdit(live) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit meetup", modifier = Modifier.size(18.dp))
                                }
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(2.dp, outline),
                                modifier = Modifier.size(40.dp).clickable(enabled = !deleting) { showDeleteDialog = true }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (deleting) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                                    else Icon(Icons.Default.DeleteOutline, contentDescription = "Delete meetup", tint = BauhausRed, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(2.dp, outline),
                            modifier = Modifier.size(40.dp).clickable { shareEvent(context, live) }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                            }
                        }
                        // Someone else's meetup: report it or block its host.
                        if (!isHost && hostId.isNotBlank()) {
                            Box {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    shape = RoundedCornerShape(2.dp),
                                    border = BorderStroke(2.dp, outline),
                                    modifier = Modifier.size(40.dp).clickable { meetupMenuOpen = true }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "More options", modifier = Modifier.size(20.dp))
                                    }
                                }
                                DropdownMenu(expanded = meetupMenuOpen, onDismissRequest = { meetupMenuOpen = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Report meetup") },
                                        leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null) },
                                        onClick = {
                                            meetupMenuOpen = false
                                            reportTarget = ReportTarget(
                                                kind = "event",
                                                eventId = event._id,
                                                userId = hostId,
                                                userName = hostName,
                                                content = "${live.title}\n\n${live.description}",
                                            )
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Block $hostName", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = {
                                            meetupMenuOpen = false
                                            blockTarget = UserData(hostId, hostName, "")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 2.dp, color = outline)
            }
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                HorizontalDivider(thickness = 2.dp, color = outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = (if (goingCount == 0 && capacity == null) "BE THE FIRST TO GO" else goingLabel).uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Black
                        )
                        Text(
                            text = listOfNotNull(
                                when {
                                    capacity == null || ended -> null
                                    full -> "Full"
                                    capacity - goingCount == 1 -> "1 spot left"
                                    else -> "${capacity - goingCount} spots left"
                                },
                                when {
                                    !needsApproval || ended -> null
                                    isHost && requests.isNotEmpty() -> "${requests.size} waiting for you"
                                    isHost -> "You approve guests"
                                    requestPending -> "Waiting for the host"
                                    !isRsvped -> "Host approves guests"
                                    else -> null
                                },
                                if (isHost) "You're the host" else "Hosted by ${event.created_by?.name ?: "a NearMeet member"}"
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (full && !ended) BauhausRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Hosts don't RSVP to their own meetup: they get a shortcut to edit it instead.
                    if (isHost && !isRsvped) {
                        Box(modifier = Modifier.padding(end = 3.dp, bottom = 3.dp)) {
                            OutlinedButton(
                                onClick = { onEdit(live) },
                                enabled = !deleting && !ended,
                                border = BorderStroke(2.dp, outline),
                                shape = RoundedCornerShape(2.dp),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = BauhausYellow,
                                    contentColor = BauhausBlack
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .bauhausShadow(3.dp, outline, 2.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (ended) "EVENT ENDED" else "EDIT MEETUP", fontWeight = FontWeight.Black)
                            }
                        }
                    } else {
                        Box(modifier = Modifier.padding(end = 3.dp, bottom = 3.dp)) {
                            // Going: leave. "Ask to join" meetup: request / withdraw. Otherwise: RSVP.
                            val asking = needsApproval && !isRsvped
                            Button(
                                onClick = { if (asking) toggleRequest() else toggleRsvp() },
                                // Full: people already going can still cancel (and requests withdrawn), nobody new can join.
                                enabled = rsvpKnown && !rsvpInFlight && !ended && !removedMe &&
                                    (isRsvped || requestPending || !full),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = when {
                                        isRsvped -> BauhausRed
                                        requestPending -> MaterialTheme.colorScheme.surfaceContainerLowest
                                        else -> BauhausYellow
                                    },
                                    contentColor = if (isRsvped) Color.White else BauhausBlack
                                ),
                                border = BorderStroke(2.dp, outline),
                                shape = RoundedCornerShape(2.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .bauhausShadow(3.dp, outline, 2.dp)
                            ) {
                                when {
                                    rsvpInFlight || !rsvpKnown -> CircularProgressIndicator(
                                        color = if (isRsvped) Color.White else BauhausBlack,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    ended -> Text("EVENT ENDED", fontWeight = FontWeight.Black)
                                    removedMe -> Text("REMOVED BY HOST", fontWeight = FontWeight.Black)
                                    requestPending -> {
                                        Icon(Icons.Default.HourglassTop, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("REQUESTED · CANCEL", fontWeight = FontWeight.Black)
                                    }
                                    full && !isRsvped -> Text("FULL", fontWeight = FontWeight.Black)
                                    asking -> Text("REQUEST TO JOIN", style = MaterialTheme.typography.labelLarge, color = BauhausBlack, fontWeight = FontWeight.Black)
                                    isRsvped -> {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("YOU'RE GOING", style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Black)
                                    }
                                    else -> Text("RSVP NOW", style = MaterialTheme.typography.labelLarge, color = BauhausBlack, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(end = 4.dp, bottom = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp)
                            .bauhausShadow(4.dp, outline, 4.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(4.dp))
                            .border(2.dp, outline, RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp))
                    ) {
                        val hasPhoto = EventCoverImage(event = live, modifier = Modifier.fillMaxSize())
                        if (hasPhoto) Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))))
                        )

                        Surface(
                            color = if (event.isLive()) BauhausRed else BauhausBlack,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.5.dp, Color.White),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val isLiveNow = event.isLive()
                                if (isLiveNow) PulsingDot(color = BauhausYellow)
                                Text(
                                    text = when {
                                        isLiveNow -> "HAPPENING NOW"
                                        ended -> "ENDED"
                                        else -> "UPCOMING"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (live.hype_index > 0) HypeBadge(text = "${live.hype_index} hype", badgeType = "Hyped")
                            event.distance_m?.let { meters ->
                                HeroPill(icon = Icons.Default.Place, text = DistanceUtils.format(meters))
                            }
                            Surface(
                                color = BauhausYellow,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(1.5.dp, outline)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.Group, contentDescription = null, tint = BauhausBlack, modifier = Modifier.size(12.dp))
                                    Text(
                                        (if (full) "Full · $goingLabel" else goingLabel).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BauhausBlack,
                                        fontWeight = FontWeight.Black
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Title & tags
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!event.tags.isNullOrEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            event.tags.forEach { TagChip(tag = it) }
                        }
                    }
                    Text(
                        text = event.title.uppercase(),
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // Date
            item {
                val start = event.startDate
                InfoCard(
                    icon = Icons.Default.CalendarToday,
                    iconBg = BauhausYellow,
                    iconTint = BauhausBlack,
                    title = eventWhen(event),
                    subtitle = start?.let { "${DateUtils.fullDate(it)} · ${DateUtils.time(it)}" } ?: "Time to be announced",
                    trailing = if (start != null && !ended) {
                        {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(1.5.dp, outline),
                                modifier = Modifier.clickable { addToCalendar(context, live) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.EditCalendar, contentDescription = "Add to calendar", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(14.dp))
                                    Text("+ CAL", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Black)
                                }
                            }
                        }
                    } else null
                )
            }

            // Location (on "Ask to join" meetups, only the rough area until you're approved)
            item {
                if (!live.exactLocation) InfoCard(
                    icon = Icons.Default.Lock,
                    iconBg = MaterialTheme.colorScheme.surfaceContainerLowest,
                    iconTint = BauhausRed,
                    title = "Exact spot after approval",
                    subtitle = listOfNotNull(
                        live.distance_m?.let { "About ${DistanceUtils.format(it)}" },
                        "The host shares the place once you're in"
                    ).joinToString(" · "),
                ) else InfoCard(
                    icon = Icons.Default.LocationOn,
                    iconBg = MaterialTheme.colorScheme.surfaceContainerLowest,
                    iconTint = BauhausRed,
                    title = live.venue_name ?: "Meetup spot",
                    subtitle = listOfNotNull(live.address, live.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · ")
                        .ifBlank { "See map for directions" },
                    trailing = {
                        Surface(
                            color = BauhausBlue,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(1.5.dp, outline),
                            modifier = Modifier.clickable { openWalkingDirections(context, live) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.DirectionsWalk, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Text("GO", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                )
            }

            // Mini map of the spot
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(end = 3.dp, bottom = 3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .bauhausShadow(3.dp, outline, 4.dp)
                            .border(2.dp, outline, RoundedCornerShape(4.dp))
                            .clip(RoundedCornerShape(4.dp))
                    ) {
                        EventMap(
                            events = listOf(live),
                            userLocation = null,
                            selectedId = event._id,
                            interactive = false,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // Description
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("ABOUT THIS MEETUP", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black)
                    Text(
                        text = event.description.ifBlank { "The host hasn't added a description yet." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Join requests (host only, while any are pending)
            if (isHost && requests.isNotEmpty()) item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(end = 3.dp, bottom = 3.dp)
                ) {
                    Surface(
                        color = BauhausYellow.copy(alpha = 0.18f).compositeOver(MaterialTheme.colorScheme.surfaceContainerLowest),
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(3.dp, outline, 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "REQUESTS TO JOIN (${requests.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Black
                            )
                            if (full) Text(
                                "Your meetup is full. Raise the guest limit (Edit) to approve more people.",
                                style = MaterialTheme.typography.bodySmall,
                                color = BauhausRed
                            )
                            requests.forEach { req ->
                                RequestRow(
                                    req = req,
                                    busy = requestBusy == req.userId,
                                    enabled = requestBusy == null && !ended,
                                    onApprove = { answerRequest(req, approve = true) },
                                    onDecline = { answerRequest(req, approve = false) }
                                )
                            }
                        }
                    }
                }
            }

            // Who's going
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(end = 3.dp, bottom = 3.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(3.dp, outline, 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    (if (capacity != null) "WHO'S GOING ($goingCount/$capacity)" else "WHO'S GOING ($goingCount)"),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Black
                                )
                                if ((guests?.size ?: 0) > GUEST_PREVIEW) {
                                    TextButton(onClick = { showAllGuests = true }) {
                                        Text("SEE ALL", fontWeight = FontWeight.Bold, color = BauhausBlue)
                                    }
                                }
                            }
                            val list = guests
                            when {
                                guestsError != null && list == null -> InfoBanner(
                                    icon = Icons.Default.CloudOff,
                                    text = guestsError ?: "",
                                    actionLabel = "Retry",
                                    onAction = { loadGuests(goingCount) }
                                )
                                list == null -> CircularProgressIndicator(color = outline, modifier = Modifier.size(24.dp))
                                list.isEmpty() -> Text(
                                    text = when {
                                        isHost && needsApproval -> "No one approved yet. Requests show up here and in your inbox."
                                        isHost -> "No one has RSVP'd yet. Share your meetup to get people coming!"
                                        needsApproval -> "No one yet. Ask to join to be the first!"
                                        else -> "No one yet. RSVP to be the first!"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> list.take(GUEST_PREVIEW).forEach { GuestRow(it, isMe = it._id == myId, onRemove = removeAction(it)) }
                            }
                        }
                    }
                }
            }

            // Comments header + input
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "COMMUNITY BUZZ (${comments.size})",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Black
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextField(
                                value = commentInput,
                                onValueChange = { commentInput = it.take(FirebaseRepository.MAX_COMMENT_LENGTH) },
                                placeholder = { Text("Drop a note for the room...", style = MaterialTheme.typography.bodyMedium) },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    disabledContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier.weight(1f),
                                maxLines = 4
                            )
                            Surface(
                                color = if (commentInput.isNotBlank() && !sendingComment) BauhausBlack else MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(2.dp),
                                border = BorderStroke(1.5.dp, outline),
                                modifier = Modifier.clickable(enabled = commentInput.isNotBlank() && !sendingComment) { sendComment() }
                            ) {
                                Text(
                                    "SEND",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (commentInput.isNotBlank() && !sendingComment) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Black,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            when {
                commentsLoading && comments.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = outline, modifier = Modifier.size(28.dp))
                    }
                }
                commentsError != null && comments.isEmpty() -> item {
                    InfoBanner(
                        icon = Icons.Default.CloudOff,
                        text = commentsError ?: "",
                        actionLabel = "Retry",
                        onAction = { commentsListenKey++ },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
                comments.isEmpty() -> item {
                    Text(
                        text = "No comments yet. Be the first to start the hype!",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            items(comments, key = { it._id }) { comment ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(end = 3.dp, bottom = 3.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(3.dp, outline, 2.dp)
                    ) {
                        val mine = comment.user?._id == myId
                        Row(modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Avatar(name = comment.user?.name ?: "", size = 30.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = (if (mine) "${comment.user?.name ?: "You"} (you)" else comment.user?.name ?: "Meeter").uppercase(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Black
                                    )
                                    Text(
                                        text = when {
                                            comment.pending -> "Sending…"
                                            comment.edited -> "${comment.createdAt ?: ""} · edited"
                                            else -> comment.createdAt ?: ""
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(comment.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                            val author = comment.user
                            if (!comment.pending && (mine || isHost || !author?._id.isNullOrBlank())) {
                                var menuOpen by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Comment options", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
                                    }
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                        if (mine) DropdownMenuItem(
                                            text = { Text("Edit") },
                                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                            onClick = { menuOpen = false; editingComment = comment }
                                        )
                                        if (mine || isHost) DropdownMenuItem(
                                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                            leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                            onClick = { menuOpen = false; deletingComment = comment }
                                        )
                                        if (!mine && author != null && author._id.isNotBlank()) {
                                            DropdownMenuItem(
                                                text = { Text("Report comment") },
                                                leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null) },
                                                onClick = {
                                                    menuOpen = false
                                                    reportTarget = ReportTarget(
                                                        kind = "comment",
                                                        eventId = event._id,
                                                        userId = author._id,
                                                        userName = author.name,
                                                        content = comment.text,
                                                        commentId = comment._id,
                                                    )
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Block ${author.name}", color = MaterialTheme.colorScheme.error) },
                                                leadingIcon = { Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                onClick = { menuOpen = false; blockTarget = author }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private const val GUEST_PREVIEW = 5

/** A guest; [onRemove] (host only) adds a remove button. */
@Composable
private fun GuestRow(guest: UserData, isMe: Boolean, onRemove: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Avatar(name = guest.name, size = 30.dp)
        Text(
            text = if (isMe) "${guest.name} (you)" else guest.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = if (isMe) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.PersonRemove, contentDescription = "Remove ${guest.name}", tint = BauhausRed, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** A pending "Ask to join" request with Approve / Decline (host only). */
@Composable
private fun RequestRow(req: JoinRequest, busy: Boolean, enabled: Boolean, onApprove: () -> Unit, onDecline: () -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Avatar(name = req.name, size = 30.dp)
        Column(modifier = Modifier.weight(1f)) {
            Text(req.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(
                "Asked ${DateUtils.relative(req.requestedAtMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (busy) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = outline, modifier = Modifier.size(20.dp))
        } else {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(1.5.dp, outline),
                modifier = Modifier.size(36.dp).clickable(enabled = enabled, onClick = onDecline)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, contentDescription = "Decline ${req.name}", tint = BauhausRed, modifier = Modifier.size(18.dp))
                }
            }
            Surface(
                color = BauhausBlue,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(1.5.dp, outline),
                modifier = Modifier.height(36.dp).clickable(enabled = enabled, onClick = onApprove)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("APPROVE", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Black)
                }
            }
        }
    }
}

@Composable
private fun HeroPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(
        color = BauhausBlack,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(1.dp, Color.White)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
            Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun InfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    val outline = MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(end = 3.dp, bottom = 3.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .fillMaxWidth()
                .bauhausShadow(3.dp, outline, 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(iconBg, RoundedCornerShape(2.dp))
                        .border(2.dp, outline, RoundedCornerShape(2.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title.uppercase(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                trailing?.invoke()
            }
        }
    }
}

private fun shareEvent(context: Context, event: Event) {
    val mapsLink = "https://www.google.com/maps/search/?api=1&query=${event.latitude},${event.longitude}"
    val text = buildString {
        append(event.title)
        append(" — ").append(eventWhen(event))
        if (event.requiresApproval) {
            // Never share the private spot of an "Ask to join" meetup, even from the host's phone.
            append("\nAsk to join on NearMeet: the host shares the place once you're approved.")
        } else {
            event.venue_name?.let { append(" at ").append(it) }
            append("\n").append(mapsLink)
        }
        append("\n\nFound on NearMeet")
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, event.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "Share meetup")) }
}

private fun addToCalendar(context: Context, event: Event) {
    val start = event.startDate?.time ?: return
    val end = start + 2 * 60 * 60 * 1000L // 2h default duration
    val location = listOfNotNull(event.venue_name, event.address).joinToString(", ")
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, event.title)
        putExtra(CalendarContract.Events.DESCRIPTION, event.description)
        if (location.isNotBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location)
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
    }
    runCatching { context.startActivity(intent) }
}

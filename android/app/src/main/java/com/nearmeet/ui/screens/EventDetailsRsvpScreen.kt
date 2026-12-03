package com.nearmeet.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Comment
import com.nearmeet.models.Event
import com.nearmeet.models.UserData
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
    modifier: Modifier = Modifier
) {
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
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val myId = FirebaseRepository.currentUserId
    val isHost = event.created_by?._id == myId
    val ended = event.hasEnded()
    val capacity = live.capacity
    val full = capacity != null && goingCount >= capacity
    val goingLabel = if (capacity != null) "$goingCount / $capacity going" else "$goingCount going"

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

    LaunchedEffect(event._id) {
        // The event passed in may be a stale list copy; fetch current counts and photo version.
        launch {
            val fresh = runCatching { FirebaseRepository.getEvent(event._id) }.getOrNull()
            if (fresh != null) {
                live = fresh.copy(distance_m = event.distance_m)
                goingCount = fresh.attendees_count
            }
            loadGuests(goingCount)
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
            title = { Text("Edit comment") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(FirebaseRepository.MAX_COMMENT_LENGTH) },
                    maxLines = 6,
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
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingComment = null }) { Text("Cancel") } }
        )
    }

    deletingComment?.let { target ->
        val mine = target.user?._id == myId
        AlertDialog(
            onDismissRequest = { deletingComment = null },
            title = { Text("Delete comment?") },
            text = { Text(if (mine) "Your comment will be removed for everyone." else "You're the host: this removes ${target.user?.name ?: "their"}'s comment for everyone.") },
            confirmButton = {
                TextButton(onClick = {
                    deletingComment = null
                    runCommentAction("Couldn't delete the comment.") {
                        FirebaseRepository.deleteComment(event._id, target._id)
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deletingComment = null }) { Text("Cancel") } }
        )
    }

    if (showAllGuests) {
        AlertDialog(
            onDismissRequest = { showAllGuests = false },
            title = { Text("Who's going (${guests?.size ?: goingCount})") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 420.dp)) {
                    items(guests.orEmpty(), key = { it._id }) { GuestRow(it, isMe = it._id == myId) }
                }
            },
            confirmButton = { TextButton(onClick = { showAllGuests = false }) { Text("Close") } }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete this meetup?") },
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
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 2.dp
            ) {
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                        Text(
                            text = if (isHost) "Your Meetup" else "Event Details",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Row {
                        if (isHost) {
                            IconButton(onClick = { onEdit(live) }, enabled = !deleting) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit meetup")
                            }
                            IconButton(onClick = { showDeleteDialog = true }, enabled = !deleting) {
                                if (deleting) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                else Icon(Icons.Default.DeleteOutline, contentDescription = "Delete meetup", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        IconButton(onClick = { shareEvent(context, event) }) {
                            Icon(Icons.Default.Share, contentDescription = "Share")
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 12.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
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
                            text = if (goingCount == 0 && capacity == null) "Be the first to go" else goingLabel,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = listOfNotNull(
                                when {
                                    capacity == null || ended -> null
                                    full -> "Full"
                                    capacity - goingCount == 1 -> "1 spot left"
                                    else -> "${capacity - goingCount} spots left"
                                },
                                if (isHost) "You're the host" else "Hosted by ${event.created_by?.name ?: "a NearMeet member"}"
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (full && !ended) CoralSunset else OutlineLight
                        )
                    }

                    // Hosts don't RSVP to their own meetup: they get a shortcut to edit it instead.
                    // (If a host is still on the guest list from before this fix, let them leave it.)
                    if (isHost && !isRsvped) {
                        OutlinedButton(
                            onClick = { onEdit(live) },
                            enabled = !deleting && !ended,
                            shape = RoundedCornerShape(9999.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (ended) "Event ended" else "Edit meetup", fontWeight = FontWeight.Bold)
                        }
                    } else Button(
                        onClick = { toggleRsvp() },
                        // Full: people already going can still cancel, nobody new can join.
                        enabled = rsvpKnown && !rsvpInFlight && !ended && (isRsvped || !full),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRsvped) CoralSunset else ElectricIndigo
                        ),
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier.height(48.dp)
                    ) {
                        when {
                            rsvpInFlight || !rsvpKnown -> CircularProgressIndicator(
                                color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp)
                            )
                            ended -> Text("Event ended", fontWeight = FontWeight.Bold)
                            full && !isRsvped -> Text("Full", fontWeight = FontWeight.Bold)
                            isRsvped -> {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("You're Going", style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            else -> Text("RSVP Now", style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.Bold)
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
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                ) {
                    val hasPhoto = EventCoverImage(event = live, modifier = Modifier.fillMaxSize())
                    // Darken the bottom of real photos so the badges stay readable; not needed on the plain watermark.
                    if (hasPhoto) Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
                    )

                    Surface(
                        color = Color.Black.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val live = event.isLive()
                            if (live) PulsingDot(color = CoralSunset)
                            Text(
                                text = when {
                                    live -> "HAPPENING NOW"
                                    ended -> "ENDED"
                                    else -> "UPCOMING"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (live) CoralSunset else Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (live.hype_index > 0) HypeBadge(text = "${live.hype_index} hype", badgeType = "Hyped")
                        event.distance_m?.let { meters ->
                            HeroPill(icon = Icons.Default.Place, text = DistanceUtils.format(meters))
                        }
                        Surface(color = AmberGoldContainer, shape = RoundedCornerShape(9999.dp)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Group, contentDescription = null, tint = AmberGoldDark, modifier = Modifier.size(12.dp))
                                Text(if (full) "Full · $goingLabel" else goingLabel, style = MaterialTheme.typography.labelSmall, color = AmberGoldDark, fontWeight = FontWeight.Bold)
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
                        text = event.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Date
            item {
                val start = event.startDate
                InfoCard(
                    icon = Icons.Default.CalendarToday,
                    title = eventWhen(event),
                    subtitle = start?.let { "${DateUtils.fullDate(it)} · ${DateUtils.time(it)}" } ?: "Time to be announced",
                    trailing = if (start != null && !ended) {
                        {
                            IconButton(onClick = { addToCalendar(context, event) }) {
                                Icon(Icons.Default.EditCalendar, contentDescription = "Add to calendar", tint = ElectricIndigo)
                            }
                        }
                    } else null
                )
            }

            // Location
            item {
                InfoCard(
                    icon = Icons.Default.LocationOn,
                    title = event.venue_name ?: "Meetup spot",
                    subtitle = listOfNotNull(event.address, event.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · ")
                        .ifBlank { "See map for directions" },
                    trailing = {
                        TextButton(onClick = { openWalkingDirections(context, event) }) {
                            Icon(Icons.Default.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Directions")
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
                        .height(170.dp)
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    EventMap(
                        events = listOf(event),
                        userLocation = null,
                        selectedId = event._id,
                        interactive = false,
                        modifier = Modifier.fillMaxSize()
                    )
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
                    Text("About This Meetup", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    Text(
                        text = event.description.ifBlank { "The host hasn't added a description yet." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Who's going (names only; the host sees this to plan, guests see who else is coming)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(if (capacity != null) "Who's Going ($goingCount/$capacity)" else "Who's Going ($goingCount)", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        if ((guests?.size ?: 0) > GUEST_PREVIEW) {
                            TextButton(onClick = { showAllGuests = true }) { Text("See all") }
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
                        list == null -> CircularProgressIndicator(color = ElectricIndigo, modifier = Modifier.size(24.dp))
                        list.isEmpty() -> Text(
                            text = if (isHost) "No one has RSVP'd yet. Share your meetup to get people coming!"
                                   else "No one yet. RSVP to be the first!",
                            style = MaterialTheme.typography.bodySmall,
                            color = OutlineLight
                        )
                        else -> list.take(GUEST_PREVIEW).forEach { GuestRow(it, isMe = it._id == myId) }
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
                        text = "Community Buzz (${comments.size})",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextField(
                                value = commentInput,
                                onValueChange = { commentInput = it.take(FirebaseRepository.MAX_COMMENT_LENGTH) },
                                placeholder = { Text("Add to the discussion...", style = MaterialTheme.typography.bodyMedium) },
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
                            IconButton(onClick = { sendComment() }, enabled = commentInput.isNotBlank() && !sendingComment) {
                                Icon(Icons.Default.Send, contentDescription = "Send", tint = ElectricIndigo)
                            }
                        }
                    }
                }
            }

            when {
                commentsLoading && comments.isEmpty() -> item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = ElectricIndigo, modifier = Modifier.size(28.dp))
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
                        color = OutlineLight,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            items(comments, key = { it._id }) { comment ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    val mine = comment.user?._id == myId
                    Row(modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Avatar(name = comment.user?.name ?: "", size = 30.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = if (mine) "${comment.user?.name ?: "You"} (you)" else comment.user?.name ?: "Meeter",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricIndigoDark,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when {
                                        comment.pending -> "Sending…"
                                        comment.edited -> "${comment.createdAt ?: ""} · edited"
                                        else -> comment.createdAt ?: ""
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OutlineLight
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(comment.text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        // Authors can edit/delete their own comment; the host can remove any comment.
                        if (mine || isHost) {
                            var menuOpen by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Comment options", tint = OutlineLight, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (mine) DropdownMenuItem(
                                        text = { Text("Edit") },
                                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                        onClick = { menuOpen = false; editingComment = comment }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                        leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                        onClick = { menuOpen = false; deletingComment = comment }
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

private const val GUEST_PREVIEW = 5

@Composable
private fun GuestRow(guest: UserData, isMe: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Avatar(name = guest.name, size = 30.dp)
        Text(
            text = if (isMe) "${guest.name} (you)" else guest.name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun HeroPill(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(color = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(9999.dp)) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun InfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ElectricIndigo.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            trailing?.invoke()
        }
    }
}

private fun shareEvent(context: Context, event: Event) {
    val mapsLink = "https://www.google.com/maps/search/?api=1&query=${event.latitude},${event.longitude}"
    val text = buildString {
        append(event.title)
        append(" — ").append(eventWhen(event))
        event.venue_name?.let { append(" at ").append(it) }
        append("\n").append(mapsLink)
        append("\n\nFound on NearMeet")
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, event.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(send, "Share meetup")) }
}

private fun addToCalendar(context: Context, event: Event) {
    val start = event.startDate?.time ?: return
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
        putExtra(CalendarContract.Events.TITLE, event.title)
        putExtra(CalendarContract.Events.DESCRIPTION, event.description)
        putExtra(CalendarContract.Events.EVENT_LOCATION, listOfNotNull(event.venue_name, event.address).joinToString(", "))
        putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + Event.DURATION_MS)
    }
    runCatching { context.startActivity(intent) }
}

package com.nearmeet.ui.screens

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nearmeet.firebase.FirebaseRepository
import com.nearmeet.models.Categories
import com.nearmeet.models.EventCreateRequest
import com.nearmeet.ui.components.Avatar
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.nearmeet.models.Event
import com.nearmeet.ui.components.EventCoverImage
import com.nearmeet.ui.components.ImageBytesPreview
import com.nearmeet.ui.components.InfoBanner
import com.nearmeet.ui.components.LocationPickerMap
import com.nearmeet.util.ImageUtils
import com.nearmeet.network.AiClient
import com.nearmeet.ui.components.PickerField
import com.nearmeet.util.LocationHelper
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nearmeet.ui.components.PulsingDot
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.ErrorUtils
import com.nearmeet.util.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

private const val MODE_INSTANT = "instant"
private const val MODE_PLANNED = "planned"
private const val TITLE_MIN = 3
private const val TITLE_MAX = 80
private const val DESC_MIN = 10
private const val DESC_MAX = 2000
private const val MAX_CATEGORIES = 2
private const val MAX_CAPACITY = 1000 // mirrored in firestore.rules
private val INSTANT_OPTIONS = listOf(30, 60, 120, 180) // minutes from now

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CreateMeetupScreen(
    userLocation: LatLng?,
    locationName: String,
    onEnableLocation: () -> Unit,
    onMeetupCreated: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** When set, the screen edits this meetup instead of creating a new one. */
    existing: Event? = null,
    onMeetupUpdated: (Event) -> Unit = {},
) {
    val context = LocalContext.current
    val isEdit = existing != null
    val existingStart = existing?.startDate?.time
    var meetupMode by rememberSaveable { mutableStateOf(if (isEdit) MODE_PLANNED else MODE_INSTANT) }
    var title by rememberSaveable { mutableStateOf(existing?.title ?: "") }
    var description by rememberSaveable { mutableStateOf(existing?.description ?: "") }
    var selectedCategories by rememberSaveable { mutableStateOf(Categories.labelsFor(existing?.tags).take(MAX_CATEGORIES)) }
    var venueName by rememberSaveable { mutableStateOf(existing?.venue_name ?: "") }
    var maxGuests by rememberSaveable { mutableStateOf(existing?.capacity?.toString() ?: "") }
    val alreadyGoing = existing?.attendees_count ?: 0
    val capacity: Int? = maxGuests.toIntOrNull()?.takeIf { it > 0 }
    val capacityError: String? = when {
        maxGuests.isNotEmpty() && maxGuests.toIntOrNull() == 0 -> "Must be at least 1, or leave empty for no limit."
        (maxGuests.toIntOrNull() ?: 0) > MAX_CAPACITY -> "At most $MAX_CAPACITY guests."
        capacity != null && capacity < alreadyGoing -> "$alreadyGoing people are already going: the limit can't be lower."
        else -> null
    }
    var instantMinutes by rememberSaveable { mutableStateOf(60) }
    // DatePicker works in UTC midnights; the hour/minute are local wall-clock time.
    var plannedDateUtc by rememberSaveable { mutableStateOf(existingStart?.let(::localDayAsUtcMidnight)) }
    var plannedHour by rememberSaveable { mutableStateOf(existingStart?.let { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.HOUR_OF_DAY) }) }
    var plannedMinute by rememberSaveable { mutableStateOf(existingStart?.let { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.MINUTE) } ?: 0) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showMapPicker by remember { mutableStateOf(false) }
    // Spot chosen on the map; when unset, the meetup is pinned at the host's current location.
    var pickedLat by rememberSaveable { mutableStateOf(existing?.latitude) }
    var pickedLng by rememberSaveable { mutableStateOf(existing?.longitude) }
    var pickedName by rememberSaveable { mutableStateOf(existing?.address) }
    // Cover photo: newly picked bytes (already compressed), or a request to drop the existing one.
    var newImage by remember { mutableStateOf<ByteArray?>(null) }
    var removeExistingImage by rememberSaveable { mutableStateOf(false) }
    var processingImage by remember { mutableStateOf(false) }
    val pickedSpot = if (pickedLat != null && pickedLng != null) LatLng(pickedLat!!, pickedLng!!) else null
    val meetupSpot = pickedSpot ?: userLocation
    var submitted by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Android's photo picker: no storage permission needed.
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            processingImage = true
            try {
                newImage = ImageUtils.compressForUpload(context, uri)
                removeExistingImage = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarHostState.showSnackbar("Couldn't use that photo. Try a different one.")
            } finally {
                processingImage = false
            }
        }
    }

    val startMillis: Long? = when (meetupMode) {
        MODE_INSTANT -> roundUpToFiveMinutes(System.currentTimeMillis() + instantMinutes * 60_000L)
        else -> plannedDateUtc?.let { day -> plannedHour?.let { h -> combineLocal(day, h, plannedMinute) } }
    }

    val titleError = when {
        !submitted -> null
        title.trim().length < TITLE_MIN -> "Give it a title (at least $TITLE_MIN characters)"
        else -> null
    }
    val descriptionError = when {
        !submitted -> null
        description.trim().length < DESC_MIN -> "Tell people a bit more (at least $DESC_MIN characters)"
        else -> null
    }
    val timeError = when {
        !submitted || meetupMode == MODE_INSTANT -> null
        plannedDateUtc == null -> "Pick a date"
        plannedHour == null -> "Pick a start time"
        startMillis != null && startMillis < System.currentTimeMillis() + 5 * 60_000L -> "Pick a time in the future"
        else -> null
    }

    var aiWriting by remember { mutableStateOf(false) }

    /** Drafts (or polishes) the description with Claude, and suggests categories if none are picked. */
    fun writeWithAi() {
        if (title.trim().length < TITLE_MIN) {
            // Just a hint: don't switch on form validation (it would flag the empty description).
            coroutineScope.launch { snackbarHostState.showSnackbar("Add a title first, then AI can write the rest.") }
            return
        }
        coroutineScope.launch {
            aiWriting = true
            try {
                val place = venueName.trim().ifBlank { null }
                    ?: (if (pickedSpot != null) pickedName else locationName)
                        ?.takeIf { it.isNotBlank() && !it.startsWith("Locating") && !it.startsWith("Location") && it != "Updating…" }
                val draft = AiClient.describe(
                    title = title.trim(),
                    whenText = startMillis?.let { DateUtils.friendly(Date(it)) },
                    place = place,
                    categories = selectedCategories,
                    notes = description.takeIf { it.isNotBlank() },
                )
                description = draft.description.take(DESC_MAX)
                if (selectedCategories.isEmpty()) {
                    selectedCategories = draft.categories.filter { it in Categories.all }.take(MAX_CATEGORIES)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(ErrorUtils.fromException(e))
            } finally {
                aiWriting = false
            }
        }
    }

    fun publish() {
        submitted = true
        val loc = meetupSpot
        val start = startMillis
        val valid = title.trim().length >= TITLE_MIN && description.trim().length >= DESC_MIN &&
            start != null && start >= System.currentTimeMillis() + (if (meetupMode == MODE_INSTANT) 0 else 5 * 60_000L) &&
            capacityError == null
        if (!valid || loc == null || start == null) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(if (loc == null) "Choose a spot on the map (or turn on location)." else "Please fix the highlighted fields.")
            }
            return
        }
        val request = EventCreateRequest(
            title = title,
            description = description,
            latitude = loc.latitude,
            longitude = loc.longitude,
            startMillis = start,
            tags = selectedCategories.map(Categories::tagFor),
            venue_name = venueName.trim().ifBlank { null },
            capacity = capacity,
            address = (if (pickedSpot != null) pickedName else locationName)
                ?.takeIf { it.isNotBlank() && !it.startsWith("Locating") && !it.startsWith("Location") },
        )
        coroutineScope.launch {
            isPublishing = true
            try {
                if (existing == null) {
                    val result = FirebaseRepository.createEvent(request, newImage)
                    if (!result.photoSaved) snackbarHostState.showSnackbar("Meetup published, but the photo couldn't be uploaded.")
                    // A Toast, because this screen closes right away.
                    if (result.queued) Toast.makeText(context, "You're offline. Your meetup is saved and will go live when you reconnect.", Toast.LENGTH_LONG).show()
                    onMeetupCreated()
                } else {
                    val queued = FirebaseRepository.updateEvent(existing._id, request)
                    if (queued) Toast.makeText(context, "You're offline. Your changes are saved and will sync when you reconnect.", Toast.LENGTH_LONG).show()
                    val photoError = runCatching {
                        when {
                            newImage != null -> FirebaseRepository.setEventImage(existing._id, newImage!!, waitForServer = !queued)
                            removeExistingImage && existing.hasImage -> FirebaseRepository.removeEventImage(existing._id)
                        }
                    }.exceptionOrNull()
                    if (photoError != null) snackbarHostState.showSnackbar("Changes saved, but the photo couldn't be updated.")
                    onMeetupUpdated(FirebaseRepository.getEvent(existing._id, userLocation))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val action = if (isEdit) "save your changes" else "publish your meetup"
                snackbarHostState.showSnackbar("Couldn't $action. ${ErrorUtils.fromException(e)}")
            } finally {
                isPublishing = false
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(onClick = onBack, enabled = !isPublishing) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                        }
                        Text(
                            text = if (isEdit) "Edit Meetup" else "Create Meetup",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Avatar(name = FirebaseRepository.currentUserName, size = 34.dp)
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(16.dp)
                ) {
                    Button(
                        onClick = { publish() },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                        shape = RoundedCornerShape(9999.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        enabled = !isPublishing && !processingImage && meetupSpot != null
                    ) {
                        if (isPublishing) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        } else {
                            Text(
                                if (isEdit) "Save Changes" else "Publish Meetup",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PulsingDot(color = ElectricIndigo)
                Text(if (isEdit) "EDITING" else "NEW MEETUP", style = MaterialTheme.typography.labelSmall, color = OutlineLight, fontWeight = FontWeight.Bold)
            }

            // Cover photo
            val showExistingImage = existing?.hasImage == true && !removeExistingImage && newImage == null
            val hasAnyImage = newImage != null || showExistingImage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable(enabled = !processingImage) {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    newImage != null -> ImageBytesPreview(newImage!!, Modifier.fillMaxSize())
                    showExistingImage -> EventCoverImage(existing!!, Modifier.fillMaxSize())
                }
                if (processingImage) {
                    CircularProgressIndicator(color = ElectricIndigo)
                } else if (!hasAnyImage) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(36.dp))
                        Text("Add a cover photo (optional)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text("Meetups with a photo get noticed more", style = MaterialTheme.typography.bodySmall, color = OutlineLight)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PhotoAction(Icons.Default.Edit, "Change photo") {
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        PhotoAction(Icons.Default.Delete, "Remove photo") {
                            newImage = null
                            removeExistingImage = true
                        }
                    }
                }
            }

            if (meetupSpot == null) {
                InfoBanner(
                    icon = Icons.Default.LocationOff,
                    text = "Your location is off. Turn it on, or choose the spot on the map below.",
                    actionLabel = "Enable",
                    onAction = onEnableLocation
                )
            }

            // Mode
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeCard(
                    selected = meetupMode == MODE_INSTANT,
                    icon = Icons.Default.Bolt,
                    title = "Instant Meetup",
                    subtitle = "Starts within the next 3 hours.",
                    onClick = { meetupMode = MODE_INSTANT },
                    modifier = Modifier.weight(1f)
                )
                ModeCard(
                    selected = meetupMode == MODE_PLANNED,
                    icon = Icons.Default.CalendarToday,
                    title = "Planned Event",
                    subtitle = "Pick a future date and time.",
                    onClick = { meetupMode = MODE_PLANNED },
                    modifier = Modifier.weight(1f)
                )
            }

            // When
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("When")
                if (meetupMode == MODE_INSTANT) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        INSTANT_OPTIONS.forEach { mins ->
                            SelectChip(
                                label = if (mins < 60) "In $mins min" else "In ${mins / 60} h",
                                selected = instantMinutes == mins,
                                onClick = { instantMinutes = mins }
                            )
                        }
                    }
                    startMillis?.let {
                        Text("Starts ${DateUtils.friendly(Date(it))}", style = MaterialTheme.typography.bodySmall, color = OutlineLight)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        PickerField(
                            label = "Date",
                            value = plannedDateUtc?.let { utcDayToLocalLabel(it) },
                            placeholder = "Choose date",
                            icon = Icons.Default.CalendarToday,
                            onClick = { showDatePicker = true },
                            modifier = Modifier.weight(1f)
                        )
                        PickerField(
                            label = "Start time",
                            value = plannedHour?.let { h -> DateUtils.time(Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, plannedMinute) }.time) },
                            placeholder = "Choose time",
                            icon = Icons.Default.Schedule,
                            onClick = { showTimePicker = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (timeError != null) ErrorText(timeError)
                }
            }

            // Title
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("What's happening?")
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(TITLE_MAX) },
                    placeholder = { Text("e.g. Sunset board games in the park") },
                    isError = titleError != null,
                    supportingText = { Text(titleError ?: "${title.length}/$TITLE_MAX") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // Description
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("Description")
                    TextButton(
                        onClick = { writeWithAi() },
                        enabled = !aiWriting && !isPublishing
                    ) {
                        if (aiWriting) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Writing…", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (description.isBlank()) "Write with AI" else "Improve with AI", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(DESC_MAX) },
                    placeholder = { Text("Describe the vibe, details, what to bring...") },
                    isError = descriptionError != null,
                    supportingText = descriptionError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    shape = RoundedCornerShape(14.dp),
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Categories
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionLabel("Category & Vibe")
                    Text("Pick up to $MAX_CATEGORIES", style = MaterialTheme.typography.bodySmall, color = OutlineLight)
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Categories.all.forEach { cat ->
                        val isSelected = cat in selectedCategories
                        SelectChip(
                            label = cat,
                            selected = isSelected,
                            enabled = isSelected || selectedCategories.size < MAX_CATEGORIES,
                            onClick = {
                                selectedCategories = if (isSelected) selectedCategories - cat else selectedCategories + cat
                            }
                        )
                    }
                }
            }

            // Where
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("Where")
                PickerField(
                    label = if (pickedSpot != null) "Pinned on the map" else "Pinned at your location",
                    value = when {
                        pickedSpot != null -> pickedName ?: "Chosen spot"
                        userLocation != null -> locationName
                        else -> null
                    },
                    placeholder = "Choose on the map",
                    icon = Icons.Default.Map,
                    onClick = { showMapPicker = true },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Tap to move the pin to the exact meetup spot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OutlineLight
                )
            }

            // Venue
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("Venue name (optional)")
                OutlinedTextField(
                    value = venueName,
                    onValueChange = { venueName = it.take(80) },
                    placeholder = { Text("e.g. Central Library steps") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, tint = CoralSunset) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // Guest limit
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("Max guests (optional)")
                OutlinedTextField(
                    value = maxGuests,
                    onValueChange = { input -> maxGuests = input.filter(Char::isDigit).take(4) },
                    placeholder = { Text("No limit") },
                    leadingIcon = { Icon(Icons.Default.Group, contentDescription = null, tint = ElectricIndigo) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = capacityError != null,
                    supportingText = {
                        Text(
                            capacityError
                                ?: if (alreadyGoing > 0) "$alreadyGoing already going. Leave empty for no limit."
                                   else "Leave empty for no limit."
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }
    }

    if (showMapPicker) {
        MapPickerDialog(
            initial = pickedSpot,
            userLocation = userLocation,
            onDismiss = { showMapPicker = false },
            onConfirm = { spot, name ->
                pickedLat = spot.latitude
                pickedLng = spot.longitude
                pickedName = name
                showMapPicker = false
            },
            onUseMyLocation = if (userLocation != null) {
                {
                    pickedLat = null
                    pickedLng = null
                    pickedName = null
                    showMapPicker = false
                }
            } else null
        )
    }

    if (showDatePicker) {
        val todayUtc = remember { todayAsUtcMidnight() }
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = plannedDateUtc ?: todayUtc,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    plannedDateUtc = dateState.selectedDateMillis
                    showDatePicker = false
                    if (plannedHour == null) showTimePicker = true
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val timeState = rememberTimePickerState(
            initialHour = plannedHour ?: 19,
            initialMinute = plannedMinute,
            is24Hour = DateFormat.is24HourFormat(context)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Start time") },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    plannedHour = timeState.hour
                    plannedMinute = timeState.minute
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } }
        )
    }
}

/** Full-screen map: drag until the centre pin sits on the meetup spot, then confirm. */
@Composable
private fun MapPickerDialog(
    initial: LatLng?,
    userLocation: LatLng?,
    onDismiss: () -> Unit,
    onConfirm: (LatLng, String?) -> Unit,
    onUseMyLocation: (() -> Unit)?,
) {
    val context = LocalContext.current
    var center by remember { mutableStateOf(initial ?: userLocation) }
    var centerName by remember { mutableStateOf<String?>(null) }

    // Reverse-geocode the spot once the map settles (Android's on-device Geocoder: free, no key).
    LaunchedEffect(center) {
        val c = center ?: return@LaunchedEffect
        centerName = null
        kotlinx.coroutines.delay(350)
        centerName = LocationHelper.getAddressName(context, c.latitude, c.longitude).takeIf { it != "Nearby" }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                LocationPickerMap(
                    initial = initial,
                    userLocation = userLocation,
                    onCenterChanged = { center = it },
                    attributionTopInset = 110.dp,
                    modifier = Modifier.fillMaxSize()
                )

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cancel") }
                        Column {
                            Text("Choose meetup spot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Drag the map to move the pin", style = MaterialTheme.typography.bodySmall, color = OutlineLight)
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                ) {
                    Column(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = centerName ?: center?.let { "%.5f, %.5f".format(it.latitude, it.longitude) } ?: "Move the map to a spot",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Button(
                            onClick = { center?.let { onConfirm(it, centerName) } },
                            enabled = center != null,
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                            shape = RoundedCornerShape(9999.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text("Use this spot", fontWeight = FontWeight.Bold)
                        }
                        if (onUseMyLocation != null) {
                            TextButton(onClick = onUseMyLocation, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Use my current location instead")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(color = Color.Black.copy(alpha = 0.6f), shape = CircleShape, modifier = Modifier.size(40.dp).clickable(onClick = onClick)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun ModeCard(
    selected: Boolean,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) ElectricIndigo else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White.copy(alpha = 0.2f) else SurfaceContainerHighLight),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = if (selected) Color.White else OnSurfaceLight, modifier = Modifier.size(18.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    Surface(
        color = when {
            selected -> ElectricIndigo
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.6f else 0.3f)
        },
        shape = RoundedCornerShape(9999.dp),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                selected -> Color.White
                enabled -> MaterialTheme.colorScheme.onSurface
                else -> OutlineLight
            },
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
}

@Composable
private fun ErrorText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 4.dp))
}

private fun roundUpToFiveMinutes(millis: Long): Long {
    val step = 5 * 60_000L
    return ((millis + step - 1) / step) * step
}

/** Today's local calendar date, expressed the way DatePicker stores dates (UTC midnight). */
private fun todayAsUtcMidnight(): Long {
    val local = Calendar.getInstance()
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** The local calendar day of [millis], expressed the way DatePicker stores dates (UTC midnight). */
private fun localDayAsUtcMidnight(millis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = millis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Combines a DatePicker day (UTC midnight) with a local wall-clock time. */
private fun combineLocal(utcDay: Long, hour: Int, minute: Int): Long {
    val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcDay }
    return Calendar.getInstance().apply {
        clear()
        set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH), hour, minute)
    }.timeInMillis
}

private fun utcDayToLocalLabel(utcDay: Long): String = DateUtils.fullDate(Date(combineLocal(utcDay, 12, 0)))

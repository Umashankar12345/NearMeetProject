package com.nearmeet.ui.screens

import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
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
import com.nearmeet.ui.components.bauhausShadow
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
    var requiresApproval by rememberSaveable { mutableStateOf(existing?.requiresApproval ?: false) }
    val alreadyGoing = existing?.attendees_count ?: 0
    val capacity: Int? = maxGuests.toIntOrNull()?.takeIf { it > 0 }
    val capacityError: String? = when {
        maxGuests.isNotEmpty() && maxGuests.toIntOrNull() == 0 -> "Must be at least 1, or leave empty for no limit."
        (maxGuests.toIntOrNull() ?: 0) > MAX_CAPACITY -> "At most $MAX_CAPACITY guests."
        capacity != null && capacity < alreadyGoing -> "$alreadyGoing people are already going: the limit can't be lower."
        else -> null
    }
    var instantMinutes by rememberSaveable { mutableStateOf(60) }
    var plannedDateUtc by rememberSaveable { mutableStateOf(existingStart?.let(::localDayAsUtcMidnight)) }
    var plannedHour by rememberSaveable { mutableStateOf(existingStart?.let { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.HOUR_OF_DAY) }) }
    var plannedMinute by rememberSaveable { mutableStateOf(existingStart?.let { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.MINUTE) } ?: 0) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showMapPicker by remember { mutableStateOf(false) }
    var pickedLat by rememberSaveable { mutableStateOf(existing?.latitude) }
    var pickedLng by rememberSaveable { mutableStateOf(existing?.longitude) }
    var pickedName by rememberSaveable { mutableStateOf(existing?.address) }
    var newImage by remember { mutableStateOf<ByteArray?>(null) }
    var removeExistingImage by rememberSaveable { mutableStateOf(false) }
    var processingImage by remember { mutableStateOf(false) }
    val pickedSpot = if (pickedLat != null && pickedLng != null) LatLng(pickedLat!!, pickedLng!!) else null
    val meetupSpot = pickedSpot ?: userLocation
    var submitted by remember { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val outline = MaterialTheme.colorScheme.outline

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

    fun writeWithAi() {
        if (title.trim().length < TITLE_MIN) {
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
            requiresApproval = requiresApproval,
            address = (if (pickedSpot != null) pickedName else locationName)
                ?.takeIf { it.isNotBlank() && !it.startsWith("Locating") && !it.startsWith("Location") },
        )
        coroutineScope.launch {
            isPublishing = true
            try {
                if (existing == null) {
                    val result = FirebaseRepository.createEvent(request, newImage)
                    if (!result.photoSaved) snackbarHostState.showSnackbar("Meetup published, but the photo couldn't be uploaded.")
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(2.dp, outline),
                            modifier = Modifier.size(40.dp).clickable(enabled = !isPublishing, onClick = onBack)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back", modifier = Modifier.size(20.dp))
                            }
                        }
                        Text(
                            text = if (isEdit) "EDIT MEETUP" else "CREATE MEETUP",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Black
                        )
                    }
                    Avatar(name = FirebaseRepository.currentUserName, size = 36.dp)
                }
                HorizontalDivider(thickness = 2.dp, color = outline)
            }
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                HorizontalDivider(thickness = 2.dp, color = outline)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(16.dp)
                        .padding(end = 4.dp, bottom = 4.dp)
                ) {
                    Button(
                        onClick = { publish() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BauhausYellow,
                            contentColor = BauhausBlack
                        ),
                        border = BorderStroke(2.dp, outline),
                        shape = RoundedCornerShape(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .bauhausShadow(4.dp, outline, 2.dp),
                        enabled = !isPublishing && !processingImage && meetupSpot != null
                    ) {
                        if (isPublishing) {
                            CircularProgressIndicator(color = BauhausBlack, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                        } else {
                            Text(
                                if (isEdit) "SAVE CHANGES" else "PUBLISH MEETUP",
                                style = MaterialTheme.typography.labelLarge,
                                color = BauhausBlack,
                                fontWeight = FontWeight.Black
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
            Surface(
                color = BauhausBlack,
                shape = RoundedCornerShape(2.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PulsingDot(color = BauhausYellow)
                    Text(
                        if (isEdit) "EDITING MEETUP" else "NEW MEETUP",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Black
                    )
                }
            }

            // Cover photo
            val showExistingImage = existing?.hasImage == true && !removeExistingImage && newImage == null
            val hasAnyImage = newImage != null || showExistingImage
            Box(modifier = Modifier.fillMaxWidth().padding(end = 4.dp, bottom = 4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .bauhausShadow(4.dp, outline, 4.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(4.dp))
                        .border(2.dp, outline, RoundedCornerShape(4.dp))
                        .clip(RoundedCornerShape(4.dp))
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
                        CircularProgressIndicator(color = outline)
                    } else if (!hasAnyImage) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(BauhausYellow, RoundedCornerShape(2.dp))
                                    .border(2.dp, outline, RoundedCornerShape(2.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = BauhausBlack, modifier = Modifier.size(24.dp))
                            }
                            Text("ADD A COVER PHOTO (OPTIONAL)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black)
                            Text("Meetups with a photo get noticed more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        Text("Starts ${DateUtils.friendly(Date(it))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    shape = RoundedCornerShape(2.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedBorderColor = outline,
                        unfocusedBorderColor = outline
                    ),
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
                    Surface(
                        color = BauhausBlue,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier.clickable(enabled = !aiWriting && !isPublishing) { writeWithAi() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (aiWriting) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                Text("WRITING...", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Black)
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Text(
                                    if (description.isBlank()) "WRITE WITH AI" else "IMPROVE WITH AI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Black
                                )
                            }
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
                    shape = RoundedCornerShape(2.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedBorderColor = outline,
                        unfocusedBorderColor = outline
                    ),
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Categories
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SectionLabel("Category & Vibe")
                    Text("PICK UP TO $MAX_CATEGORIES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Venue
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("Venue name (optional)")
                OutlinedTextField(
                    value = venueName,
                    onValueChange = { venueName = it.take(80) },
                    placeholder = { Text("e.g. Central Library steps") },
                    leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, tint = BauhausRed) },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(2.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedBorderColor = outline,
                        unfocusedBorderColor = outline
                    ),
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
                    leadingIcon = { Icon(Icons.Default.Group, contentDescription = null, tint = BauhausBlue) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = capacityError != null,
                    supportingText = {
                        Text(
                            capacityError
                                ?: if (alreadyGoing > 0) "$alreadyGoing already going. Leave empty for no limit."
                                else "Leave empty for no limit."
                        )
                    },
                    shape = RoundedCornerShape(2.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        focusedBorderColor = outline,
                        unfocusedBorderColor = outline
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }

            // Ask to join: the host approves each guest, and the exact spot stays private until then.
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(2.dp, outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { requiresApproval = !requiresApproval }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.HowToReg, contentDescription = null, tint = BauhausBlue)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ask to join", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (requiresApproval)
                                "You approve each guest. Others only see the rough area until you approve them."
                            else "Anyone can RSVP straight away.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (existing != null && existing.requiresApproval && !requiresApproval) {
                            Text(
                                "Pending requests stay until you approve or decline them.",
                                style = MaterialTheme.typography.bodySmall,
                                color = BauhausRed
                            )
                        }
                    }
                    Switch(checked = requiresApproval, onCheckedChange = { requiresApproval = it })
                }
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
                }) { Text("OK", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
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
            shape = RoundedCornerShape(4.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            title = { Text("START TIME", fontWeight = FontWeight.Black) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(onClick = {
                    plannedHour = timeState.hour
                    plannedMinute = timeState.minute
                    showTimePicker = false
                }) { Text("OK", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("CANCEL", fontWeight = FontWeight.Bold) } }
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
    val outline = MaterialTheme.colorScheme.outline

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

                Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cancel") }
                        Column {
                            Text("CHOOSE MEETUP SPOT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                            Text("Drag the map to move the pin", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(thickness = 2.dp, color = outline)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                ) {
                    HorizontalDivider(thickness = 2.dp, color = outline)
                    Column(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = (centerName ?: center?.let { "%.5f, %.5f".format(it.latitude, it.longitude) } ?: "Move the map to a spot").uppercase(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Black
                        )
                        Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
                            Button(
                                onClick = { center?.let { onConfirm(it, centerName) } },
                                enabled = center != null,
                                colors = ButtonDefaults.buttonColors(containerColor = BauhausYellow, contentColor = BauhausBlack),
                                border = BorderStroke(2.dp, outline),
                                shape = RoundedCornerShape(2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .bauhausShadow(3.dp, outline, 2.dp)
                            ) {
                                Text("USE THIS SPOT", fontWeight = FontWeight.Black)
                            }
                        }
                        if (onUseMyLocation != null) {
                            TextButton(onClick = onUseMyLocation, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.MyLocation, contentDescription = null, tint = BauhausBlue, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("USE MY CURRENT LOCATION INSTEAD", fontWeight = FontWeight.Bold, color = BauhausBlue)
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
    Surface(
        color = BauhausBlack,
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(1.5.dp, Color.White),
        modifier = Modifier.size(38.dp).clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(18.dp))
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
    val outline = MaterialTheme.colorScheme.outline
    Box(modifier = modifier.padding(end = if (selected) 3.dp else 0.dp, bottom = if (selected) 3.dp else 0.dp)) {
        Surface(
            color = if (selected) BauhausYellow else MaterialTheme.colorScheme.surfaceContainerLowest,
            shape = RoundedCornerShape(4.dp),
            border = BorderStroke(2.dp, outline),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.bauhausShadow(3.dp, outline, 4.dp) else Modifier)
                .clickable(onClick = onClick)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(if (selected) BauhausBlack else MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(2.dp))
                        .border(1.5.dp, outline, RoundedCornerShape(2.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (selected) BauhausYellow else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) BauhausBlack else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) BauhausBlack else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SelectChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val outline = MaterialTheme.colorScheme.outline
    Surface(
        color = when {
            selected -> BauhausBlack
            else -> MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (enabled) 1f else 0.45f)
        },
        shape = RoundedCornerShape(2.dp),
        border = BorderStroke(2.dp, if (enabled || selected) outline else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = when {
                selected -> Color.White
                enabled -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black)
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

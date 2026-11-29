package com.nearmeet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nearmeet.models.EventCreateRequest
import com.nearmeet.network.RetrofitClient
import com.nearmeet.ui.components.AppTextField
import com.nearmeet.ui.components.PickerField
import com.nearmeet.ui.components.PrimaryButton
import com.nearmeet.util.DateUtils
import com.nearmeet.util.ErrorUtils
import com.nearmeet.util.LocationHelper
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateEventScreen(
    token: String,
    onEventCreated: () -> Unit,
    onBack: () -> Unit,
    onSessionExpired: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    // Selected date as UTC-midnight millis (DatePicker convention) and local hour/minute.
    var dateMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var hour by rememberSaveable { mutableStateOf<Int?>(null) }
    var minute by rememberSaveable { mutableStateOf(0) }
    var latitude by rememberSaveable { mutableStateOf("") }
    var longitude by rememberSaveable { mutableStateOf("") }
    var locationLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var showManualLocation by rememberSaveable { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var isPublishing by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val hasChanges = title.isNotBlank() || description.isNotBlank() || dateMillis != null
    val handleBack: () -> Unit = {
        if (hasChanges && !isPublishing) {
            confirmDiscard = true
        } else {
            onBack()
        }
    }
    BackHandler(onBack = handleBack)

    fun eventMillis(): Long? {
        val d = dateMillis ?: return null
        val h = hour ?: return null
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = d }
        return Calendar.getInstance().apply {
            clear()
            set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH), h, minute)
        }.timeInMillis
    }

    fun useCurrentLocation() {
        scope.launch {
            locating = true
            val loc = LocationHelper.currentLocation(context)
            locating = false
            if (loc != null) {
                latitude = "%.6f".format(java.util.Locale.US, loc.latitude)
                longitude = "%.6f".format(java.util.Locale.US, loc.longitude)
                locationLabel = "Using your current location"
            } else {
                locationLabel = null
                showManualLocation = true
                submitError = "We couldn't get your location. Turn on location or enter coordinates."
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { useCurrentLocation() }

    val lat = latitude.toDoubleOrNull()
    val lng = longitude.toDoubleOrNull()
    val whenMillis = eventMillis()

    val titleError = if (submitted && title.isBlank()) "Give your event a title" else null
    val descriptionError = if (submitted && description.isBlank()) "Tell people what to expect" else null
    val dateError = if (submitted && dateMillis == null) "Pick a date" else null
    val timeError = when {
        submitted && hour == null -> "Pick a time"
        submitted && whenMillis != null && whenMillis < System.currentTimeMillis() -> "Choose a time in the future"
        else -> null
    }
    val locationError = when {
        !submitted -> null
        lat == null || lng == null -> "Set a location for your event"
        lat !in -90.0..90.0 || lng !in -180.0..180.0 -> "Coordinates are out of range"
        else -> null
    }

    fun publish() {
        submitted = true
        submitError = null
        val ok = listOf(titleError, descriptionError, dateError, timeError, locationError).all { it == null } &&
            title.isNotBlank() && description.isNotBlank() && whenMillis != null &&
            whenMillis >= System.currentTimeMillis() && lat != null && lng != null &&
            lat in -90.0..90.0 && lng in -180.0..180.0
        if (!ok) return
        focusManager.clearFocus()
        scope.launch {
            isPublishing = true
            try {
                val response = RetrofitClient.instance.createEvent(
                    "Bearer $token",
                    EventCreateRequest(
                        title = title.trim(),
                        description = description.trim(),
                        latitude = lat!!,
                        longitude = lng!!,
                        date_time = DateUtils.toIsoUtc(whenMillis!!)
                    )
                )
                if (response.isSuccessful) onEventCreated()
                else if (response.code() == 401) onSessionExpired()
                else submitError = ErrorUtils.fromResponse(response, "We couldn't publish your event.")
            } catch (e: Exception) {
                submitError = ErrorUtils.fromException(e)
            } finally {
                isPublishing = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Host an event") },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background, tonalElevation = 2.dp) {
                PrimaryButton(
                    text = "Publish event",
                    onClick = ::publish,
                    loading = isPublishing,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SectionHeader("Details")
            AppTextField(
                value = title,
                onValueChange = { title = it },
                label = "Event title",
                placeholder = "e.g. Sunday morning run club",
                leadingIcon = Icons.Outlined.Title,
                error = titleError,
                maxLength = 80,
                enabled = !isPublishing
            )
            AppTextField(
                value = description,
                onValueChange = { description = it },
                label = "Description",
                placeholder = "What's happening, who it's for, what to bring…",
                error = descriptionError,
                singleLine = false,
                minLines = 4,
                maxLength = 1000,
                imeAction = ImeAction.Default,
                enabled = !isPublishing
            )

            SectionHeader("When")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PickerField(
                    label = "Date",
                    value = dateMillis?.let {
                        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = it }
                        val local = Calendar.getInstance().apply {
                            clear(); set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH))
                        }
                        DateUtils.fullDate(local.time)
                    },
                    placeholder = "Select date",
                    icon = Icons.Outlined.CalendarMonth,
                    onClick = { showDatePicker = true },
                    error = dateError,
                    modifier = Modifier.weight(1.3f)
                )
                PickerField(
                    label = "Time",
                    value = hour?.let { h ->
                        DateUtils.time(Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, minute)
                        }.time)
                    },
                    placeholder = "Select",
                    icon = Icons.Outlined.Schedule,
                    onClick = { showTimePicker = true },
                    error = timeError,
                    modifier = Modifier.weight(1f)
                )
            }

            SectionHeader("Where")
            OutlinedButton(
                onClick = {
                    if (LocationHelper.hasPermission(context)) useCurrentLocation()
                    else permissionLauncher.launch(LocationHelper.PERMISSIONS)
                },
                enabled = !locating && !isPublishing,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                if (locating) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Icon(
                        if (locationLabel != null) Icons.Rounded.CheckCircle else Icons.Outlined.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(locationLabel ?: "Use my current location")
            }
            if (locationError != null && !showManualLocation) {
                Text(
                    locationError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                )
            }
            TextButton(onClick = { showManualLocation = !showManualLocation }) {
                Text("Enter coordinates manually")
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (showManualLocation) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = showManualLocation) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppTextField(
                        value = latitude,
                        onValueChange = { latitude = it; locationLabel = null },
                        label = "Latitude",
                        placeholder = "37.7749",
                        keyboardType = KeyboardType.Decimal,
                        error = if (locationError != null) " " else null,
                        modifier = Modifier.weight(1f)
                    )
                    AppTextField(
                        value = longitude,
                        onValueChange = { longitude = it; locationLabel = null },
                        label = "Longitude",
                        placeholder = "-122.4194",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                        onImeAction = { focusManager.clearFocus() },
                        error = locationError,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            AnimatedVisibility(visible = submitError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ErrorOutline, contentDescription = null)
                        Spacer(Modifier.width(10.dp))
                        Text(submitError ?: "", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDatePicker) {
        val todayUtc = remember {
            val now = Calendar.getInstance()
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear(); set(now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH))
            }.timeInMillis
        }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = dateMillis ?: todayUtc,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= todayUtc
                override fun isSelectableYear(year: Int) = year >= Calendar.getInstance().get(Calendar.YEAR)
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateMillis = pickerState.selectedDateMillis
                    showDatePicker = false
                    if (hour == null) showTimePicker = true
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } }
        ) { DatePicker(state = pickerState) }
    }

    if (showTimePicker) {
        val now = remember { Calendar.getInstance() }
        val timeState = rememberTimePickerState(
            initialHour = hour ?: ((now.get(Calendar.HOUR_OF_DAY) + 1) % 24),
            initialMinute = if (hour != null) minute else 0,
            is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Select time") },
            text = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(state = timeState) }
            },
            confirmButton = {
                TextButton(onClick = {
                    hour = timeState.hour
                    minute = timeState.minute
                    showTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } }
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard this event?") },
            text = { Text("Your changes won't be saved.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; onBack() }) {
                    Text("Discard", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 10.dp)
    )
}

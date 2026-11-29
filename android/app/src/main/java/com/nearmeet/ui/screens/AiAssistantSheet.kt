package com.nearmeet.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Event
import com.nearmeet.network.AiClient
import com.nearmeet.ui.components.FilterPill
import com.nearmeet.ui.components.eventWhen
import com.nearmeet.ui.theme.*
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.ErrorUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val SUGGESTIONS = listOf(
    "Something fun tonight",
    "Chill plans this weekend",
    "Active stuff nearby",
    "Meet new people over coffee",
)

/** "Ask NearMeet AI": the user describes what they want; Claude picks from their nearby feed. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiAssistantSheet(
    events: List<Event>,
    onDismiss: () -> Unit,
    onOpenEvent: (Event) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf<List<Event>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun ask(text: String) {
        val q = text.trim()
        if (q.isEmpty() || asking) return
        query = q
        scope.launch {
            asking = true
            error = null
            try {
                val answer = AiClient.ask(q, events)
                val byId = events.associateBy { it._id }
                reply = answer.reply
                matches = answer.eventIds.mapNotNull { byId[it] }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = ErrorUtils.fromException(e)
            } finally {
                asking = false
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricIndigo)
                Text("Ask NearMeet AI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                "Describe what you feel like doing. AI picks from the ${events.size} meetup${if (events.size == 1) "" else "s"} near you.",
                style = MaterialTheme.typography.bodySmall,
                color = OutlineLight
            )

            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(500) },
                placeholder = { Text("e.g. something low-key tonight, under 2 km") },
                enabled = !asking,
                singleLine = true,
                shape = RoundedCornerShape(9999.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { ask(query) }),
                trailingIcon = {
                    if (asking) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        IconButton(onClick = { ask(query) }, enabled = query.isNotBlank()) {
                            Icon(Icons.Default.Send, contentDescription = "Ask", tint = ElectricIndigo)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )

            if (reply == null && error == null && !asking) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SUGGESTIONS) { s -> FilterPill(label = s, isSelected = false, onClick = { ask(s) }) }
                }
            }

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }

            reply?.let { text ->
                Surface(
                    color = ElectricIndigoContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                matches.forEach { e ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenEvent(e) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(eventWhen(e), e.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OutlineLight
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = "Open", tint = OutlineLight)
                        }
                    }
                }
                TextButton(onClick = { reply = null; matches = emptyList(); query = "" }) {
                    Text("Ask something else")
                }
            }

            Text(
                "AI can make mistakes. Check the meetup details before you go.",
                style = MaterialTheme.typography.labelSmall,
                color = OutlineLight
            )
        }
    }
}

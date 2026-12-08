package com.nearmeet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nearmeet.models.Event
import com.nearmeet.network.AiClient
import com.nearmeet.ui.components.FilterPill
import com.nearmeet.ui.components.bauhausShadow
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

/** "Ask NearMeet AI": the user describes what they want; AI picks from their nearby feed. */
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
    val outline = MaterialTheme.colorScheme.outline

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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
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
            Surface(
                color = BauhausYellow,
                shape = RoundedCornerShape(2.dp),
                border = BorderStroke(2.dp, outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .background(BauhausBlack, RoundedCornerShape(2.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = BauhausYellow, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text("ASK NEARMEET AI", style = MaterialTheme.typography.titleMedium, color = BauhausBlack, fontWeight = FontWeight.Black)
                        Text(
                            "Picks from the ${events.size} meetup${if (events.size == 1) "" else "s"} near you",
                            style = MaterialTheme.typography.labelSmall,
                            color = BauhausBlack
                        )
                    }
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(500) },
                placeholder = { Text("e.g. something low-key tonight, under 2 km") },
                enabled = !asking,
                singleLine = true,
                shape = RoundedCornerShape(2.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedBorderColor = outline,
                    unfocusedBorderColor = outline
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { ask(query) }),
                trailingIcon = {
                    if (asking) {
                        CircularProgressIndicator(color = outline, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        IconButton(onClick = { ask(query) }, enabled = query.isNotBlank()) {
                            Icon(Icons.Default.Send, contentDescription = "Ask", tint = BauhausBlue)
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
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }

            reply?.let { text ->
                Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = RoundedCornerShape(2.dp),
                        border = BorderStroke(2.dp, outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bauhausShadow(3.dp, outline, 2.dp)
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                matches.forEach { e ->
                    Box(modifier = Modifier.fillMaxWidth().padding(end = 3.dp, bottom = 3.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shape = RoundedCornerShape(2.dp),
                            border = BorderStroke(2.dp, outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bauhausShadow(3.dp, outline, 2.dp)
                                .clickable { onOpenEvent(e) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(e.title.uppercase(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(eventWhen(e), e.distance_m?.let { DistanceUtils.format(it) }).joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .background(BauhausBlue, RoundedCornerShape(2.dp))
                                        .border(1.5.dp, outline, RoundedCornerShape(2.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Open", tint = Color.White)
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { reply = null; matches = emptyList(); query = "" }) {
                    Text("ASK SOMETHING ELSE", fontWeight = FontWeight.Bold, color = BauhausBlue)
                }
            }

            Text(
                "AI can make mistakes. Check the meetup details before you go.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

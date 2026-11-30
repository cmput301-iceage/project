/**
 * Purpose: Admin screen to review all in-app messages between owners and entrants (US 03.12.01).
 * Role / Design Pattern: View layer Composable for message moderation/audit.
 * Outstanding Issues: None.
 */
package com.example.campsitelottery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.rememberNavController
import com.example.campsitelottery.ui.theme.EmptyState
import com.example.campsitelottery.ui.theme.ScreenHeader
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Live browse of every message in the `messages` collection (US 03.12.01).
 */
@Composable
fun AdminMessagesScreen(
    navController: NavController,
    messageRepository: MessageRepository = remember { FirestoreMessageRepository() },
) {
    var searchText by remember { mutableStateOf("") }
    val messages = remember { mutableStateListOf<Message>() }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    DisposableEffect(messageRepository) {
        val listener = messageRepository.listenAllMessages(
            onSuccess = {
                messages.clear()
                messages.addAll(it)
                errorMessage = null
            },
            onFailure = { errorMessage = it.message },
        )
        onDispose { listener.remove() }
    }

    val filtered = messages.filter { message ->
        val q = searchText.trim()
        if (q.isEmpty()) return@filter true
        message.body.contains(q, ignoreCase = true) ||
            message.fromUserId.contains(q, ignoreCase = true) ||
            message.toUserId.contains(q, ignoreCase = true) ||
            message.campsiteId.contains(q, ignoreCase = true) ||
            message.reservationId.contains(q, ignoreCase = true)
    }

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize().testTag("adminMessagesList"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenHeader(
                    title = "Messages",
                    titleModifier = Modifier.testTag("adminMessagesHeader"),
                    navigation = {
                        TextButton(
                            onClick = { navController.popBackStack() },
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("backButton"),
                        ) { Text("< Back") }
                    },
                )
                OutlinedTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    singleLine = true,
                    placeholder = { Text("Search...") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 56.dp).testTag("adminMessagesSearch"),
                    shape = MaterialTheme.shapes.small,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface,
                    ),
                )
            }
            errorMessage?.let { message ->
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = colors.errorContainer,
                        contentColor = colors.onErrorContainer,
                    ) {
                        Box(Modifier.padding(16.dp)) { Text(message, style = typography.bodyMedium) }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { EmptyState("No messages yet.", Modifier.testTag("adminMessagesEmpty")) }
            }
            items(filtered, key = { it.messageId.ifBlank { it.hashCode().toString() } }) { message ->
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("adminMessage_${message.messageId}"),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                    border = BorderStroke(1.dp, colors.outlineVariant),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("From: ${message.fromUserId}", style = typography.titleMedium)
                        Text("To: ${message.toUserId}", style = typography.bodyMedium)
                        Text(dateFormat.format(message.createdAt), style = typography.bodySmall, color = colors.onSurfaceVariant)
                        if (message.campsiteId.isNotBlank()) {
                            Text("Campsite: ${message.campsiteId}", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        if (message.reservationId.isNotBlank()) {
                            Text("Reservation: ${message.reservationId}", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                        Text(message.body, Modifier.padding(top = 4.dp), style = typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AdminMessagesScreenPreview() {
    AdminMessagesScreen(
        rememberNavController(),
        messageRepository = remember {
            InMemoryMessageRepository(
                listOf(
                    Message(
                        messageId = "1",
                        fromUserId = "entrant-1",
                        toUserId = "owner-1",
                        body = "Hi, is water available?",
                        campsiteId = "camp-1",
                    ),
                ),
            )
        },
    )
}

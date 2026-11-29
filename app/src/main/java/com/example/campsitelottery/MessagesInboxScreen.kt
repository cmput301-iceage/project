/**
 * Purpose: Inbox of in-app messages for the current entrant or owner.
 * Role / Design Pattern: View layer Composable listing messages for one user.
 * Outstanding Issues: None.
 */
package com.example.campsitelottery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
 * Shows messages sent or received by [userId].
 */
@Composable
fun MessagesInboxScreen(
    navController: NavController,
    userId: String,
    messageRepository: MessageRepository = remember { FirestoreMessageRepository() },
) {
    var messages by remember { mutableStateOf<List<Message>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    DisposableEffect(userId, messageRepository) {
        val listener = messageRepository.listenMessagesForUser(
            userId = userId,
            onSuccess = {
                messages = it
                isLoading = false
                errorMessage = null
            },
            onFailure = {
                errorMessage = it.message
                isLoading = false
            },
        )
        onDispose { listener.remove() }
    }

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
    ) {
        ScreenHeader(
            title = "Messages",
            titleModifier = Modifier.testTag("messagesInboxHeader"),
            navigation = {
                TextButton(
                    onClick = { navController.popBackStack() },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("toBackButton"),
                ) {
                    Text("Back")
                }
            },
        )
        Spacer(modifier = Modifier.height(16.dp))

        errorMessage?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.error)
            Spacer(modifier = Modifier.height(8.dp))
        }

        when {
            isLoading -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                }
            }
            messages.isEmpty() -> {
                EmptyState("No messages yet.", textModifier = Modifier.testTag("messagesInboxEmpty"))
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("messagesInboxList"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        messages,
                        key = { it.messageId.ifBlank { it.hashCode().toString() } },
                    ) { message ->
                        val direction = if (message.fromUserId == userId) "Sent to" else "From"
                        val other = if (message.fromUserId == userId) {
                            message.toUserId
                        } else {
                            message.fromUserId
                        }
                        // A passive record, not a button: no click, no ripple
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("inboxMessage_${message.messageId}"),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                                Text(
                                    "$direction: $other",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    dateFormat.format(message.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                                if (message.campsiteId.isNotBlank()) {
                                    Text(
                                        "Campsite: ${message.campsiteId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    message.body,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun MessagesInboxScreenPreview() {
    MessagesInboxScreen(
        rememberNavController(),
        userId = "preview-user",
        messageRepository = remember { InMemoryMessageRepository() },
    )
}

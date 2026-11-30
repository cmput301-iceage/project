package com.example.campsitelottery

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.campsitelottery.ui.theme.EmptyState
import com.example.campsitelottery.ui.theme.ScreenHeader
import com.example.campsitelottery.ui.theme.SectionHeader
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Data class representing grouped notification items for a single lottery waitlist.
 */
data class LotteryNotificationGroup(
    val waitlistId: String,
    val lotteryName: String,
    val notifications: List<NotificationItem>
)

/**
 * Screen for campsite owners to audit all notifications sent for their lotteries.
 * Compacts notifications by lottery and displays detailed entrant notification history.
 */
@Composable
fun OwnerViewNotificationsScreen(
    navController: NavController,
    ownerId: String
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    var groups by remember { mutableStateOf<List<LotteryNotificationGroup>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val expandedWaitlists = remember { mutableStateMapOf<String, Boolean>() }
    val userNames = remember { mutableStateMapOf<String, String>() }
    val scope = rememberCoroutineScope()

    DisposableEffect(ownerId) {
        val db = FirebaseFirestore.getInstance()

        // Fetch owner waitlists to resolve waitlist names & IDs
        val waitlistListener = db.collection("waitlists")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { waitlistSnapshot, _ ->
                val waitlistMap = waitlistSnapshot?.documents?.mapNotNull { doc ->
                    doc.toObject(Waitlist::class.java)
                }?.associate { it.waitlistId to it.lotteryName } ?: emptyMap()

                val ownerWaitlistIds = waitlistMap.keys

                // Fetch all notifications sent for this owner's lotteries
                db.collection("notifications")
                    .addSnapshotListener { notifSnapshot, notifError ->
                        if (notifError != null) {
                            isLoading = false
                            return@addSnapshotListener
                        }

                        val allNotifs = notifSnapshot?.documents?.mapNotNull { doc ->
                            doc.toObject(NotificationItem::class.java)
                        } ?: emptyList()

                        // Filter by ownerId matching or waitlistId belonging to owner
                        val filteredNotifs = allNotifs.filter { notif ->
                            (notif.ownerId == ownerId || notif.waitlistId in ownerWaitlistIds) &&
                                    notif.waitlistId.isNotBlank()
                        }

                        // Group by waitlistId
                        val groupedMap = filteredNotifs.groupBy { it.waitlistId }

                        val groupList = groupedMap.map { (wId, list) ->
                            val name = waitlistMap[wId] ?: list.firstOrNull()?.title?.replace("Lottery Joined! ⛺", "")?.replace("Waitlist Joined! ⛺", "")?.trim()?.ifBlank { null } ?: wId
                            LotteryNotificationGroup(
                                waitlistId = wId,
                                lotteryName = name,
                                notifications = list.sortedByDescending { it.timestamp }
                            )
                        }.sortedByDescending { group -> group.notifications.maxOfOrNull { it.timestamp } ?: java.util.Date(0) }

                        groups = groupList
                        isLoading = false

                        // Resolve user names asynchronously for recipient user IDs
                        val distinctUserIds = filteredNotifs.map { it.userId }.filter { it.isNotBlank() }.distinct()
                        scope.launch {
                            for (uId in distinctUserIds) {
                                if (!userNames.containsKey(uId)) {
                                    try {
                                        val uDoc = db.collection("users").document(uId).get().await()
                                        val name = uDoc.getString("name")?.ifBlank { null } ?: uId
                                        userNames[uId] = name
                                    } catch (e: Exception) {
                                        userNames[uId] = uId
                                    }
                                }
                            }
                        }
                    }
            }

        onDispose {
            waitlistListener.remove()
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val listModifier = Modifier.widthIn(max = 680.dp).fillMaxSize()
        LazyColumn(
            modifier = if (!isLoading && groups.isNotEmpty()) {
                listModifier.testTag("ownerNotificationList")
            } else listModifier,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenHeader(title = "Sent Notifications", navigation = {
                    TextButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text("< Back") }
                })
            }
            when {
                isLoading -> item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                groups.isEmpty() -> item {
                    EmptyState(
                        "No notifications sent for your lotteries yet.",
                        Modifier.testTag("emptyOwnerNotifications"),
                    )
                }
                else -> items(groups, key = { it.waitlistId }) { group ->
                    val isExpanded = expandedWaitlists[group.waitlistId] ?: false
                    Card(
                        onClick = { expandedWaitlists[group.waitlistId] = !isExpanded },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(hoveredElevation = 0.dp, draggedElevation = 0.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("${group.lotteryName} notifications", style = typography.titleMedium)
                            Text(
                                if (isExpanded) "▲ Hide" else "▼ View (${group.notifications.size})",
                                modifier = Modifier.padding(top = 4.dp),
                                style = typography.labelLarge,
                                color = colors.primary,
                            )
                            AnimatedVisibility(visible = isExpanded) {
                                Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                    SectionHeader("Notification History:")
                                    Column(
                                        modifier = Modifier.padding(top = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        group.notifications.forEach { notif ->
                                            val recipientName = userNames[notif.userId] ?: notif.userId
                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = MaterialTheme.shapes.medium,
                                                colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                                                border = BorderStroke(1.dp, colors.outlineVariant),
                                            ) {
                                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(recipientName, style = typography.titleMedium, color = colors.secondary)
                                                    Text(
                                                        dateLongUIFormat(notif.timestamp),
                                                        style = typography.bodySmall,
                                                        color = colors.onSurfaceVariant,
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
    }
}

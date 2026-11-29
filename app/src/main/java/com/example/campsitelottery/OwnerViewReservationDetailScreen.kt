package com.example.campsitelottery

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.campsitelottery.ui.theme.EmptyState
import com.example.campsitelottery.ui.theme.ScreenHeader
import com.example.campsitelottery.ui.theme.StatusChip
import com.example.campsitelottery.ui.theme.SectionHeader
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun OwnerViewReservationDetailScreen(
    navController: NavController,
    reservationId: String?,
    deviceId: String,
) {
    // colors for styling
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    // vars for loading vals and coroutine scope var
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    // hold info for display
    var reservation by remember { mutableStateOf<Reservation?>(null) }
    var campsiteName by remember { mutableStateOf("") }
    var entrantName by remember { mutableStateOf("") }
    var showMessageEntrantDialog by remember { mutableStateOf(false) }
    var messageSentNotice by remember { mutableStateOf<String?>(null) }
    val messageRepository = remember { FirestoreMessageRepository() }


    DisposableEffect(reservationId) {
        val db = FirebaseFirestore.getInstance()

        val listener = db.collection("reservations")
            .document(reservationId!!)
            .addSnapshotListener { snapshot, error ->

                if (error != null || snapshot == null || !snapshot.exists()) {
                    reservation = null
                    isLoading = false
                    return@addSnapshotListener
                }

                val dates = (snapshot.get("reservedDates") as? List<*>)
                    ?.mapNotNull { (it as? Timestamp)?.toDate() }
                    ?: emptyList()


                val res = snapshot.toObject(Reservation::class.java)
                res?.reservedDates = dates



                if (res != null) {
                    scope.launch { // one-time reads, not real time, but reasonable
                        try {
                            campsiteName = db.collection("campsites").document(res.campsiteId)
                                .get().await().getString("name") ?: ""

                            entrantName = db.collection("users").document(res.entrantId)
                                .get().await().getString("name") ?: ""
                        } catch (e: Exception) {
                            Log.e("ViewReservationDetails", "Failed Name lookup",e)
                            campsiteName = res.campsiteId // fall back on IDs
                            entrantName = res.entrantId // fall back on IDs
                        }

                    }
                }

                reservation = res
                isLoading = false
            }

        onDispose {
            listener.remove()
        }
    }

    val back: @Composable () -> Unit = {
        TextButton(
            onClick = { navController.popBackStack() },
            modifier = Modifier.heightIn(min = 48.dp),
            shape = MaterialTheme.shapes.medium,
        ) { Text("< Back") }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val currentReservation = reservation
            if (isLoading || currentReservation == null) {
                back()
                if (isLoading) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    EmptyState("Reservation not found")
                }
                return@Column
            }

            ScreenHeader(title = "Reservation", navigation = back)
            val resStatus = when (currentReservation.status) {
                ReservationStatus.COMPLETED -> "Past"
                ReservationStatus.PENDING -> "Pending"
                ReservationStatus.CONFIRMED -> "Active"
                ReservationStatus.REJECTED_BY_OWNER -> "Owner Cancelled"
                ReservationStatus.CANCELLED_BY_ENTRANT -> "Entrant Cancelled"
            }
            val (statusContainer, statusContent) = when (currentReservation.status) {
                ReservationStatus.CONFIRMED -> colors.primaryContainer to colors.onPrimaryContainer
                ReservationStatus.PENDING -> colors.tertiaryContainer to colors.onTertiaryContainer
                else -> colors.surfaceVariant to colors.onSurfaceVariant
            }
            val panelColors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow)
            val panelBorder = BorderStroke(1.dp, colors.outlineVariant)
            val panelShape = MaterialTheme.shapes.medium
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    Text("Status", style = typography.labelLarge, color = colors.onSurfaceVariant)
                    Box(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
                        StatusChip(resStatus, statusContainer, statusContent)
                    }
                    InfoRow("Total price", "$${"%.2f".format(currentReservation.totalPrice)}")
                    InfoRow("Rules accepted", if (currentReservation.rulesAccepted) "Yes" else "No")
                }
            }
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Campsite", campsiteName.ifBlank { currentReservation.campsiteId })
                    InfoRow("Campsite ID", currentReservation.campsiteId)
                    InfoRow("Entrant", entrantName.ifBlank { currentReservation.entrantId })
                    InfoRow("Entrant ID", currentReservation.entrantId)
                    InfoRow("Owner ID", currentReservation.ownerId)
                }
            }
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Check-in", dateLongUIFormat(currentReservation.checkInDate))
                    InfoRow("Check-out", dateLongUIFormat(currentReservation.checkOutDate))
                    SectionHeader("Reserved dates", Modifier.padding(top = 8.dp, bottom = 8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        currentReservation.reservedDates.forEach { date ->
                            Text("- ${dateLongUIFormat(date)}", style = typography.bodyMedium)
                        }
                    }
                }
            }
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Created", dateLongUIFormat(currentReservation.createdAt))
                    InfoRow("Updated", dateLongUIFormat(currentReservation.updatedAt))
                }
            }
            if (currentReservation.entrantId.isNotBlank() && currentReservation.entrantId != deviceId) {
                OutlinedButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium,
                    onClick = { showMessageEntrantDialog = true },
                ) { Text("Message Entrant") }
            }
            messageSentNotice?.let {
                StatusChip(it, colors.primaryContainer, colors.onPrimaryContainer)
            }
            if (currentReservation.status == ReservationStatus.CONFIRMED || currentReservation.status == ReservationStatus.PENDING) {
                TextButton(
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    onClick = {
                        FirebaseFirestore.getInstance()
                            .collection("reservations")
                            .document(reservationId!!)
                            .update(
                                mapOf(
                                    "status" to ReservationStatus.REJECTED_BY_OWNER,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                            .addOnSuccessListener {
                                reservation?.let { res ->
                                    NotificationHelper.sendReservationRejectedByOwnerNotification(res)
                                }
                                navController.popBackStack()
                            }
                    },
                ) { Text("Reject Reservation") }
            }
        }
    }

    if (showMessageEntrantDialog && reservation != null) {
        SendMessageDialog(
            title = "Message entrant",
            fromUserId = deviceId,
            toUserId = reservation!!.entrantId,
            campsiteId = reservation!!.campsiteId,
            reservationId = reservation!!.reservationId.ifBlank { reservationId.orEmpty() },
            messageRepository = messageRepository,
            onSent = { messageSentNotice = "Message sent to the entrant." },
            onDismiss = { showMessageEntrantDialog = false },
        )
    }
}

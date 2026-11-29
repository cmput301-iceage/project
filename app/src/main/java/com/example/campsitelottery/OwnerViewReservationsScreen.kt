package com.example.campsitelottery

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await


@Composable
fun OwnerViewReservationsScreen(
    navController: NavController,
    ownerId : String
) {

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    var showActive by remember { mutableStateOf(true) }
    var showPast by remember { mutableStateOf(false) }
    var showCancelled by remember { mutableStateOf(false) }
    var showPending by remember {mutableStateOf(false)}

    var reservationList by remember { mutableStateOf(listOf<Reservation>()) }
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    var campsiteNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var entrantNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }


    DisposableEffect(ownerId) {
        val db = FirebaseFirestore.getInstance()


        val listener = db.collection("reservations")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    isLoading = false
                    return@addSnapshotListener
                }

                if (snapshot != null) {

                    val reservations = snapshot.documents.mapNotNull { doc ->

                        val data = doc.data ?: return@mapNotNull null

                        val dates = (data["reservedDates"] as? List<*>)
                            ?.mapNotNull { (it as? Timestamp)?.toDate() }
                            ?: emptyList()

                        data["reservedDates"] = dates

                        val reservation = doc.toObject(Reservation::class.java)
                        reservation?.reservedDates = dates

                        reservation
                    }

                    scope.launch { // launch coroutine, gets a snapshot, so not real time update, but reasonable
                        try {
                            campsiteNames = reservations.map { it.campsiteId }
                                .distinct()
                                .associateWith { id ->
                                    db.collection("campsites").document(id)
                                        .get().await().getString("name") ?: ""
                                }

                            entrantNames = reservations.map { it.entrantId }
                                .distinct()
                                .associateWith { id ->
                                    db.collection("users").document(id)
                                        .get().await().getString("name") ?: ""
                                }
                        }
                        catch (e: Exception) {
                            Log.e("View Reservations", "Name Lookup Failed", e)
                            campsiteNames = reservations.map { it.campsiteId }
                                .distinct()
                                .associateWith { it }   // fall back to IDs
                            entrantNames = reservations.map { it.entrantId }
                                .distinct()
                                .associateWith { it }   // fall back to IDs
                        }
                    }

                    reservationList = reservations
                    isLoading = false
                }
            }

        onDispose {
            listener.remove()
        }
    }

    // filter reservations
    val filteredReservations = reservationList.filter { res ->

        val status = res.status as? ReservationStatus ?: ""

        // apply checkbox filters
        (showActive && status == ReservationStatus.CONFIRMED) ||
                (showPast && status == ReservationStatus.COMPLETED) ||
                (showCancelled && (status == ReservationStatus.CANCELLED_BY_ENTRANT || status == ReservationStatus.REJECTED_BY_OWNER)) ||
                (showPending && status == ReservationStatus.PENDING)

    }

    val checkboxColors = CheckboxDefaults.colors(
        checkedColor = colors.primary,       // Box fill color when checked
        uncheckedColor = colors.onSurfaceVariant, // Border color when unchecked
        checkmarkColor = colors.onPrimary,   // Color of the checkmark icon
    )
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenHeader(title = "Reservations", navigation = {
                    TextButton(
                        onClick = { navController.popBackStack() },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) { Text("< Back") }
                })
                // checkbox filters for state of
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = showActive,
                            onCheckedChange = { showActive = it },
                            colors = checkboxColors,
                        )
                        Text("Active", style = typography.labelLarge)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = showPast,
                            onCheckedChange = { showPast = it },
                            colors = checkboxColors,
                        )
                        Text("Past", style = typography.labelLarge)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = showCancelled,
                            onCheckedChange = { showCancelled = it },
                            colors = checkboxColors,
                        )
                        Text("Cancelled", style = typography.labelLarge)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = showPending,
                            onCheckedChange = { showPending = it },
                            colors = checkboxColors,
                        )
                        Text("Pending", style = typography.labelLarge)
                    }
                }
            }
            // Handle loading, empty, and populated states
            when {
                isLoading -> item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                reservationList.isEmpty() -> item {
                    EmptyState("You don't have any matching reservations.")
                }
                else -> items(filteredReservations) { res ->
                    // get info for card
                    val campsiteName = campsiteNames[res.campsiteId] ?: "Loading..."
                    val entrantName = entrantNames[res.entrantId] ?: "Loading..."
                    val resStatus = when (res.status) {
                        ReservationStatus.COMPLETED -> "Past"
                        ReservationStatus.PENDING -> "Pending"
                        ReservationStatus.CONFIRMED -> "Active"
                        ReservationStatus.REJECTED_BY_OWNER -> "Owner Cancelled"
                        ReservationStatus.CANCELLED_BY_ENTRANT -> "Entrant Cancelled"
                    }
                    val (statusContainer, statusContent) = when (res.status) {
                        ReservationStatus.CONFIRMED -> colors.primaryContainer to colors.onPrimaryContainer
                        ReservationStatus.PENDING -> colors.tertiaryContainer to colors.onTertiaryContainer
                        else -> colors.surfaceVariant to colors.onSurfaceVariant
                    }
                    Card(
                        onClick = { navController.navigate("ownerViewReservationDetails/${res.reservationId}") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(hoveredElevation = 0.dp, draggedElevation = 0.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(campsiteName, style = typography.titleMedium)
                            Text(
                                entrantName, Modifier.padding(top = 4.dp, bottom = 8.dp),
                                style = typography.bodyMedium, color = colors.onSurfaceVariant,
                            )
                            StatusChip("Status: $resStatus", statusContainer, statusContent)
                        }
                    }
                }
            }
        }
    }
}

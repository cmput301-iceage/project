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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.campsitelottery.ui.theme.EmptyState
import com.example.campsitelottery.ui.theme.ScreenHeader
import com.example.campsitelottery.ui.theme.SectionHeader
import com.example.campsitelottery.ui.theme.StatusChip
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun OwnerViewLotteryDetails(
    navController: NavController,
    waitlistId: String?
) {

    // colors for styling
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    val context = LocalContext.current
    val deviceId = remember(context) { DeviceIdentity.getDeviceId(context) }

    // vars for loading vals and coroutine scope var
    var isLoading by remember { mutableStateOf(true) }
    var isAdmin by remember { mutableStateOf(false) }
    var isDrawing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // hold info for display
    var waitlist by remember { mutableStateOf<Waitlist?>(null) }
    var campsiteNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var entrantNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    DisposableEffect(deviceId) {
        val db = FirebaseFirestore.getInstance()
        val userListener = db.collection("users").document(deviceId)
            .addSnapshotListener { snapshot, _ ->
                isAdmin = snapshot?.toObject(User::class.java)?.isAdmin == true
            }
        onDispose { userListener.remove() }
    }

    DisposableEffect(waitlistId) {
        val db = FirebaseFirestore.getInstance()

        val listener = db.collection("waitlists")
            .document(waitlistId!!)
            .addSnapshotListener { snapshot, error ->

                if (error != null || snapshot == null || !snapshot.exists()) {
                    waitlist = null
                    isLoading = false
                    return@addSnapshotListener
                }

                val wlist = snapshot.toObject(Waitlist::class.java)

                if (wlist != null) {
                    LotteryDrawManager.checkAndDrawIfExpired(wlist)
                    scope.launch { // one-time reads
                        try {
                            campsiteNames = wlist.campsiteIds
                                .filter { it.isNotBlank() }
                                .distinct()
                                .associateWith { id ->
                                    db.collection("campsites").document(id)
                                        .get().await().getString("name") ?: id
                                }

                            entrantNames = wlist.joinedEntrantIds
                                .filter { it.isNotBlank() }
                                .distinct()
                                .associateWith { id ->
                                    db.collection("users").document(id)
                                        .get().await().getString("name") ?: id
                                }
                        } catch (e: Exception) {
                            Log.e("Waitlist", "Name lookup failed", e)
                            campsiteNames = wlist.campsiteIds
                                .filter { it.isNotBlank() }
                                .distinct()
                                .associateWith { it }   // fall back to IDs
                            entrantNames = wlist.joinedEntrantIds
                                .filter { it.isNotBlank() }
                                .distinct()
                                .associateWith { it }   // fall back to IDs

                        }
                    }
                }

                waitlist = wlist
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
    val actions: @Composable () -> Unit = {
        if (isAdmin && waitlist != null && !waitlist!!.isDrawn) {
            Button(
                onClick = {
                    waitlist?.let { wl ->
                        isDrawing = true
                        LotteryDrawManager.drawManually(wl) {
                            isDrawing = false
                        }
                    }
                },
                enabled = !isDrawing,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = colors.surfaceContainerHighest,
                    disabledContentColor = colors.onSurfaceVariant,
                ),
            ) { Text(if (isDrawing) "Drawing..." else "Draw Now (Admin)") }
        }
        // Host only: co-listed owners see a read-only details view (US 02.04.08).
        if (waitlist != null && waitlist!!.ownerId == deviceId) {
            OutlinedButton(
                onClick = { navController.navigate("editLottery/${waitlistId}") },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.medium,
            ) { Text("Edit") }
        }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val currentWaitlist = waitlist
            if (isLoading || currentWaitlist == null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    back()
                    actions()
                }
                if (isLoading) {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    EmptyState("Waitlist not found")
                }
                return@Column
            }

            ScreenHeader(title = currentWaitlist.lotteryName, navigation = back, actions = actions)
            val panelColors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow)
            val panelBorder = BorderStroke(1.dp, colors.outlineVariant)
            val panelShape = MaterialTheme.shapes.medium
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Lottery Name", currentWaitlist.lotteryName)
                    InfoRow("OwnerID", currentWaitlist.ownerId)
                    InfoRow("WaitlistID", waitlistId)
                }
            }
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Registration Start Date", dateLongUIFormat(currentWaitlist.registrationStartDate))
                    InfoRow("Registration End Date", dateLongUIFormat(currentWaitlist.registrationEndDate))
                    InfoRow("Booking Start Date", dateLongUIFormat(currentWaitlist.bookingStartDate))
                    InfoRow("Booking End Date", dateLongUIFormat(currentWaitlist.bookingEndDate))
                }
            }
            Card(Modifier.fillMaxWidth(), shape = panelShape, colors = panelColors, border = panelBorder) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Number of Winners", currentWaitlist.numberOfWinnersToDraw.toString())
                    InfoRow("Waitlist Capacity", currentWaitlist.maxWaitlistCapacity.toString())
                    Text("Has Drawn", Modifier.padding(top = 8.dp), style = typography.labelLarge, color = colors.onSurfaceVariant)
                    Box(Modifier.padding(top = 4.dp)) {
                        StatusChip(
                            text = if (currentWaitlist.isDrawn) "Drawn" else "Not Drawn",
                            containerColor = if (currentWaitlist.isDrawn) colors.surfaceVariant else colors.secondaryContainer,
                            contentColor = if (currentWaitlist.isDrawn) colors.onSurfaceVariant else colors.onSecondaryContainer,
                        )
                    }
                }
            }
            Card(
                Modifier.fillMaxWidth().padding(top = 12.dp),
                shape = MaterialTheme.shapes.large,
                colors = panelColors,
                border = panelBorder,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader("Registered Campsites")
                    currentWaitlist.campsiteIds.forEachIndexed { index, site ->
                        if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                        Text(campsiteNames[site] ?: site, style = typography.bodyMedium)
                    }
                }
            }

            val entrantGroups = listOf(
                Triple("Entrants", "No Entrants Yet", currentWaitlist.joinedEntrantIds),
                Triple("Winners", "No Winners Yet", currentWaitlist.selectedWinnerIds),
                Triple("Declined Winners", "No Declined Winners", currentWaitlist.declinedEntrantIds),
            )
            entrantGroups.forEach { (heading, emptyText, entrants) ->
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionHeader(heading)
                    if (entrants.isEmpty()) {
                        EmptyState(emptyText)
                    } else {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            colors = panelColors,
                            border = panelBorder,
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                entrants.forEachIndexed { index, entrant ->
                                    if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                                    Text(entrantNames[entrant] ?: entrant, style = typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.example.campsitelottery

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.campsitelottery.ui.theme.EmptyState
import com.example.campsitelottery.ui.theme.ScreenHeader
import com.example.campsitelottery.ui.theme.StatusChip
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await


@Composable
fun OwnerViewLotteriesScreen(
    navController: NavController,
    ownerId : String
) {

    var lotteryList by remember { mutableStateOf(listOf<Waitlist>()) }
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    var campsiteNames: Map<String, String> by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var entrantNames: Map<String, String> by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    // US 02.04.08: show lotteries you host and ones that include your campsites (live).
    DisposableEffect(ownerId) {
        val db = FirebaseFirestore.getInstance()
        var myCampsiteIds = emptySet<String>()
        var hosted = emptyList<Waitlist>()
        var involvingMine = emptyList<Waitlist>()
        var coListedListeners = listOf<ListenerRegistration>()

        fun publishMerged() {
            val merged = (hosted + involvingMine)
                .associateBy { it.waitlistId }
                .values
                .sortedByDescending { it.registrationEndDate?.time ?: 0L }
            lotteryList = merged
            isLoading = false

            scope.launch {
                try {
                    campsiteNames = merged
                        .flatMap { it.campsiteIds }
                        .distinct()
                        .associateWith { id ->
                            db.collection("campsites").document(id)
                                .get().await().getString("name") ?: ""
                        }
                    entrantNames = merged
                        .flatMap { it.joinedEntrantIds }
                        .distinct()
                        .associateWith { id ->
                            db.collection("users").document(id)
                                .get().await().getString("name") ?: ""
                        }
                } catch (e: Exception) {
                    Log.e("ViewLotteries", "Failed to lookup names", e)
                    campsiteNames = merged
                        .flatMap { it.campsiteIds }
                        .distinct()
                        .associateWith { it }
                    entrantNames = merged
                        .flatMap { it.joinedEntrantIds }
                        .distinct()
                        .associateWith { it }
                }
            }
        }

        fun disposeCoListed() {
            coListedListeners.forEach { it.remove() }
            coListedListeners = emptyList()
        }

        fun listenInvolvingMine(ids: Set<String>) {
            disposeCoListed()
            if (ids.isEmpty()) {
                involvingMine = emptyList()
                publishMerged()
                return
            }
            // array-contains-any allows up to 10 values per query.
            val chunks = ids.toList().chunked(10)
            val chunkResults = MutableList(chunks.size) { emptyList<Waitlist>() }
            coListedListeners = chunks.mapIndexed { index, chunk ->
                db.collection("waitlists")
                    .whereArrayContainsAny("campsiteIds", chunk)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            Log.e("ViewLotteries", "Co-listed waitlist listen failed", error)
                            chunkResults[index] = emptyList()
                        } else {
                            chunkResults[index] = snapshot?.documents
                                ?.mapNotNull { it.toObject(Waitlist::class.java) }
                                .orEmpty()
                                .filter { wl -> wl.campsiteIds.any { it in ids } }
                        }
                        involvingMine = chunkResults.flatten()
                            .associateBy { it.waitlistId }
                            .values
                            .toList()
                        publishMerged()
                    }
            }
        }

        val campsiteListener = db.collection("campsites")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e("ViewLotteries", "Failed to load owner campsites", error)
                    return@addSnapshotListener
                }
                val nextIds = snapshot?.documents
                    ?.mapNotNull { it.getString("campsiteId") ?: it.id }
                    ?.toSet()
                    .orEmpty()
                if (nextIds != myCampsiteIds) {
                    myCampsiteIds = nextIds
                    listenInvolvingMine(myCampsiteIds)
                }
            }

        val hostedListener = db.collection("waitlists")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    isLoading = false
                    return@addSnapshotListener
                }
                hosted = snapshot?.documents
                    ?.mapNotNull { it.toObject(Waitlist::class.java) }
                    .orEmpty()
                publishMerged()
            }

        onDispose {
            campsiteListener.remove()
            hostedListener.remove()
            disposeCoListed()
        }
    }

    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ScreenHeader(title = "  Lotteries", navigation = {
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
                lotteryList.isEmpty() -> item {
                    EmptyState("You don't have any current lotteries.")
                }
                else -> items(lotteryList) { lottery ->
                    val campsiteName = lottery.campsiteIds.joinToString(", ") { id ->
                        campsiteNames[id] ?: id
                    }
                    val regEndDate = dateLongUIFormat(lottery.registrationEndDate)
                    val isHost = lottery.ownerId == ownerId

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { navController.navigate("ownerViewLotteryDetails/${lottery.waitlistId}") },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(hoveredElevation = 0.dp, draggedElevation = 0.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(lottery.lotteryName, style = typography.titleMedium)
                            Text(campsiteName, style = typography.bodyMedium, color = colors.onSurfaceVariant)
                            Text("   Draw On: $regEndDate", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                            if (!isHost) {
                                StatusChip(
                                    text = "   Co-listed (view only)",
                                    containerColor = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

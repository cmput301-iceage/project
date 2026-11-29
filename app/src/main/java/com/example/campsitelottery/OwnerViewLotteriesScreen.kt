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
import com.google.firebase.firestore.FirebaseFirestore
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



    DisposableEffect(ownerId) {
        val db = FirebaseFirestore.getInstance()


        val listener = db.collection("waitlists")
            .whereEqualTo("ownerId", ownerId)
            .addSnapshotListener { snapshot, error ->

                if (error != null) {
                    isLoading = false
                    return@addSnapshotListener
                }

                if (snapshot != null) {

                    val lotteries = snapshot.documents.mapNotNull {
                        it.toObject(Waitlist::class.java)
                    }

                    scope.launch { // launch coroutine, gets a snapshot, so not real time update, but reasonable
                        try {
                            campsiteNames = lotteries
                                .flatMap { it.campsiteIds }
                                .distinct()
                                .associateWith { id ->
                                    db.collection("campsites").document(id)
                                        .get().await().getString("name") ?: ""
                                }

                            entrantNames = lotteries
                                .flatMap { it.joinedEntrantIds }
                                .distinct()
                                .associateWith { id ->
                                    db.collection("users").document(id)
                                        .get().await().getString("name") ?: ""
                                }
                        } catch(e: Exception) {
                            Log.e("ViewLotteries", "Failed to lookup names", e)
                            campsiteNames = lotteries
                                .flatMap { it.campsiteIds }
                                .distinct()
                                .associateWith { it }   // fall back to IDs
                            entrantNames = lotteries
                                .flatMap { it.joinedEntrantIds }
                                .distinct()
                                .associateWith { it }   // fall back to IDs
                        }
                    }

                    lotteryList = lotteries
                    isLoading = false
                }
            }

        onDispose {
            listener.remove()
        }
    }

    val colors = MaterialTheme.colorScheme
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
            // filter reservations

            // Handle loading, empty, and populated states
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
                    // get info for card
                    val campsiteName = lottery.campsiteIds.joinToString(", ") { id ->
                        campsiteNames[id] ?: id
                    }
                    val regEndDate = dateLongUIFormat(lottery.registrationEndDate)

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { navController.navigate("ownerViewLotteryDetails/${lottery.waitlistId}") },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(hoveredElevation = 0.dp, draggedElevation = 0.dp),
                        border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(lottery.lotteryName, style = MaterialTheme.typography.titleMedium)
                            Text(campsiteName, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            Text("   Draw On: $regEndDate", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

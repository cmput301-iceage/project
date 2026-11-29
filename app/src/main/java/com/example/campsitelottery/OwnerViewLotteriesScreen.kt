package com.example.campsitelottery

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await


@Composable
fun OwnerViewLotteriesScreen(
    navController: NavController,
    ownerId : String
) {

    val backgroundColor = Color(0xFFFEFAE0)
    val buttonColor = Color(0xFF283618)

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .statusBarsPadding()
    ) {


        Row(
            modifier = Modifier.padding(20.dp)
        ) {
            Button(
                onClick = { navController.popBackStack() },
                shape = RectangleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = buttonColor,
                    contentColor = Color.White
                )
            ) {
                Text("< Back")
            }
        }



        Spacer(modifier = Modifier.height(16.dp))
        Text("  Lotteries", fontSize = 28.sp)
        Spacer(modifier = Modifier.height(16.dp))

        when {
            isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            lotteryList.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("You don't have any current lotteries.", fontSize = 16.sp)
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(lotteryList) { lottery ->
                        val campsiteName = lottery.campsiteIds.joinToString(", ") { id ->
                            campsiteNames[id] ?: id
                        }
                        val regEndDate = dateLongUIFormat(lottery.registrationEndDate)
                        val isHost = lottery.ownerId == ownerId

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),

                            onClick = { navController.navigate("ownerViewLotteryDetails/${lottery.waitlistId}") },

                            colors = CardDefaults.cardColors(
                                containerColor = buttonColor,
                                contentColor = backgroundColor
                            )

                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(lottery.lotteryName, fontSize = 18.sp)
                                Text(campsiteName)
                                Text(text = "   Draw On: $regEndDate")
                                if (!isHost) {
                                    Text(text = "   Co-listed (view only)", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

    }

}

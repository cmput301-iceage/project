package com.example.campsitelottery

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.campsitelottery.ui.theme.EmptyState
import com.example.campsitelottery.ui.theme.ScreenHeader
import com.example.campsitelottery.ui.theme.SectionHeader
import java.util.Date
import java.util.concurrent.atomic.AtomicBoolean

/** A winning invitation must be carried through navigation, not inferred from a global user. */
fun bookingRoute(waitlistId: String): String = "booking/${Uri.encode(waitlistId)}"

/**
 * Winner booking: choose an included campsite and available nights, review its
 * rules/policy, then confirm or explicitly decline the invitation.
 *
 * The injectable repository keeps UI tests and previews independent of live data.
 */
@Composable
fun BookingScreen(
    navController: NavController,
    waitlistId: String? = null,
    entrantId: String? = null,
    repository: BookingRepository = remember { FirestoreBookingRepository() },
) {

    val context = LocalContext.current
    val userId = entrantId ?: remember(context) { DeviceIdentity.getDeviceId(context) }
    var options by remember(waitlistId, userId, repository) { mutableStateOf<BookingOptions?>(null) }
    var loading by remember(waitlistId, userId, repository) { mutableStateOf(true) }
    var busy by remember(waitlistId, userId, repository) { mutableStateOf(false) }
    var error by remember(waitlistId, userId, repository) { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var selectedId by remember(waitlistId, userId) { mutableStateOf<String?>(null) }
    var checkInText by remember(waitlistId, userId) { mutableStateOf("") }
    var checkOutText by remember(waitlistId, userId) { mutableStateOf("") }
    var declined by remember(waitlistId, userId) { mutableStateOf(false) }
    var askDecline by remember { mutableStateOf(false) }
    val active = remember(waitlistId, userId, repository) { AtomicBoolean(true) }


    DisposableEffect(waitlistId, userId, repository, refresh) {
        var currentLoad = true
        active.set(true)
        loading = true
        error = null
        options = null
        if (waitlistId.isNullOrBlank()) {
            loading = false
            error = "Open a winning invitation from My lotteries to choose a reservation."
        } else {
            repository.load(waitlistId, userId, { result ->
                if (currentLoad) {
                    options = result
                    selectedId = selectedId?.takeIf { id -> result.campsites.any { it.campsiteId == id } }
                        ?: result.campsites.firstOrNull()?.campsiteId
                    loading = false
                }
            }, { failure ->
                if (currentLoad) {
                    error = failure.message ?: "Could not load booking options."
                    loading = false
                }
            })
        }
        onDispose { currentLoad = false; active.set(false) }
    }

    val selected = options?.campsites?.firstOrNull { it.campsiteId == selectedId }
    var consent by remember(selectedId, selected?.rules, selected?.cancellationPolicy, selected?.pricePerNight) {
        mutableStateOf(false)
    }
    val checkIn = BookingPolicy.parse(checkInText)
    val checkOut = BookingPolicy.parse(checkOutText)
    val nights = if (checkIn != null && checkOut != null)
        runCatching { BookingPolicy.nights(checkIn, checkOut) }.getOrNull() else null
    val existing = options?.reservation

    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
    ) {
        ScreenHeader(
            title = "Book your winning invitation",
            navigation = {
                TextButton(
                    onClick = { navController.popBackStack() },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("toBackButton"),
                ) { Text("Back") }
            },
        )
        Spacer(Modifier.height(16.dp))
        error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.testTag("bookingError"),
            )
            Spacer(Modifier.height(8.dp))
        }

        when {
            loading -> CircularProgressIndicator(Modifier.testTag("bookingLoading"))
            declined -> {
                Text(
                    "Invitation declined",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.testTag("declineConfirmation"),
                )
                Spacer(Modifier.height(4.dp))
                Text("You will not reserve a campsite through this invitation.", style = MaterialTheme.typography.bodyLarge)
            }
            existing != null -> {
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag("bookingConfirmation"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    if (existing.status == ReservationStatus.CONFIRMED) "Reservation confirmed"
                                    else "Reservation: ${existing.status}",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.primary,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text("Confirmation ID: ${existing.reservationId}", style = MaterialTheme.typography.bodyLarge)
                                Text("Campsite: ${existing.campsiteName.ifBlank {
                                    options?.campsites?.firstOrNull { it.campsiteId == existing.campsiteId }?.name
                                        ?: existing.campsiteId
                                }}", style = MaterialTheme.typography.bodyLarge)
                                Text("Check-in: ${existing.checkInDate?.let(BookingPolicy::format) ?: "—"}", style = MaterialTheme.typography.bodyLarge)
                                Text("Check-out: ${existing.checkOutDate?.let(BookingPolicy::format) ?: "—"}", style = MaterialTheme.typography.bodyLarge)
                                Text("Total: $${"%.2f".format(existing.totalPrice)}", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This invitation has been used. Cancellation does not create a second invitation.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { navController.navigate("reservation") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("View my reservations") }
            }
            options != null -> {
                val current = options!!
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag("bookingForm"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(current.waitlist.lotteryName, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(4.dp))
                        Text("Choose a campsite", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    }
                    current.campsites.forEach { site -> key(site.campsiteId) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .testTag("chooseCampsite_${site.campsiteId}")
                                .clip(MaterialTheme.shapes.medium)
                                .background(
                                    if (selectedId == site.campsiteId) colors.secondaryContainer
                                    else colors.surfaceContainerLow,
                                )
                                .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.medium)
                                .selectable(
                                    selected = selectedId == site.campsiteId, enabled = !busy,
                                    role = Role.RadioButton, onClick = { selectedId = site.campsiteId },
                                )
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 8.dp),
                        ) {
                            RadioButton(
                                selected = selectedId == site.campsiteId,
                                enabled = !busy,
                                onClick = null,
                            )
                            Text(
                                "${site.name} — $${"%.2f".format(site.pricePerNight)}/night",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selectedId == site.campsiteId) colors.onSecondaryContainer else colors.onSurface,
                            )
                        }
                    }
                    }
                    if (selected != null) {
                        val unavailable = current.unavailableNights[selected.campsiteId].orEmpty()
                        val first = current.waitlist.bookingStartDate?.let(BookingPolicy::day)
                        val last = current.waitlist.bookingEndDate?.let(BookingPolicy::day)
                        Column(Modifier.fillMaxWidth()) {
                            Text("Stay dates are calendar dates, not times. Checkout does not occupy a night.", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            if (first != null && last != null && first <= last) {
                                Text("Available stay period: ${BookingPolicy.format(Date(first))} through ${BookingPolicy.format(Date(last))} (inclusive nights)", style = MaterialTheme.typography.bodyMedium)
                                Text("Latest checkout: ${BookingPolicy.format(Date(last + BookingPolicy.DAY_MILLIS))}", style = MaterialTheme.typography.bodyMedium)
                            } else Text("This lottery has no valid stay period.", style = MaterialTheme.typography.bodyMedium)
                            val blocked = unavailable.sorted().filter {
                                first != null && last != null && it in first..last
                            }
                            Text(
                                if (blocked.isEmpty()) "No reserved nights in this period."
                                else "Unavailable nights: ${blocked.joinToString { BookingPolicy.format(Date(it)) }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (blocked.isEmpty()) colors.onSurfaceVariant else colors.tertiary,
                                modifier = Modifier.testTag("unavailableNights"),
                            )
                        }
                        Column(Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = checkInText, onValueChange = { checkInText = it },
                                label = { Text("Check-in (yyyy-MM-dd)") }, singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("bookingCheckIn"),
                            )
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = checkOutText, onValueChange = { checkOutText = it },
                                label = { Text("Check-out (yyyy-MM-dd)") }, singleLine = true,
                                shape = MaterialTheme.shapes.small,
                                enabled = !busy, modifier = Modifier.fillMaxWidth().testTag("bookingCheckOut"),
                            )
                            if (nights != null) {
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    "${nights.size} nights — total $${"%.2f".format(nights.size * selected.pricePerNight)}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                        Column(Modifier.fillMaxWidth()) {
                            SectionHeader("Campsite rules")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                selected.rules.ifBlank { "No additional campsite rules." },
                                Modifier.testTag("bookingRules"),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(16.dp))
                            SectionHeader("Cancellation policy")
                            Spacer(Modifier.height(8.dp))
                            Text(
                                selected.cancellationPolicy.ifBlank { "No additional cancellation policy." },
                                Modifier.testTag("bookingPolicy"),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().testTag("bookingConsent")
                                    .toggleable(
                                        value = consent, enabled = !busy, role = Role.Checkbox,
                                        onValueChange = { consent = it },
                                    )
                                    .heightIn(min = 48.dp),
                            ) {
                                Checkbox(
                                    checked = consent, onCheckedChange = null, enabled = !busy,
                                )
                                Text(
                                    "I have read and accept the campsite rules and cancellation policy.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                        Column(Modifier.fillMaxWidth()) {
                            Button(
                                enabled = !busy && consent && nights != null,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("confirmBooking"),
                                onClick = {
                                    val request = BookingRequest(
                                        waitlistId = waitlistId!!, entrantId = userId,
                                        campsiteId = selected.campsiteId, checkIn = checkIn!!, checkOut = checkOut!!,
                                        rulesAccepted = consent, acceptedRules = selected.rules,
                                        acceptedCancellationPolicy = selected.cancellationPolicy,
                                        pricePerNight = selected.pricePerNight,
                                    )
                                    val invalid = runCatching {
                                        BookingPolicy.validate(request, current.waitlist, selected, unavailable, Date())
                                    }.exceptionOrNull()
                                    if (invalid != null) error = invalid.message
                                    else {
                                        busy = true
                                        error = null
                                        repository.confirm(request, { saved ->
                                            if (active.get()) { options = current.copy(reservation = saved); busy = false }
                                        }, { failure ->
                                            if (active.get()) { error = failure.message ?: "Could not confirm reservation."; busy = false }
                                        })
                                    }
                                },
                            ) { Text(if (busy) "Saving..." else "Confirm reservation") }
                        }
                    } else EmptyState("No campsites are available for this invitation.")
                    Column(Modifier.fillMaxWidth()) {
                        TextButton(enabled = !busy, onClick = { refresh++ }, modifier = Modifier.heightIn(min = 48.dp).testTag("refreshBooking")) {
                            Text("Refresh availability")
                        }
                        TextButton(
                            enabled = !busy, onClick = { askDecline = true },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = colors.error,
                                disabledContentColor = colors.onSurfaceVariant,
                            ),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("declineBooking"),
                        ) { Text("Decline invitation") }
                    }
                }
            }
            !waitlistId.isNullOrBlank() -> Button(
                onClick = { refresh++ },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("Retry") }
        }
    }
    if (askDecline) {
        AlertDialog(
            onDismissRequest = { if (!busy) askDecline = false },
            title = { Text("Decline this invitation?") },
            text = { Text("You will no longer be able to book through this lottery win.") },
            confirmButton = {
                Button(enabled = !busy, colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ), onClick = {
                    busy = true
                    repository.decline(waitlistId!!, userId, {
                        if (active.get()) { declined = true; busy = false; askDecline = false; error = null }
                    }, { failure ->
                        if (active.get()) { busy = false; askDecline = false; error = failure.message ?: "Could not decline invitation." }
                    })
                }, modifier = Modifier.testTag("confirmDecline")) { Text("Decline") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { askDecline = false }) { Text("Keep invitation") } },
        )
    }
}

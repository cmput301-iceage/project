/**
 * Purpose: Atomically create/update multi-campsite lottery listings with per-night
 *   campsite claims so overlapping publishes cannot race (US 02.04.08 review).
 * Role / Design Pattern: Repository Pattern; mirrors [FirestoreBookingRepository] claim writes.
 */
package com.example.campsitelottery

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import java.util.Date

private const val WAITLISTS = "waitlists"
private const val CAMPSITES = "campsites"
private const val LISTING_DAYS = "lotteryListingDays"

/**
 * Publishes or updates a waitlist after claiming each included campsite night.
 * Claims live at `campsites/{campsiteId}/lotteryListingDays/{yyyy-MM-dd}`.
 */
class FirestoreLotteryListingRepository(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
) {

    private val waitlists get() = db.collection(WAITLISTS)
    private val campsites get() = db.collection(CAMPSITES)

    /**
     * Creates a new lottery, or updates [waitlistId] when non-null.
     * Edits require [ownerId] to match the stored host.
     */
    fun save(
        waitlistId: String?,
        ownerId: String,
        campsiteIds: List<String>,
        lotteryName: String,
        registrationStartDate: Date,
        registrationEndDate: Date,
        bookingStartDate: Date,
        bookingEndDate: Date,
        numberOfWinnersToDraw: Int,
        maxWaitlistCapacity: Int?,
        onSuccess: () -> Unit,
        onFailure: (Exception) -> Unit,
    ) {
        try {
            check(ownerId.isNotBlank()) { "Missing owner." }
            val sites = campsiteIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            check(sites.isNotEmpty()) { "Select at least one campsite." }
            val nights = LotteryListingPolicy.inclusiveBookingNights(bookingStartDate, bookingEndDate)
            // Firestore transactions allow at most 500 writes; leave headroom for the waitlist doc.
            check(sites.size * nights.size + 1 <= 480) {
                "Too many campsite nights to claim in one save. Shorten the booking period or select fewer campsites."
            }

            val targetRef = if (waitlistId.isNullOrBlank()) {
                waitlists.document()
            } else {
                waitlists.document(waitlistId)
            }
            val ourId = targetRef.id
            val isEdit = !waitlistId.isNullOrBlank()

            val newClaims = sites.flatMap { siteId ->
                nights.map { night -> claimRef(siteId, night) to siteId }
            }

            db.runTransaction { tx ->
                val existingSnap = if (isEdit) tx.get(targetRef) else null
                val previous = when {
                    !isEdit -> null
                    existingSnap == null || !existingSnap.exists() ->
                        error("This lottery no longer exists.")
                    else -> existingSnap.bookingWaitlist()
                        ?: existingSnap.toObject(Waitlist::class.java)
                        ?: error("This lottery's details couldn't be read.")
                }
                if (previous != null) {
                    LotteryListingPolicy.requireHost(previous, ownerId)
                }

                val oldClaims = if (previous?.bookingStartDate != null && previous.bookingEndDate != null) {
                    val oldNights = runCatching {
                        LotteryListingPolicy.inclusiveBookingNights(
                            previous.bookingStartDate!!,
                            previous.bookingEndDate!!,
                        )
                    }.getOrElse { emptyList() }
                    previous.campsiteIds.distinct().flatMap { siteId ->
                        oldNights.map { night -> claimRef(siteId, night) }
                    }
                } else {
                    emptyList()
                }

                // All reads before writes: new claims, then any foreign holders they point at,
                // then old claims (for safe delete).
                val newClaimSnaps = newClaims.map { (ref, _) -> tx.get(ref) }
                val foreignHolderIds = newClaimSnaps.mapNotNull { snap ->
                    if (!snap.exists()) return@mapNotNull null
                    val holder = snap.getString("waitlistId") ?: return@mapNotNull null
                    holder.takeIf { it != ourId && it.isNotBlank() }
                }.distinct()
                val holders = foreignHolderIds.associateWith { id ->
                    val doc = tx.get(waitlists.document(id))
                    if (!doc.exists()) null
                    else doc.bookingWaitlist() ?: doc.toObject(Waitlist::class.java)
                }
                oldClaims.forEach { tx.get(it) }

                newClaims.zip(newClaimSnaps).forEach { (pair, snap) ->
                    val siteId = pair.second
                    if (!snap.exists()) return@forEach
                    val holderId = snap.getString("waitlistId") ?: error(
                        "A listing claim is invalid. Contact the campsite owner."
                    )
                    if (holderId == ourId) return@forEach
                    val holder = holders[holderId]
                    if (holder != null && siteId in holder.campsiteIds) {
                        error(LotteryListingPolicy.conflictExplanation(holder))
                    }
                }

                val payload = hashMapOf<String, Any?>(
                    "campsiteIds" to sites,
                    "ownerId" to (previous?.ownerId ?: ownerId),
                    "lotteryName" to lotteryName.ifBlank { "Campsite Lottery" },
                    "registrationStartDate" to registrationStartDate,
                    "registrationEndDate" to registrationEndDate,
                    "bookingStartDate" to bookingStartDate,
                    "bookingEndDate" to bookingEndDate,
                    "numberOfWinnersToDraw" to numberOfWinnersToDraw,
                    "maxWaitlistCapacity" to maxWaitlistCapacity,
                )
                if (!isEdit) {
                    payload["isDrawn"] = false
                    payload["drawn"] = false
                    payload["joinedEntrantIds"] = emptyList<String>()
                    payload["selectedWinnerIds"] = emptyList<String>()
                    payload["declinedEntrantIds"] = emptyList<String>()
                    payload["bookedEntrantIds"] = emptyList<String>()
                }

                if (isEdit) {
                    tx.update(targetRef, payload)
                } else {
                    tx.set(targetRef, payload)
                }

                val newClaimPaths = newClaims.map { it.first.path }.toSet()
                oldClaims.forEach { ref ->
                    if (ref.path !in newClaimPaths) {
                        tx.delete(ref)
                    }
                }
                newClaims.forEach { (ref, _) ->
                    tx.set(ref, mapOf("waitlistId" to ourId), SetOptions.merge())
                }
                null
            }
                .addOnSuccessListener { onSuccess() }
                .addOnFailureListener { e ->
                    var cur: Throwable? = e
                    while (cur != null) {
                        if (cur is IllegalStateException && !cur.message.isNullOrBlank()) {
                            onFailure(IllegalStateException(cur.message))
                            return@addOnFailureListener
                        }
                        cur = cur.cause
                    }
                    onFailure(Exception(e.message ?: "Couldn't save the lottery.", e))
                }
        } catch (e: Exception) {
            onFailure(e)
        }
    }

    private fun claimRef(campsiteId: String, nightMillis: Long): DocumentReference =
        campsites.document(campsiteId)
            .collection(LISTING_DAYS)
            .document(BookingPolicy.format(Date(nightMillis)))
}

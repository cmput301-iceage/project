/**
 * Purpose: Rules for listing multiple campsites (including other owners') in one lottery
 *   for a booking period, with overlap checks (US 02.04.08).
 * Role / Design Pattern: Pure domain policy, free of Firebase for unit testing.
 */
package com.example.campsitelottery

import java.util.Date

/**
 * Pure checks for multi-campsite lottery listing (US 02.04.08).
 * A campsite may be added when its booking window does not overlap another waitlist
 * that already includes that campsite.
 */
object LotteryListingPolicy {

    /**
     * True when two inclusive booking windows overlap (same night calendar as [BookingPolicy]).
     * Missing endpoints mean no usable window, so no overlap.
     */
    fun bookingWindowsOverlap(
        aStart: Date?,
        aEnd: Date?,
        bStart: Date?,
        bEnd: Date?,
    ): Boolean {
        if (aStart == null || aEnd == null || bStart == null || bEnd == null) return false
        val a0 = BookingPolicy.day(aStart)
        val a1 = BookingPolicy.day(aEnd)
        val b0 = BookingPolicy.day(bStart)
        val b1 = BookingPolicy.day(bEnd)
        if (a0 > a1 || b0 > b1) return false
        return a0 <= b1 && b0 <= a1
    }

    /** Inclusive booking window as `yyyy-MM-dd – yyyy-MM-dd`, or null if incomplete. */
    fun formatBookingPeriod(start: Date?, end: Date?): String? {
        if (start == null || end == null) return null
        return "${BookingPolicy.format(start)} – ${BookingPolicy.format(end)}"
    }

    /**
     * Existing lotteries that already list [campsiteId], optionally skipping [excludeWaitlistId].
     * Only entries with both booking dates set are included.
     */
    fun listedWaitlistsForCampsite(
        campsiteId: String,
        existing: List<Waitlist>,
        excludeWaitlistId: String? = null,
    ): List<Waitlist> =
        existing.filter { waitlist ->
            waitlist.waitlistId != excludeWaitlistId &&
                campsiteId in waitlist.campsiteIds &&
                waitlist.bookingStartDate != null &&
                waitlist.bookingEndDate != null
        }.sortedBy { it.bookingStartDate?.time ?: 0L }

    /**
     * Short availability line for the create-lottery campsite list, e.g.
     * `Availability: Jan 1 – Jan 10, 2030` or `Availability: open`.
     */
    fun availabilityLabel(
        campsiteId: String,
        existing: List<Waitlist>,
        excludeWaitlistId: String? = null,
    ): String {
        val periods = listedWaitlistsForCampsite(campsiteId, existing, excludeWaitlistId)
            .mapNotNull { wl -> formatBookingPeriod(wl.bookingStartDate, wl.bookingEndDate) }
        return if (periods.isEmpty()) {
            "Availability: open"
        } else {
            "Availability: ${periods.joinToString("; ")}"
        }
    }

    /**
     * User-facing conflict text including the blocking lottery's dates and what would work.
     */
    fun conflictExplanation(conflict: Waitlist): String {
        val name = conflict.lotteryName.ifBlank { "another lottery" }
        val period = formatBookingPeriod(conflict.bookingStartDate, conflict.bookingEndDate)
            ?: "unknown dates"
        val hint = datesThatWorkHint(conflict.bookingStartDate, conflict.bookingEndDate)
        return "Already in \"$name\" ($period). $hint"
    }

    /**
     * Hint for a non-overlapping booking window relative to an occupied period.
     * Example: `Use dates ending before 2030-01-01, or starting 2030-01-11.`
     */
    fun datesThatWorkHint(occupiedStart: Date?, occupiedEnd: Date?): String {
        val start = occupiedStart?.let { BookingPolicy.format(it) }
        val dayAfterEnd = occupiedEnd?.let {
            BookingPolicy.format(Date(BookingPolicy.day(it) + BookingPolicy.DAY_MILLIS))
        }
        return when {
            start != null && dayAfterEnd != null ->
                "For this campsite, use dates ending before $start, or starting $dayAfterEnd."
            start != null -> "For this campsite, use dates ending before $start."
            dayAfterEnd != null -> "For this campsite, use dates starting $dayAfterEnd."
            else -> "Choose a booking window that does not overlap that lottery."
        }
    }

    /**
     * Existing waitlist that already includes [campsiteId] with a booking window overlapping
     * [proposedStart]–[proposedEnd], or null if the campsite is free for that period.
     * [excludeWaitlistId] skips the lottery being edited.
     */
    fun conflictingWaitlist(
        campsiteId: String,
        proposedStart: Date?,
        proposedEnd: Date?,
        existing: List<Waitlist>,
        excludeWaitlistId: String? = null,
    ): Waitlist? {
        if (campsiteId.isBlank() || proposedStart == null || proposedEnd == null) return null
        return existing.firstOrNull { waitlist ->
            waitlist.waitlistId != excludeWaitlistId &&
                campsiteId in waitlist.campsiteIds &&
                bookingWindowsOverlap(
                    proposedStart,
                    proposedEnd,
                    waitlist.bookingStartDate,
                    waitlist.bookingEndDate,
                )
        }
    }

    /** True when [campsiteId] can be listed for the proposed booking period. */
    fun canListCampsite(
        campsiteId: String,
        proposedStart: Date?,
        proposedEnd: Date?,
        existing: List<Waitlist>,
        excludeWaitlistId: String? = null,
    ): Boolean = conflictingWaitlist(
        campsiteId, proposedStart, proposedEnd, existing, excludeWaitlistId,
    ) == null

    /**
     * Inclusive booking nights for a lottery stay window (start and end nights both count).
     * Used for per-night listing claims that make create/edit atomic.
     */
    fun inclusiveBookingNights(start: Date, end: Date): List<Long> {
        val first = BookingPolicy.day(start)
        val last = BookingPolicy.day(end)
        check(first <= last) { "Booking end must be on or after booking start." }
        val count = ((last - first) / BookingPolicy.DAY_MILLIS) + 1
        check(count in 1..BookingPolicy.MAX_NIGHTS.toLong()) {
            "Choose a booking period of at most ${BookingPolicy.MAX_NIGHTS} nights."
        }
        return List(count.toInt()) { first + it * BookingPolicy.DAY_MILLIS }
    }

    /** Ensures [actorId] is the lottery host before edits. */
    fun requireHost(waitlist: Waitlist, actorId: String) {
        check(actorId.isNotBlank() && waitlist.ownerId == actorId) {
            "Only the lottery host can edit this lottery."
        }
    }

    /**
     * Validates selected campsites for publish. Throws [IllegalStateException] with a
     * user-facing message when a selection conflicts or the period is incomplete.
     */
    fun requireCanPublish(
        selectedCampsiteIds: Collection<String>,
        proposedStart: Date?,
        proposedEnd: Date?,
        existing: List<Waitlist>,
        excludeWaitlistId: String? = null,
    ) {
        check(selectedCampsiteIds.isNotEmpty()) { "Select at least one campsite." }
        check(proposedStart != null && proposedEnd != null) {
            "Set a booking start and end date for the lottery period."
        }
        check(BookingPolicy.day(proposedStart) <= BookingPolicy.day(proposedEnd)) {
            "Booking end must be on or after booking start."
        }
        inclusiveBookingNights(proposedStart, proposedEnd)
        for (id in selectedCampsiteIds) {
            val conflict = conflictingWaitlist(
                id, proposedStart, proposedEnd, existing, excludeWaitlistId,
            ) ?: continue
            error(conflictExplanation(conflict))
        }
    }
}

package com.example.campsitelottery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LotteryListingPolicyTest {

    private fun date(text: String) = BookingPolicy.parse(text)!!

    private fun waitlist(
        id: String,
        campsites: List<String>,
        bookStart: String,
        bookEnd: String,
        name: String = id,
    ) = Waitlist(
        waitlistId = id,
        campsiteIds = campsites,
        lotteryName = name,
        bookingStartDate = date(bookStart),
        bookingEndDate = date(bookEnd),
    )

    @Test
    fun bookingWindowsOverlapOnSharedNights() {
        assertTrue(
            LotteryListingPolicy.bookingWindowsOverlap(
                date("2030-01-01"), date("2030-01-10"),
                date("2030-01-10"), date("2030-01-20"),
            )
        )
        assertTrue(
            LotteryListingPolicy.bookingWindowsOverlap(
                date("2030-01-05"), date("2030-01-08"),
                date("2030-01-01"), date("2030-01-10"),
            )
        )
        assertFalse(
            LotteryListingPolicy.bookingWindowsOverlap(
                date("2030-01-01"), date("2030-01-05"),
                date("2030-01-06"), date("2030-01-10"),
            )
        )
        assertFalse(
            LotteryListingPolicy.bookingWindowsOverlap(
                date("2030-01-01"), date("2030-01-05"),
                null, date("2030-01-10"),
            )
        )
    }

    @Test
    fun conflictingWaitlistIgnoresOtherCampsitesAndExcludedId() {
        val existing = listOf(
            waitlist("a", listOf("site1"), "2030-01-01", "2030-01-10", "Spring Pool"),
            waitlist("b", listOf("site2"), "2030-01-01", "2030-01-10"),
        )
        assertEquals(
            "a",
            LotteryListingPolicy.conflictingWaitlist(
                "site1", date("2030-01-05"), date("2030-01-08"), existing,
            )?.waitlistId,
        )
        assertNull(
            LotteryListingPolicy.conflictingWaitlist(
                "site2", date("2030-02-01"), date("2030-02-05"), existing,
            )
        )
        assertNull(
            LotteryListingPolicy.conflictingWaitlist(
                "site1", date("2030-01-05"), date("2030-01-08"), existing,
                excludeWaitlistId = "a",
            )
        )
        assertTrue(
            LotteryListingPolicy.canListCampsite(
                "site1", date("2030-02-01"), date("2030-02-05"), existing,
            )
        )
    }

    @Test
    fun requireCanPublishRejectsOverlapsAndEmptySelection() {
        val existing = listOf(
            waitlist("a", listOf("site1"), "2030-01-01", "2030-01-10", "Spring Pool"),
        )
        assertThrows(IllegalStateException::class.java) {
            LotteryListingPolicy.requireCanPublish(
                emptyList(), date("2030-02-01"), date("2030-02-05"), existing,
            )
        }
        assertThrows(IllegalStateException::class.java) {
            LotteryListingPolicy.requireCanPublish(
                listOf("site1"), null, date("2030-02-05"), existing,
            )
        }
        val ex = assertThrows(IllegalStateException::class.java) {
            LotteryListingPolicy.requireCanPublish(
                listOf("site1"), date("2030-01-05"), date("2030-01-08"), existing,
            )
        }
        assertTrue(ex.message!!.contains("Spring Pool"))
        assertTrue(ex.message!!.contains("2030-01-01"))
        assertTrue(ex.message!!.contains("2030-01-10"))
        assertTrue(ex.message!!.contains("2030-01-11"))
        LotteryListingPolicy.requireCanPublish(
            listOf("site1"), date("2030-02-01"), date("2030-02-05"), existing,
        )
    }

    @Test
    fun availabilityLabelListsExistingBookingWindows() {
        val existing = listOf(
            waitlist("a", listOf("site1"), "2030-01-01", "2030-01-10", "Spring Pool"),
            waitlist("b", listOf("site1"), "2030-03-01", "2030-03-05", "March"),
        )
        assertEquals("Availability: open", LotteryListingPolicy.availabilityLabel("free", existing))
        val label = LotteryListingPolicy.availabilityLabel("site1", existing)
        assertTrue(label.startsWith("Availability: "))
        assertTrue(label.contains("2030-01-01 – 2030-01-10"))
        assertTrue(label.contains("2030-03-01 – 2030-03-05"))
    }

    @Test
    fun conflictExplanationIncludesDatesThatWork() {
        val conflict = waitlist("a", listOf("site1"), "2030-01-01", "2030-01-10", "Spring Pool")
        val message = LotteryListingPolicy.conflictExplanation(conflict)
        assertTrue(message.contains("Spring Pool"))
        assertTrue(message.contains("2030-01-01 – 2030-01-10"))
        assertTrue(message.contains("ending before 2030-01-01"))
        assertTrue(message.contains("starting 2030-01-11"))
    }

    @Test
    fun inclusiveBookingNightsIncludeBothEnds() {
        assertEquals(
            listOf(date("2030-01-01").time, date("2030-01-02").time, date("2030-01-03").time),
            LotteryListingPolicy.inclusiveBookingNights(date("2030-01-01"), date("2030-01-03")),
        )
    }

    @Test
    fun requireHostRejectsNonOwners() {
        val wl = waitlist("a", listOf("site1"), "2030-01-01", "2030-01-10").copy(ownerId = "host")
        LotteryListingPolicy.requireHost(wl, "host")
        assertThrows(IllegalStateException::class.java) {
            LotteryListingPolicy.requireHost(wl, "other")
        }
    }
}

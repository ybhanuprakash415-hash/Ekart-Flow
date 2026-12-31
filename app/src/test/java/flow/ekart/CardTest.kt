package flow.ekart

import org.junit.Assert.assertEquals
import org.junit.Test

class CardTest {
    @Test
    fun dispatchKeepsFullOriginalDescription() {
        val parcel = Parcel("TEST123", events = listOf(Event(100, "Dispatched to sorting hub")))
        assertEquals("In transit", parcel.cardTitle())
        assertEquals("Dispatched to sorting hub", parcel.latest?.headline)
    }

    @Test
    fun noVerifiedDataDoesNotImplyTransit() {
        assertEquals("Awaiting verification", Parcel("TEST123").cardTitle())
    }

    @Test
    fun preservesExceptionsAndCompletion() {
        for (status in
            listOf("Delivered", "Delayed", "Dispatched but delayed", "Dispatched for return", "Out for delivery")) {
            assertEquals(status, Parcel("TEST123", events = listOf(Event(100, status))).cardTitle())
        }
    }
}

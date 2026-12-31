package flow.ekart

import java.util.zip.ZipInputStream
import kotlinx.serialization.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class TrackerTest {
    val id = "TEST1234"
    val first = Event(100, "Shipment Created", "A")
    val second = Event(200, "Out for delivery", "B")
    val result = ResultData(listOf(second, first), 300)
    val raw = codec.encodeToString(mapOf(id to result))
    val baseline = Parcel(id).merge(result, 10).first

    @Test
    fun validate() {
        assertTrue(valid(id))
        assertFalse(valid("../foo"))
        assertFalse(valid(""))
    }

    @Test
    fun wrongId() {
        assertTrue(runCatching { parse("OTHER", raw) }.isFailure)
    }

    @Test
    fun malformed() {
        for (s in
            listOf(
                "{}",
                "<html>",
                "null",
                """{"TEST1234":{"shipmentTrackingDetails":[]}}""",
            )) assertTrue(runCatching { parse(id, s) }.isFailure)
    }

    @Test
    fun order() {
        assertEquals(
            result,
            parse(
                id,
                codec.encodeToString(mapOf(id to ResultData(listOf(first, second, first), 300))),
            ),
        )
    }

    @Test
    fun baselineIsSilent() {
        assertTrue(Parcel(id).merge(result, 1).second.isEmpty())
    }

    @Test
    fun unchanged() {
        assertTrue(baseline.merge(result, 2).second.isEmpty())
    }

    @Test
    fun arrivalAndEta() {
        val changed = ResultData(listOf(second.copy(city = "C"), second, first), 400)
        val (p, a) = baseline.merge(changed, 12)
        assertEquals(2, a.size)
        assertTrue(a.last().etaChanged)
        assertTrue(p.merge(changed, 14).second.isEmpty())
    }

    @Test
    fun delivery() {
        val p = baseline.merge(ResultData(listOf(Event(400, "Delivered"))), 20).first
        assertTrue(p.stopped(Prefs()))
        assertFalse(p.stopped(Prefs(smart = false)))
        assertFalse(baseline.copy(events = listOf(Event(400, "Not delivered"))).stopped(Prefs()))
    }

    @Test
    fun states() {
        assertTrue(baseline.state(Prefs(), 10, "").endsWith("LIVE"))
        assertTrue(baseline.state(Prefs(), 400000, "").endsWith("CACHED"))
        assertTrue(baseline.copy(error = "HTTP 500").state(Prefs(), 12, "").endsWith("CACHED"))
        assertTrue(baseline.state(Prefs(), 12, id).endsWith("CHECKING"))
        assertTrue(Parcel(id, error = "HTTP 403").state(Prefs(), 12, "").endsWith("OFFLINE"))
    }

    @Test
    fun schedule() {
        assertEquals(300010L, baseline.next(Prefs()))
        assertEquals(700000L, baseline.copy(limit = 700000).next(Prefs(minutes = 10)))
    }

    @Test
    fun restart() {
        val saved = Ledger(listOf(baseline, Parcel("OTHER1", paused = true)))
        val restored = codec.decodeFromString<Ledger>(codec.encodeToString(saved))
        assertEquals(saved, restored)
        assertTrue(restored.parcels.first().merge(result, 22).second.isEmpty())
    }

    @Test
    fun throttle() {
        assertEquals(3000L, retryAfter("3", 0))
        assertEquals(1000L, retryAfter("Thu, 01 Jan 1970 00:00:01 GMT", 0))
    }

    private fun scripted(vararg codes: Int): Tracking {
        val responses = codes.iterator()
        return Tracking(
            OkHttpClient.Builder().addInterceptor { chain ->
                val r = chain.request()
                val get = r.method == "GET"
                if (!get) assertEquals("public", r.header("csrf-token"))
                val code = if (get) 200 else responses.nextInt()
                Response.Builder()
                    .request(r)
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message("test")
                    .header("Retry-After", if (code == 429) "120" else "0")
                    .body(
                        (if (get) """<meta name="csrf-token" content="public">""" else raw)
                            .toResponseBody()
                    )
                    .build()
            }
        )
    }

    @Test
    fun renewal() {
        val client = scripted(205, 200)
        assertEquals(result, client.fetch(id))
        assertEquals(1, client.renewals)
    }

    @Test
    fun failures() {
        for (code in listOf(403, 429, 500)) {
            val client = scripted(code)
            assertTrue(runCatching { client.fetch(id) }.isFailure)
            assertEquals(code, client.http)
            if (code == 429) assertEquals(120000L, client.delayMs)
        }
    }

    @Test
    fun export() {
        val r = Report(10, "test", endpoint, emptyMap(), emptyList(), emptyList())
        assertFalse(r.plain().contains(id))
        assertEquals(r, codec.decodeFromString<Report>(String(r.bytes("json"))))
        ZipInputStream(r.bytes("zip").inputStream()).use {
            assertEquals("report.json", it.nextEntry.name)
            assertEquals("report.txt", it.nextEntry.name)
        }
    }

    @Test
    fun liveWhenRequested() {
        val requested = System.getenv("EKART_TEST_ID") ?: return
        val client = Tracking()
        val response = client.fetch(requested)
        println("HTTP ${client.http}, verified events ${response.shipmentTrackingDetails.size}")
        assertTrue(response.shipmentTrackingDetails.isNotEmpty())
    }
 @Test fun batchIds(){
  assertEquals(listOf("TEST12","ABC345","DEF567"), trackingIds("test12, ABC345\ntest12;def567 "))
 }
 @Test fun clearOnlyDelivered(){
  val done=baseline.copy(id="DONE123",events=listOf(Event(200,"Delivered")))
  val a=Alert(id,"","",second,300)
  val l=Ledger(listOf(done,baseline),listOf(a,a.copy(id=done.id))).clearDelivered()
  assertEquals(listOf(baseline),l.parcels)
  assertEquals(listOf(a),l.alerts)
 }
 @Test fun failedAttempt(){
  val e=Event(500,"Unsuccessful Undelivered. (Rescheduled to: __dd-mm-yy__)")
  val r=baseline.copy(events=listOf(e))
  assertEquals("Delivery attempt unsuccessful",e.headline)
  assertEquals(3,r.progressStage())
  assertEquals("New delivery date pending",r.deliveryText(600))
  assertFalse(r.stopped(Prefs()))
 }
}

package flow.ekart

import androidx.room.*
import kotlinx.serialization.*

@Serializable
data class Parcel(
    val id: String,
    val name: String = "",
    val events: List<Event> = emptyList(),
    val eta: Long? = null,
    val success: Long = 0,
    val checked: Long = 0,
    val error: String = "",
    val retries: Int = 0,
    val limit: Long = 0,
    val paused: Boolean = false,
) {
    val latest
        get() = events.firstOrNull()

    fun stopped(p: Prefs) = paused || p.smart && latest?.icon == "🏡"

    fun next(p: Prefs) = maxOf(limit, checked + p.minutes * 60000L)

    fun state(p: Prefs, time: Long, busy: String) =
        when {
            id == busy -> "🔵 CHECKING"
            stopped(p) -> "⚪ STOPPED"
            success > 0 && (error.isNotEmpty() || time > next(p) + 60000) -> "🟠 CACHED"
            success > 0 -> "🟢 LIVE"
            error.startsWith("No valid") || error.isEmpty() -> "🟠 UNVERIFIED"
            else -> "🔴 OFFLINE"
        }

    fun merge(data: ResultData, time: Long): Pair<Parcel, List<Alert>> {
        val fresh = data.shipmentTrackingDetails.filterNot { it in events }.reversed()
        var previous = latest?.status.orEmpty()
        val updates = mutableListOf<Alert>()
        if (success > 0) {
            fresh.forEach {
                updates += Alert(id, name, previous, it, time)
                previous = it.status
            }
            if (eta != data.expectedDeliveryDate)
                updates +=
                    Alert(
                        id,
                        name,
                        previous,
                        data.shipmentTrackingDetails.first(),
                        time,
                        true,
                        data.expectedDeliveryDate,
                    )
        }
        return copy(
            events =
                (data.shipmentTrackingDetails + events).distinct().sortedByDescending { it.date },
            eta = data.expectedDeliveryDate,
            success = time,
            checked = time,
            error = "",
            retries = 0,
            limit = 0,
        ) to updates
    }
}

@Serializable
data class Alert(
    val id: String,
    val name: String,
    val previous: String,
    val event: Event,
    val time: Long,
    val etaChanged: Boolean = false,
    val eta: Long? = null,
    val read: Boolean = false,
    val sent: Boolean = false,
)

@Serializable
data class Prefs(
    val enabled: Boolean = true,
    val minutes: Int = 5,
    val notices: Boolean = true,
    val smart: Boolean = true,
    val motion: Boolean = true,
    val theme: String = "System",
    val retention: Int = 100,
)

@Serializable
data class Log(
    val time: Long,
    val http: Int,
    val latency: Long,
    val outcome: String,
    val session: String,
    val renewals: Int,
    val retries: Int,
    val trace: String,
)

@Serializable
data class Ledger(
    val parcels: List<Parcel> = emptyList(),
    val alerts: List<Alert> = emptyList(),
    val logs: List<Log> = emptyList(),
    val ok: Int = 0,
    val failed: Int = 0,
    val sent: Int = 0,
    val sync: Long = 0,
    val blockedUntil: Long = 0,
    val lastWorker: Long = 0,
)

@Entity data class Snapshot(@PrimaryKey val position: Int, val body: String)

@Dao
abstract class Records {
    @Query("SELECT body FROM Snapshot ORDER BY position") abstract suspend fun parts(): List<String>

    @Query("DELETE FROM Snapshot") abstract suspend fun clear()

    @Insert abstract suspend fun insert(rows: List<Snapshot>)

    @Transaction
    open suspend fun write(body: String) {
        clear()
        // Keep Room reads well below the Android cursor window limit.
        val rows = mutableListOf<Snapshot>()
        var start = 0
        while (start < body.length) {
            var end = minOf(body.length, start + 100000)
            if (body[end - 1].isHighSurrogate() && end < body.length) end--
            rows += Snapshot(rows.size, body.substring(start, end))
            start = end
        }
        insert(rows)
    }
}

@androidx.room.Database(entities = [Snapshot::class], version = 2, exportSchema = false)
abstract class Database : RoomDatabase() {
    abstract fun records(): Records

    companion object {
        val migration =
            object : androidx.room.migration.Migration(1, 2) {
                override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE updated (position INTEGER NOT NULL PRIMARY KEY,body TEXT NOT NULL)"
                    )
                    db.execSQL("INSERT INTO updated SELECT 0,body FROM Snapshot LIMIT 1")
                    db.execSQL("DROP TABLE Snapshot")
                    db.execSQL("ALTER TABLE updated RENAME TO Snapshot")
                }
            }
    }
}

fun trackingIds(input: String) =
    input.uppercase().split(Regex("""[\s,;]+""")).filter { it.isNotBlank() }.distinct()

fun Ledger.clearDelivered(): Ledger {
    val done = parcels.filter { it.latest?.icon == "🏡" }.map { it.id }.toSet()
    return copy(
        parcels = parcels.filterNot { it.id in done },
        alerts = alerts.filterNot { it.id in done },
    )
}

val Event.attemptFailed
    get() =
        Regex(
                "unsuccessful undelivered|delivery attempt failed|failed delivery|delivery unsuccessful",
                RegexOption.IGNORE_CASE,
            )
            .containsMatchIn(status)
val Event.missingDate
    get() =
        Regex("""(?i)rescheduled\s+to\s*:\s*_*dd[-/]mm[-/]yy(?:yy)?_*""").containsMatchIn(status)
val Event.headline
    get() = if (attemptFailed && missingDate) "Delivery attempt unsuccessful" else status

fun Parcel.deliveryText(time: Long): String? {
    if (latest?.icon == "🏡") return null
    if (eta != null && eta >= time && eta >= (latest?.date ?: 0))
        return "Estimated delivery • ${stamp(eta)}"
    if (latest?.missingDate == true) return "New delivery date pending"
    return if (eta != null) "Updated estimate pending" else null
}

fun Parcel.progressStage(): Int {
    if (latest?.icon == "🏡") return 4
    return events.maxOfOrNull {
        when {
            it.icon == "🛵" || it.attemptFailed -> 3
            it.icon == "🚚" || it.icon == "📍" -> 2
            it.icon == "🏭" -> 1
            else -> 0
        }
    } ?: 0
}

fun Parcel.cardTitle(): String {
    val event = latest ?: return "Awaiting verification"
    return if (event.status.startsWith("Dispatched", true) && event.icon == "🚚") "In transit"
    else event.headline
}

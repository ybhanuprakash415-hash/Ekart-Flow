package flow.ekart

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

const val site = "https://ekartlogistics.com"
const val endpoint = "$site/ekartlogistics-web-routes-api/ekartlogistics-web-proxy/trackings/v2"

fun page(id: String) = "$site/ekartlogistics-web/shipmenttrack/$id"

fun valid(id: String) = id.matches(Regex("[A-Z0-9]{5,40}"))

fun now() = System.currentTimeMillis()

@Serializable
data class Event(val date: Long, val statusDetails: String, val city: String? = null) {
    val status
        get() = statusDetails

    val icon
        get() =
            when {
                status.equals("Delivered", true) -> "🏡"
                "return" in status.lowercase() -> "↩️"
                Regex("delay|exception|failed|undeliver|cancel|unsuccess", RegexOption.IGNORE_CASE)
                    .containsMatchIn(status) -> "⚠️"
                status.contains("out for delivery", true) -> "🛵"
                status.startsWith("Dispatched", true) -> "🚚"
                status.contains("created", true) -> "📝"
                status.contains("pick", true) -> "📦"
                status.contains("destination", true) -> "📍"
                status.contains("received", true) || status.contains("sort", true) -> "🏭"
                else -> "🚚"
            }
}

@Serializable
data class ResultData(
    val shipmentTrackingDetails: List<Event>,
    val expectedDeliveryDate: Long? = null,
)

val codec = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun parse(id: String, body: String): ResultData {
    val data =
        codec.decodeFromString<Map<String, ResultData?>>(body)[id] ?: error("No matching record")
    val events = data.shipmentTrackingDetails.distinct().sortedByDescending { it.date }
    require(events.isNotEmpty() && events.all { it.date > 0 && it.status.isNotBlank() })
    return ResultData(events, data.expectedDeliveryDate?.takeIf { it > 0 })
}

fun retryAfter(value: String?, time: Long): Long =
    value?.toLongOrNull()?.coerceIn(0, Long.MAX_VALUE / 2000)?.times(1000)
        ?: runCatching {
                ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli() - time
            }
            .getOrDefault(0L)

class Tracking(builder: OkHttpClient.Builder = OkHttpClient.Builder()) {
    private val jar = mutableMapOf<String, Cookie>()
    private val client =
        builder
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .cookieJar(
                object : CookieJar {
                    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                        cookies.forEach { jar[it.name] = it }
                    }

                    override fun loadForRequest(url: HttpUrl) =
                        jar.values.filter { it.matches(url) && it.expiresAt > now() }
                }
            )
            .build()
    private var token = ""
    var http = 0
    var delayMs = 0L
    var session = "Idle"
    var issue = ""
    var renewals = 0

    fun fetch(id: String): ResultData {
        http = 0
        delayMs = 0
        require(valid(id))
        issue = "Network failure"
        renewals = 0
        repeat(2) { attempt ->
            if (token.isEmpty()) {
                jar.clear()
                session = if (attempt == 0) "Opening session" else "Renewing session"
                client.newCall(Request.Builder().url(page(id)).build()).execute().use {
                    http = it.code
                    delayMs = retryAfter(it.header("Retry-After"), now())
                    issue = "Session HTTP $http"
                    check(it.isSuccessful)
                    issue = "Session token unavailable"
                    token =
                        Regex("""name=["']csrf-token["']\s+content=["']([^"']+)""")
                            .find(it.body!!.string())!!
                            .groupValues[1]
                    session = "Public session obtained"
                }
            }
            issue = "Network failure"
            http = 0
            session = "Public session active"
            val request =
                Request.Builder()
                    .url(endpoint)
                    .header("csrf-token", token)
                    .header("Referer", page(id))
                    .header("Origin", site)
                    .post(
                        codec
                            .encodeToString(mapOf("tracking_ids" to id))
                            .toRequestBody("application/json".toMediaType())
                    )
                    .build()
            client.newCall(request).execute().use {
                http = it.code
                delayMs = retryAfter(it.header("Retry-After"), now())
                if (http == 205 || http == 401) {
                    token = ""
                    session = "Expired"
                    issue = "Session expired"
                    if (attempt == 0 && delayMs <= 0) {
                        renewals++
                        return@repeat
                    }
                    error(issue)
                }
                issue = "HTTP $http"
                check(http == 200)
                issue = "No valid events for this ID"
                val parsed = parse(id, it.body!!.string())
                session = "Verified"
                issue = ""
                return parsed
            }
        }
        error(issue)
    }
}

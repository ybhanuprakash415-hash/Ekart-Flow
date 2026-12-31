package flow.ekart

import android.content.*
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import java.io.*
import java.util.zip.*
import kotlinx.coroutines.*
import kotlinx.serialization.*
import kotlinx.serialization.json.Json

fun backgroundInfo(p: Prefs) =
    if (p.enabled)
        "While visible • every ${p.minutes} min. Background • WorkManager every ${maxOf(15,p.minutes)} min or later, subject to Android and network availability."
    else "Automatic checks disabled. Manual refresh available."

@Composable
fun SettingsScreen(
    app: FlowApp,
    p: Prefs,
    seconds: Long?,
    go: (String) -> Unit,
    permission: () -> Unit,
) {
    val work by app.worker.collectAsState()
    Heading("Settings", "Your tracking preferences.")
    Panel(colors = listOf(Color(0xFF2364D5), Color(0xFF649BFA))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Automatic monitoring", 15, Color.White, true)
                Label("${p.minutes} minutes", 25, Color.White, true)
                Label(if (p.enabled) "🟢 Enabled" else "⚪ Disabled", 14, Color.White)
            }
            Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    { ((seconds ?: 0L) / (60f * p.minutes)).coerceIn(0f, 1f) },
                    Modifier.fillMaxSize(),
                    Color.White,
                    4.dp,
                    Color.White.copy(.24f),
                )
                FloatIcon("⏱️", 43)
            }
        }
        Label(
            if (seconds == null) "No active schedule"
            else "Next foreground check in ${seconds/60}m ${seconds%60}s",
            12,
            Color.White,
        )
    }
    Label("Background • $work",13,muted)
    Label("Tracking & alerts", 17, bold = true)
    Panel {
        Setting("📡", "Background monitoring", "Automatic shipment checks", p.enabled) {
            app.save(p.copy(enabled = !p.enabled))
        }
        Setting("⏱️", "Check interval", "Every ${p.minutes} minutes") { go("Interval") }
        Setting(
            "🔔",
            "Notifications",
            if (p.notices && !app.allowed()) "Blocked by Android" else "New shipment events",
            p.notices,
        ) {
            if (!p.notices) permission()
            app.save(p.copy(notices = !p.notices))
        }
        Setting("🏁", "Smart completion", "Stop after delivery", p.smart) {
            app.save(p.copy(smart = !p.smart))
        }
    }
    Label("Appearance & support", 17, bold = true)
    Panel {
        Setting("✨", "Animations", "Fluid motion effects", p.motion) {
            app.save(p.copy(motion = !p.motion))
        }
        Setting("🎨", "Appearance", p.theme) { go("Appearance") }
        Setting("🩺", "Diagnostics & logs", "Connection health and reports") { go("Diagnostics") }
        Setting("🔋", "Battery & background", "Service reliability") { go("Battery") }
        Setting("ℹ️", "About", "Version and application information") { go("About") }
    }
}

@kotlinx.serialization.Serializable data class NoticeLog(val recorded: Long, val posted: Boolean, val etaChange: Boolean)

@kotlinx.serialization.Serializable
data class Report(
    val created: Long,
    val device: String,
    val url: String,
    val checks: Map<String, String>,
    val logs: List<Log>,
    val notifications: List<NoticeLog>,
) {
    fun plain() = buildString {
        appendLine("Ekart Flow • ${stamp(created)} • $device")
        appendLine(url)
        checks.forEach { (k, v) -> appendLine("$k • $v") }
        logs.forEach { appendLine(it) }
        notifications.forEach { appendLine(it) }
    }

    fun bytes(format: String): ByteArray {
        if (format == "txt") return plain().toByteArray()
        val json = Json { prettyPrint = true }.encodeToString(this).toByteArray()
        if (format == "json") return json
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, body) in
                mapOf("report.json" to json, "report.txt" to plain().toByteArray())) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(body)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}

@Composable
fun Diagnostics(
    app: FlowApp,
    l: Ledger,
    p: Prefs,
    due: Long?,
    busy: String,
    permission: () -> Unit,
) {
    val ctx = LocalContext.current
    val work by app.worker.collectAsState()
    val health by app.health.collectAsState()
    val last = l.logs.firstOrNull()
    val state =
        when {
            busy != "" -> "🔵 CHECKING"
            last == null -> "⚪ UNVERIFIED"
            last.retries > 0 -> "🔴 ${last.outcome}"
            now() - last.time > (p.minutes + 1) * 60000L -> "🟠 Last check successful"
            else -> "🟢 LIVE"
        }
    val rows =
        linkedMapOf(
            "🌐 API connection" to state,
            "📡 Background service" to
                (if (p.enabled) "$work • last run ${stamp(l.lastWorker)}" else "Disabled"),
            "⏱️ Check interval" to backgroundInfo(p),
            "⚡ Response time" to (last?.let { "${it.latency} ms" } ?: "—"),
            "✅ Successful checks" to l.ok.toString(),
            "❌ Failed checks" to l.failed.toString(),
            "🔔 Notifications sent" to
                "${l.sent} • " + (if (app.allowed() && p.notices) "Enabled" else "Blocked or off"),
            "🕒 Last successful sync" to stamp(l.sync),
            "⏳ Next scheduled check" to (due?.let { "Foreground • ${stamp(it)}" } ?: "None"),
            "🔋 Battery optimisation" to (if (app.optimized()) "Enabled" else "Exempt"),
            "📶 Network connection" to app.online(),
            "🍪 Session state" to (last?.session ?: "—"),
            "📊 HTTP status" to (last?.http?.takeIf { it > 0 }?.toString() ?: "—"),
            "🔄 Retry count" to (last?.retries?.toString() ?: "—"),
            "🗃️ Database health" to health,
            "📱 Android version" to Build.VERSION.RELEASE,
            "📦 App version" to BuildConfig.VERSION_NAME,
        )
    fun report() =
        Report(
            now(),
            Build.MANUFACTURER + " " + Build.MODEL,
            endpoint,
            rows,
            l.logs,
            l.alerts.map { NoticeLog(it.time, it.sent, it.etaChanged) },
        )
    var format by remember { mutableStateOf("txt") }
    var summary by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val output =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/octet-stream")
        ) { uri ->
            if (uri != null)
                scope.launch {
                    val r = report()
                    summary =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                    requireNotNull(ctx.contentResolver.openOutputStream(uri)).use {
                                        it.write(r.bytes(format))
                                    }
                                    "Saved • $uri"
                                }
                                .getOrElse { "Export failed • ${it.javaClass.simpleName}" }
                        }
                }
        }
    fun test(full: Boolean) {
        scope.launch {
            summary = "Checking…"
            withContext(Dispatchers.IO) {
                if (full) app.diagnose()
                val first = l.parcels.firstOrNull()
                if (first != null) app.runChecks(first.id, true)
            }
            summary =
                when {
                    l.parcels.isEmpty() -> "Add a shipment to test the API."
                    app.data.value.blockedUntil > now() ->
                        "Retry after " + stamp(app.data.value.blockedUntil)
                    else -> app.data.value.logs.firstOrNull()?.outcome.orEmpty()
                } + if (full) " • Database ${app.health.value} • ${app.online()}" else ""
        }
    }
    Heading("Diagnostics")
    Panel {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { FloatIcon("🩺") }
        Label("Connection health", 22, bold = true)
        Label(state)
        if (busy != "") LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    Panel {
        rows.forEach { (key, v) ->
            Label(key, 15, bold = true)
            Label(v, 13, muted)
            HorizontalDivider(color = muted.copy(.14f))
        }
    }
    if (summary != "") Panel { Label(summary) }
    Action("🩺 Run diagnostics", true, busy == "") { test(true) }
    Action("🌐 Test Ekart connection", enabled = busy == "") { test(false) }
    Action("🔔 Test notification") {
        permission()
        summary = if (app.notifyUpdate(null)) "Test posted" else "Check notification permission"
    }
    Action("🔄 Restart monitoring") {
        if (p.enabled) {
            app.schedule(restart=true)
            summary = "WorkManager update requested"
        } else app.save(p.copy(enabled = true))
    }
    Action("📋 Copy diagnostic report") { ctx.copyText(report().plain()) }
    IssueReport(l,p)
    Panel {
        Label("Report format", 16, bold = true)
        Row {
            listOf("txt", "json", "zip").forEach { f ->
                TextButton({ format = f }) {
                    Text((if (f == format) "🔵 " else "") + f.uppercase())
                }
            }
        }
        Label("Choose Downloads/EkartTracker/Diagnostics in the system file picker.", 13, muted)
        Action("📤 Export diagnostic report", true) { output.launch("Ekart-${now()}.$format") }
        Action("📨 Share report") {
            runCatching {
                    val file =
                        File(File(ctx.cacheDir, "reports").apply { mkdirs() }, "Ekart.$format")
                    file.writeBytes(report().bytes(format))
                    val uri = FileProvider.getUriForFile(ctx, "flow.ekart.files", file)
                    ctx.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).apply {
                                type = "application/octet-stream"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            },
                            "Share report",
                        )
                    )
                }
                .onFailure { ctx.message("Unable to share report") }
        }
        Setting("🗃️", "Keep ${p.retention} checks", "Tap to change log retention") {
            app.save(
                p.copy(
                    retention =
                        when (p.retention) {
                            100 -> 250
                            250 -> 25
                            else -> 100
                        }
                )
            )
        }
    }
    Action("🗑️ Clear logs") {
        app.edit { it.copy(logs = emptyList()) }
        summary = "Logs cleared"
    }
}

package flow.ekart

import android.animation.ValueAnimator
import android.app.Application
import android.content.*
import android.content.ClipboardManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.*
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class Model(app: Application) : AndroidViewModel(app) {
    val engine = app as FlowApp
    val route = MutableStateFlow("Home")

    fun open(id: String?) {
        if (id != null && valid(id)) route.value = id
    }

    fun back() {
        route.value =
            when (route.value) {
                "Interval",
                "Appearance",
                "Diagnostics",
                "About",
                "Battery" -> "Settings"
                else -> "Home"
            }
    }
}

class MainActivity : ComponentActivity() {
    val model by viewModels<Model>()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        model.open(intent.getStringExtra("id"))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        if (state == null) model.open(intent.getStringExtra("id"))
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val cm = getSystemService(ConnectivityManager::class.java)
                val callback =
                    object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            launch(Dispatchers.IO) { model.engine.runChecks() }
                        }
                    }
                cm.registerDefaultNetworkCallback(callback)
                try {
                    while (isActive) {
                        withContext(Dispatchers.IO) { model.engine.runChecks() }
                        delay(5000)
                    }
                } finally {
                    cm.unregisterNetworkCallback(callback)
                }
            }
        }
        setContent { App(model) }
    }
}

fun Context.copyText(text: String) {
    getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Ekart Flow", text))
}

fun Context.message(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(model: Model) {
    val app = model.engine
    val p by app.prefs.collectAsState()
    val l by app.data.collectAsState()
    val busy by app.busy.collectAsState()
    val route by model.route.collectAsState()
    val ctx = LocalContext.current
    val dark = p.theme == "Dark" || p.theme == "System" && isSystemInDarkTheme()
    DisposableEffect(dark) {
        val style =
            if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            else
                SystemBarStyle.light(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                )
        (ctx as? ComponentActivity)?.enableEdgeToEdge(style, style)
        onDispose {}
    }
    val move = p.motion && ValueAnimator.areAnimatorsEnabled()
    val colors =
        if (dark)
            darkColorScheme(
                primary = Color(0xFF90B8FF),
                surface = Color(0xFF12223A),
                surfaceVariant = Color(0xFF233452),
                background = Color(0xFF091424),
            )
        else
            lightColorScheme(
                primary = blue,
                surface = Color.White,
                onSurface = Color(0xFF071B43),
                surfaceVariant = Color(0xFFDCEEFF),
                background = Color(0xFFF5F8FF),
            )
    val time by
        produceState(now()) {
            while (true) {
                value = now()
                delay(1000)
            }
        }
    val tabs = listOf("Home", "Track", "Activity", "Settings")
    val go: (String) -> Unit = { model.route.value = it }
    var confirm by remember { mutableStateOf("") }
    val row = l.parcels.find { it.id == route }
    val unread = l.alerts.count { !it.read }
    val due =
        if (p.enabled)
            l.parcels.filterNot { it.stopped(p) }.minOfOrNull { maxOf(it.next(p), l.blockedUntil) }
        else null
    val seconds = due?.let { maxOf(0, (it - time) / 1000) }
    val request =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (!it) ctx.message("Notifications are blocked by Android")
        }
    val permission: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 33 && !app.allowed())
            request.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    BackHandler(route != "Home") { model.back() }
    CompositionLocalProvider(motion provides move) {
        MaterialTheme(colorScheme = colors) {
            ReleaseDialog(app)
            val background by animateColorAsState(colors.background, tween(if (move) 300 else 0))
            Column(
                Modifier.fillMaxSize().background(background).safeDrawingPadding().imePadding()
            ) {
                if (route !in tabs)
                    TextButton({ model.back() }) { Text("‹  Back", fontSize = 17.sp) }
                PullToRefreshBox(
                    busy != "" && route == "Home",
                    { if (route == "Home") app.refresh() },
                    Modifier.weight(1f),
                ) {
                    key(route) {
                        Column(
                            Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            when (route) {
                                "Home" -> {
                                    Heading("My deliveries")
                                    if (l.parcels.isEmpty()) {
                                        DeliveryCard(null, true) { go("Track") }
                                        Label(
                                            "Enter one or more Ekart tracking IDs to get started.",
                                            15,
                                            muted,
                                        )
                                        Action("📦 Add shipment", true) { go("Track") }
                                    } else {
                                        l.parcels.forEach { r ->
                                            key(r.id) { Tile(r, p, time, busy) { go(r.id) } }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Panel(Modifier.weight(1f)) {
                                                Label("⏱️", 25)
                                                Label("${p.minutes} min", 21, bold = true)
                                                Label("Check interval", 13, muted)
                                            }
                                            Panel(Modifier.weight(1f)) {
                                                Label("📡", 25)
                                                Label(
                                                    stamp(l.sync).substringAfterLast(' '),
                                                    20,
                                                    bold = true,
                                                )
                                                Label("Last live sync", 13, muted)
                                            }
                                        }

                                        Label(
                                            "Next check • " +
                                                (seconds?.let { "${it/60}m ${it%60}s" }
                                                    ?: "Stopped") +
                                                "   ·   " +
                                                app.online(),
                                            14,
                                        )
                                        Label("Last successful check • ${stamp(l.sync)}", 13, muted)
                                        if (l.blockedUntil > time)
                                            Label("Retry after ${stamp(l.blockedUntil)}")
                                        Label(backgroundInfo(p), 13, muted)
                                        if (l.parcels.any { it.latest?.icon == "🏡" })
                                            Action("🗑️ Clear delivered shipments") {
                                                confirm = "Clear delivered shipments"
                                            }
                                    }
                                }
                                "Track" -> {
                                    Heading(
                                        "Add shipment",
                                        "Paste one or more IDs separated by spaces, commas or new lines.",
                                    )
                                    var id by rememberSaveable { mutableStateOf("") }
                                    var name by rememberSaveable { mutableStateOf("") }
                                    var error by remember { mutableStateOf("") }
                                    Panel {
                                        Box(
                                            Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            FloatIcon("📦", 74)
                                        }
                                        OutlinedTextField(
                                            id,
                                            {
                                                id = it.uppercase()
                                                error = ""
                                            },
                                            Modifier.fillMaxWidth(),
                                            maxLines = 6,
                                            label = { Text("Tracking IDs") },
                                            shape = shape(16),
                                        )
                                        TextButton({
                                            id =
                                                ctx.getSystemService(ClipboardManager::class.java)
                                                    .primaryClip
                                                    ?.getItemAt(0)
                                                    ?.text
                                                    ?.toString()
                                                    ?.trim()
                                                    ?.uppercase()
                                                    .orEmpty()
                                        }) {
                                            Text("📋 Paste from clipboard")
                                        }
                                        val ids = trackingIds(id)
                                        val fresh =
                                            ids.filter { candidate ->
                                                l.parcels.none { it.id == candidate }
                                            }
                                        if (ids.size > 1)
                                            Label(
                                                "New IDs • " +
                                                    fresh.size +
                                                    "   Already tracked • " +
                                                    (ids.size - fresh.size),
                                                13,
                                                muted,
                                            )
                                        if (ids.size <= 1)
                                            OutlinedTextField(
                                                name,
                                                { name = it.take(60) },
                                                Modifier.fillMaxWidth(),
                                                singleLine = true,
                                                label = { Text("Nickname (optional)") },
                                                shape = shape(16),
                                            )
                                        if (error != "") Label(error, 14, Color(0xFFD64545))
                                        Action("🚀 Start tracking", true) {
                                            when {
                                                ids.isEmpty() || ids.any { !valid(it) } ->
                                                    error =
                                                        "Each ID must have 5–40 letters or digits."
                                                fresh.isEmpty() ->
                                                    error = "Already tracking these IDs."
                                                else -> {
                                                    if (p.notices) permission()
                                                    app.add(
                                                        fresh.map {
                                                            Parcel(
                                                                it,
                                                                if (ids.size == 1) name.trim()
                                                                else "",
                                                            )
                                                        }
                                                    )
                                                    go("Home")
                                                }
                                            }
                                        }
                                    }
                                }
                                "Activity" -> {
                                    Heading("Activity", "Your shipment notification history.")
                                    if (l.alerts.isEmpty())
                                        Panel {
                                            Box(
                                                Modifier.fillMaxWidth(),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                FloatIcon("🔔")
                                            }
                                            Label("You're all caught up!", 20, bold = true)
                                            Label(
                                                "New verified updates will appear here.",
                                                14,
                                                muted,
                                            )
                                        }
                                    else {
                                        Action("Mark all read") {
                                            app.edit {
                                                it.copy(
                                                    alerts =
                                                        it.alerts.map { a -> a.copy(read = true) }
                                                )
                                            }
                                        }
                                        l.alerts.forEach { a ->
                                            Panel {
                                                Label(
                                                    (if (a.read) "" else "🔵 ") +
                                                        a.event.icon +
                                                        " " +
                                                        a.name +
                                                        " " +
                                                        a.id,
                                                    15,
                                                    bold = true,
                                                )
                                                Label("${a.previous} → ${a.event.headline}")
                                                if (a.etaChanged) Label("New ETA • ${stamp(a.eta)}")
                                                Label(
                                                    "${a.event.city.orEmpty()} • ${stamp(a.event.date)}",
                                                    13,
                                                    muted,
                                                )
                                                Label(
                                                    (if (a.sent) "Notified" else "Recorded") +
                                                        " • " +
                                                        stamp(a.time),
                                                    12,
                                                    muted,
                                                )
                                            }
                                        }
                                        Action("🗑️ Clear history") { confirm = "Clear history" }
                                    }
                                }
                                "Settings" -> SettingsScreen(app, p, seconds, go, permission)
                                "Interval" -> {
                                    Heading("⏱️ Check interval")
                                    Panel {
                                        listOf(5, 10, 15, 30, 60).forEach { n ->
                                            Setting(
                                                if (n == p.minutes) "🔵" else "⚪",
                                                "$n minutes",
                                                if (n == p.minutes) "Selected" else "Tap to select",
                                            ) {
                                                app.save(p.copy(minutes = n))
                                            }
                                        }
                                    }
                                    Label(
                                        "Shorter intervals use more battery and mobile data. " +
                                            backgroundInfo(p)
                                    )
                                }
                                "Appearance" -> {
                                    Heading("Appearance")
                                    Panel {
                                        listOf("Light", "Dark", "System").forEach { v ->
                                            Setting(if (v == p.theme) "🔵" else "⚪", v, "") {
                                                app.save(p.copy(theme = v))
                                            }
                                        }
                                    }
                                }
                                "Battery" -> {
                                    Heading("Battery & background")
                                    Panel {
                                        Label(backgroundInfo(p))
                                        Label("Last worker run • " + stamp(l.lastWorker))
                                        Label(
                                            "Force stop suspends checks until you reopen the app. Android may defer work during Doze or while disconnected."
                                        )
                                    }
                                    Action("🔋 Battery optimisation", true) {
                                        runCatching {
                                                ctx.startActivity(
                                                    Intent(
                                                        android.provider.Settings
                                                            .ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS
                                                    )
                                                )
                                            }
                                            .onFailure {
                                                ctx.message("Battery settings unavailable")
                                            }
                                    }
                                }
                                "About" -> {
                                    Heading("Ekart Flow", "Version ${BuildConfig.VERSION_NAME}")
                                    Panel {
                                        Label(
                                            "Independent shipment tracker. Tracking IDs are sent to Ekart for status checks. History is stored on this device."
                                        )
                                    }
                                }
                                "Diagnostics" -> Diagnostics(app, l, p, due, busy, permission)
                                else ->
                                    if (row != null) {
                                        Heading("Shipment journey")
                                        Tile(row, p, time, busy)
                                        Panel {
                                            row.events.forEachIndexed { i, event ->
                                                key(event) {
                                                    var shown by remember { mutableStateOf(!move) }
                                                    LaunchedEffect(Unit) { shown = true }
                                                    AnimatedVisibility(
                                                        shown,
                                                        enter =
                                                            fadeIn(tween(280)) +
                                                                expandVertically(tween(300)),
                                                    ) {
                                                        Row(
                                                            Modifier.fillMaxWidth()
                                                                .animateContentSize()
                                                                .background(
                                                                    if (i == 0) soft
                                                                    else Color.Transparent,
                                                                    shape(14),
                                                                )
                                                                .padding(9.dp)
                                                        ) {
                                                            Column(
                                                                horizontalAlignment =
                                                                    Alignment.CenterHorizontally
                                                            ) {
                                                                Label(event.icon, 22)
                                                                if (i < row.events.lastIndex)
                                                                    Box(
                                                                        Modifier.width(2.dp)
                                                                            .height(26.dp)
                                                                            .background(
                                                                                blue.copy(.28f)
                                                                            )
                                                                    )
                                                            }
                                                            Spacer(Modifier.width(12.dp))
                                                            Column {
                                                                Label(event.status, 15, bold = true)
                                                                Label(
                                                                    listOfNotNull(
                                                                            event.city,
                                                                            stamp(event.date),
                                                                        )
                                                                        .joinToString(" • "),
                                                                    13,
                                                                    muted,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            if (row.events.isEmpty())
                                                Label("No verified events yet.")
                                        }
                                        Action("🔄 Refresh", true, busy == "") {
                                            app.refresh(row.id)
                                        }
                                        Action("🌐 Open official tracking") {
                                            runCatching {
                                                    ctx.startActivity(
                                                        Intent(
                                                            Intent.ACTION_VIEW,
                                                            Uri.parse(page(row.id)),
                                                        )
                                                    )
                                                }
                                                .onFailure { ctx.message("No browser available") }
                                        }
                                        Action("📋 Copy tracking ID") { ctx.copyText(row.id) }
                                        Action(
                                            if (row.paused) "▶️ Resume monitoring"
                                            else "⏸️ Pause monitoring"
                                        ) {
                                            app.pause(row.id, !row.paused)
                                        }
                                        Action("🗑️ Remove shipment") {
                                            confirm = "Remove shipment"
                                        }
                                    } else Label("Shipment unavailable")
                            }
                            Spacer(Modifier.height(18.dp))
                        }
                    }
                }
                if (route == "Home" && l.parcels.isNotEmpty()) {
                    Box(Modifier.padding(horizontal = 20.dp)) {
                        Action(
                            if (busy == "") "🔄 Refresh shipments" else "🔄 Checking…",
                            true,
                            busy == "",
                        ) {
                            app.refresh()
                        }
                    }
                }
                if (route in tabs) {
                    val feedback = LocalHapticFeedback.current
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            .fillMaxWidth()
                            .background(cardColor, shape(25))
                            .padding(6.dp)
                    ) {
                        tabs.forEachIndexed { i, title ->
                            val selected = title == route
                            val lift by
                                animateDpAsState(if (selected && move) (-3).dp else 0.dp, spring())
                            Column(
                                Modifier.weight(1f)
                                    .clip(shape(20))
                                    .background(if (selected) soft else Color.Transparent)
                                    .clickable {
                                        feedback.performHapticFeedback(
                                            androidx.compose.ui.hapticfeedback.HapticFeedbackType
                                                .LongPress
                                        )
                                        go(title)
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(Modifier.offset(y = lift)) {
                                    val icon = listOf("🏠", "📦", "🔔", "⚙️")[i]
                                    if (selected) FloatIcon(icon, 25) else Label(icon, 25)
                                }
                                Label(
                                    title + if (i == 2 && unread > 0) " $unread" else "",
                                    12,
                                    if (selected) colors.primary else ink,
                                    selected,
                                )
                            }
                        }
                    }
                }
            }
            if (confirm != "")
                AlertDialog(
                    onDismissRequest = { confirm = "" },
                    title = { Text("$confirm?") },
                    text = {
                        Text(
                            when (confirm) {
                                "Clear delivered shipments" ->
                                    "Remove all delivered parcels and their activity. Other parcels will stay."
                                "Clear history" ->
                                    "Clear notification history only. Your parcels and timelines will stay."
                                else -> "Remove this parcel and its activity from this device."
                            }
                        )
                    },
                    confirmButton = {
                        TextButton({
                            if (confirm == "Clear delivered shipments")
                                app.edit { it.clearDelivered() }
                            else if (confirm == "Clear history")
                                app.edit { it.copy(alerts = emptyList()) }
                            else {
                                val removed = route
                                app.edit {
                                    it.copy(
                                        parcels = it.parcels.filterNot { r -> r.id == removed },
                                        alerts = it.alerts.filterNot { a -> a.id == removed },
                                    )
                                }
                                go("Home")
                            }
                            confirm = ""
                        }) {
                            Text("Confirm")
                        }
                    },
                    dismissButton = { TextButton({ confirm = "" }) { Text("Cancel") } },
                )
        }
    }
}

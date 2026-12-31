package flow.ekart

import android.app.*
import android.content.*
import android.net.*
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import androidx.work.*
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.*
import kotlinx.serialization.*

fun stamp(t: Long?) =
    if (t == null || t == 0L) "—"
    else SimpleDateFormat("dd MMM yyyy, HH:mm:ss", Locale.getDefault()).format(Date(t))

private val Context.settings by preferencesDataStore("preferences")

class FlowApp : Application() {
    val releases by lazy { Releases(this) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val data = MutableStateFlow(Ledger())
    val prefs = MutableStateFlow(Prefs())
    val busy = MutableStateFlow("")
    val health = MutableStateFlow("Opening")
    val ready = CompletableDeferred<Unit>()
    private val db by lazy {
        Room.databaseBuilder(this, Database::class.java, "flow.db")
            .addMigrations(Database.migration)
            .build()
    }
    private val api = Tracking()
    private val lock = Mutex()
    private val batch = Mutex()
    private val key = stringPreferencesKey("config")
    val manager
        get() = getSystemService(NotificationManager::class.java)

    val channel = "tracking"

    fun online(): String {
        val cm = getSystemService(ConnectivityManager::class.java)
        val c = cm.getNetworkCapabilities(cm.activeNetwork)
        return when {
            c == null || !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "Offline"
            c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            else -> "Connected"
        }
    }

    fun optimized() =
        !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    override fun onCreate() {
        super.onCreate()
        manager.createNotificationChannel(
            NotificationChannel(channel, "Shipment updates", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { enableVibration(true) }
        )
        scope.launch {
            try {
                prefs.value =
                    settings.data.first()[key]?.let { codec.decodeFromString<Prefs>(it) } ?: Prefs()
                data.value =
                    db.records()
                        .parts()
                        .takeIf { it.isNotEmpty() }
                        ?.let { codec.decodeFromString<Ledger>(it.joinToString("")) } ?: Ledger()
                diagnose()
                ready.complete(Unit)
                schedule()
                releases.schedule()
            } catch (e: Exception) {
                health.value = e.javaClass.simpleName
                ready.completeExceptionally(e)
            }
        }
    }

    fun diagnose() {
        health.value =
            db.openHelper.readableDatabase.query("PRAGMA quick_check").use {
                it.moveToFirst()
                it.getString(0)
            }
    }

    fun schedule(restart:Boolean=false) {
        val p = prefs.value
        val wm = WorkManager.getInstance(this)
        if (!p.enabled) {
            wm.cancelUniqueWork("monitor")
            return
        }
        val req =
            PeriodicWorkRequestBuilder<Monitor>(maxOf(p.minutes, 15).toLong(), TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
        wm.enqueueUniquePeriodicWork("monitor", if(restart) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    val worker by lazy {
        WorkManager.getInstance(this).getWorkInfosForUniqueWorkFlow("monitor")
            .map { list ->
                val work=list.firstOrNull { !it.state.isFinished }
                when {
                    work==null -> "Not scheduled"
                    work.state==WorkInfo.State.RUNNING -> "Running"
                    work.nextScheduleTimeMillis==Long.MAX_VALUE -> work.state.name
                    else -> "Queued • eligible " + stamp(work.nextScheduleTimeMillis)
                }
            }.stateIn(scope,SharingStarted.WhileSubscribed(5000),"Checking worker…")
    }

    fun save(p: Prefs) =
        scope.launch {
            ready.await()
            settings.edit { it[key] = codec.encodeToString(p) }
            prefs.value = p
            schedule()
            change { it.copy(logs = it.logs.take(p.retention)) }
        }

    suspend fun change(f: (Ledger) -> Ledger) {
        ready.await()
        lock.withLock {
            val next = f(data.value)
            db.records().write(codec.encodeToString(next))
            data.value = next
        }
    }

    fun edit(f: (Ledger) -> Ledger) = scope.launch { change(f) }

    fun pause(id: String, value: Boolean) = edit { l ->
        l.copy(parcels = l.parcels.map { if (it.id == id) it.copy(paused = value) else it })
    }

    fun allowed() =
        manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(channel)?.importance !=
                NotificationManager.IMPORTANCE_NONE

    fun notifyUpdate(a: Alert?): Boolean {
        if (!allowed()) return false
        val id = a?.id.orEmpty()
        val body =
            if (a == null) "Test notification • Ekart Flow"
            else
                "$id\n${a.previous} → ${a.event.headline}\n${a.event.city.orEmpty()}" +
                    if (a.etaChanged) "\nETA • ${stamp(a.eta)}" else ""
        val n =
            NotificationCompat.Builder(this, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("🚚 Ekart shipment update")
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val view =
            PendingIntent.getActivity(
                this,
                id.hashCode(),
                Intent(this, MainActivity::class.java).putExtra("id", id),
                flags,
            )
        n.setContentIntent(view)
        if (a != null)
            n.addAction(0, "📦 View shipment", view)
                .addAction(
                    0,
                    "🔕 Pause monitoring",
                    PendingIntent.getBroadcast(
                        this,
                        id.hashCode(),
                        Intent(this, Pause::class.java).putExtra("id", id),
                        flags,
                    ),
                )
        return runCatching {
                manager.notify(
                    a?.let { it.id + "-" + it.hashCode() } ?: "test",
                    1,
                    n.setOnlyAlertOnce(true).build(),
                )
                true
            }
            .getOrDefault(false)
    }

    suspend fun runChecks(id: String? = null, manual: Boolean = false) {
        ready.await()
        batch.withLock {
            for (item in data.value.parcels) {
                val p = prefs.value
                val row = data.value.parcels.find { it.id == item.id } ?: continue
                if (id != null && id != row.id || now() < data.value.blockedUntil) continue
                if (!manual && (!p.enabled || row.stopped(p) || now() < row.next(p))) continue
                if (manual && id == null && row.stopped(p)) continue
                if (!manual && online() == "Offline") break
                if (manual && row.checked>0 && now()-row.checked<1500) continue
                busy.value = row.id
                try {
                    val start = now()
                    val result = runCatching { api.fetch(row.id) }
                    val time = now()
                    val retry = if (result.isSuccess) 0 else row.retries + 1
                    val backoff = if (retry == 0) 0L else 30000L * (1L shl minOf(9, retry))
                    val until = time + maxOf(api.delayMs, backoff)
                    val log =
                        Log(
                            time,
                            api.http,
                            time - start,
                            api.issue.ifEmpty {
                                "Verified ${result.getOrNull()?.shipmentTrackingDetails?.size} events"
                            },
                            api.session,
                            api.renewals,
                            retry,
                            result.exceptionOrNull()?.let { e ->
                                e.javaClass.simpleName +
                                    " " +
                                    e.stackTrace.take(5).joinToString("\n")
                            } ?: "",
                        )
                    change { l ->
                        val current = l.parcels.find { it.id == row.id } ?: return@change l
                        val (next, updates) =
                            result.getOrNull()?.let { current.merge(it, time) }
                                ?: (current.copy(
                                    error = api.issue,
                                    checked = time,
                                    retries = retry,
                                    limit = until,
                                ) to emptyList<Alert>())
                        val alerts =
                            updates.map {
                                it.copy(
                                    sent =
                                        prefs.value.notices && !current.paused && notifyUpdate(it)
                                )
                            }
                        l.copy(
                            parcels = l.parcels.map { if (it.id == row.id) next else it },
                            alerts = (alerts.reversed() + l.alerts).take(500),
                            logs = (listOf(log) + l.logs).take(p.retention),
                            sent = l.sent + alerts.count { it.sent },
                            ok = l.ok + if (retry == 0) 1 else 0,
                            failed = l.failed + if (retry > 0) 1 else 0,
                            sync = maxOf(l.sync, next.success),
                            blockedUntil =
                                if (api.http == 429 || api.delayMs > 0) until else l.blockedUntil,
                        )
                    }
                } finally {
                    busy.value = ""
                }
            }
        }
    }

    fun refresh(id: String? = null) = scope.launch { if (!batch.isLocked) runChecks(id, true) }

    fun add(rows: List<Parcel>) = scope.launch {
    var fresh = emptyList<Parcel>()
    change { l ->
        val saved = l.parcels.map { it.id }.toSet()
        fresh = rows.distinctBy { it.id }.filter { valid(it.id) && it.id !in saved }
        l.copy(parcels = fresh + l.parcels)
    }
    fresh.forEach { runChecks(it.id, true) }
}
}

class Monitor(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val app = applicationContext as FlowApp
            app.change { it.copy(lastWorker = now()) }
            app.runChecks()
            Result.success()
        }
}

class Pause : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        (context.applicationContext as FlowApp)
            .pause(intent.getStringExtra("id").orEmpty(), true)
            .invokeOnCompletion { pending.finish() }
    }
}

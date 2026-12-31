package flow.ekart

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.*
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import okhttp3.OkHttpClient
import okhttp3.Request

const val repo = "ybhanuprakash415-hash/Ekart-Flow"
private const val base = "https://github.com/$repo"
private const val period = 300000L

@Serializable data class Asset(val name:String, val browser_download_url:String, val size:Long)
@Serializable data class Release(val tag_name:String, val body:String?, val assets:List<Asset>,
    val prerelease:Boolean, val draft:Boolean)

fun versionNumber(s:String):Long {
    require(Regex("""\d{1,5}\.\d{1,5}(\.\d{1,5})?""").matches(s))
    val parts=s.split('.').map { it.toLong() }
    return parts[0]*10000000000L+parts[1]*100000L+parts.getOrElse(2){0L}
}

fun candidate(json:String,current:String):Release? = runCatching {
    val r=codec.decodeFromString<Release>(json)
    val version=r.tag_name.removePrefix("v")
    require(!r.draft && !r.prerelease && !r.body.isNullOrBlank())
    require(r.tag_name=="v$version" && versionNumber(version)>versionNumber(current))
    val name="Ekart-Flow-$version.apk"
    val asset=r.assets.single{it.name==name}
    require(asset.size in 1..100000000L && asset.browser_download_url=="$base/releases/download/${r.tag_name}/$name")
    r.copy(assets=listOf(asset))
}.getOrNull()

class Releases(private val app:Context) {
    private val prefs=app.getSharedPreferences("releases",0)
    private val mutex=Mutex()
    private val client=OkHttpClient.Builder().followSslRedirects(false).callTimeout(120,TimeUnit.SECONDS).build()
    val available=MutableStateFlow<Release?>(null)
    fun schedule(){
        val work=PeriodicWorkRequestBuilder<ReleaseWorker>(15,TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork("release-check",ExistingPeriodicWorkPolicy.KEEP,work)
    }
    fun later(){
        prefs.edit().putLong("later",now()+86400000L).apply()
        available.value=null
    }
    suspend fun checkNow()=withContext(Dispatchers.IO){
        mutex.withLock{
            if(now() < prefs.getLong("later",0))return@withLock
            if(now() >= prefs.getLong("due",0)){
                prefs.edit().putLong("due",now()+period).apply()
                runCatching {
                    val request=Request.Builder().url("https://api.github.com/repos/$repo/releases/latest")
                        .header("User-Agent","Ekart-Flow").build()
                    client.newCall(request).execute().use { response ->
                        if(response.code==200 || response.code==404){
                            val json=if(response.code==200) response.body!!.string() else ""
                            prefs.edit().putString("latest",json).apply()
                        } else if(response.code==429 || response.code==403){
                            val reset=response.header("X-RateLimit-Reset")?.toLongOrNull()?.times(1000)?:0L
                            prefs.edit().putLong("due",maxOf(reset,now()+period,now()+retryAfter(response.header("Retry-After"),now()))).apply()
                        }
                    }
                }
            }
            available.value=candidate(prefs.getString("latest","").orEmpty(),BuildConfig.VERSION_NAME)
        }
    }

    @Suppress("DEPRECATION")
    suspend fun download(r:Release)=withContext(Dispatchers.IO){
        val asset=r.assets.single()
        val dir=File(app.cacheDir,"install").apply{mkdirs()}
        val file=File.createTempFile("flow-",".apk",dir)
        try {
            client.newCall(Request.Builder().url(asset.browser_download_url).build()).execute().use { response ->
                require(response.code==200 && response.request.url.isHttps)
                val input=response.body!!.byteStream()
                file.outputStream().use { out ->
                    var total=0L
                    val buffer=ByteArray(32768)
                    while(true){
                        ensureActive()
                        val count=input.read(buffer)
                        if(count<0)break
                        total+=count
                        require(total<=asset.size)
                        out.write(buffer,0,count)
                    }
                    require(total==asset.size)
                }
            }
            val pm=app.packageManager
            val flags=PackageManager.GET_SIGNATURES
            val old=pm.getPackageInfo(app.packageName,flags)
            val next=requireNotNull(pm.getPackageArchiveInfo(file.path,flags))
            require(next.packageName==app.packageName && next.versionName==r.tag_name.drop(1))
            require(next.versionCode>old.versionCode)
            require(requireNotNull(next.signatures).isNotEmpty() && next.signatures.contentEquals(old.signatures))
            FileProvider.getUriForFile(app,"flow.ekart.files",file)
        }catch(e:Exception){file.delete();throw e}
    }
}

class ReleaseWorker(ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params){
    override suspend fun doWork():Result {
        (applicationContext as FlowApp).releases.checkNow()
        return Result.success()
    }
}

@Composable fun ReleaseDialog(app:FlowApp){
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val service=app.releases
    LaunchedEffect(lifecycle){
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED){
            while(isActive){service.checkNow();delay(5000)}
        }
    }
    val offer by service.available.collectAsState()
    val r=offer?:return
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var loading by remember(r){mutableStateOf(false)}
    var error by remember(r){mutableStateOf("")}
    AlertDialog(onDismissRequest={if(!loading)service.later()},
        title={Text("What’s new in ${r.tag_name}")},
        text={Column(Modifier.verticalScroll(rememberScrollState())){
            Text(r.body.orEmpty())
            if(loading)LinearProgressIndicator()
            if(error.isNotBlank())Text(error)
        }},
        dismissButton={TextButton({service.later()},enabled=!loading){Text("Later")}},
        confirmButton={TextButton({
            if(!ctx.packageManager.canRequestPackageInstalls()){
                error="Allow installs from Ekart Flow, then return and tap again."
                runCatching{ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${ctx.packageName}")))}
            }else{
                loading=true
                error=""
                scope.launch {
                    try {
                        val uri=service.download(r)
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        service.later()
                    }catch(e:Exception){error="Could not download, verify or open the APK. Please try again."}
                    finally{loading=false}
                }
            }
        },enabled=!loading){Text("Download & install")}})
}

fun publicSummary(l:Ledger,minutes:Int,api:Int,version:String)=buildString {
    appendLine("Ekart Flow $version • Android API $api")
    appendLine("Interval $minutes min • OK ${l.ok} • Failed ${l.failed}")
    val sample=(l.logs.take(1)+l.logs.filter{it.retries>0}.take(3)).distinct()
    for(log in sample){
        val kind=when(log.trace.substringBefore(' ')){
            "UnknownHostException"->"DNS"
            "SocketTimeoutException"->"Timeout"
            "SSLHandshakeException"->"TLS"
            else->if(log.retries==0)"Verified" else "Failure"
        }
        appendLine("$kind • HTTP ${log.http} • ${log.latency} ms • retries ${log.retries}")
    }
}

@Composable fun IssueReport(l:Ledger,p:Prefs){
    val ctx=LocalContext.current
    var preview by remember{mutableStateOf("")}
    Action("🐞 Report a problem on GitHub"){
        preview=publicSummary(l,p.minutes,Build.VERSION.SDK_INT,BuildConfig.VERSION_NAME)
    }
    if(preview.isNotEmpty()) AlertDialog(onDismissRequest={preview=""},
        title={Text("Review public report")},
        text={Text("GitHub will receive this summary when you open the draft. If you submit it, your GitHub username and issue will be public. Avoid adding personal details.\n\n$preview",Modifier.verticalScroll(rememberScrollState()))},
        dismissButton={TextButton({preview=""}){Text("Cancel")}},
        confirmButton={TextButton({
            val uri=Uri.parse("$base/issues/new").buildUpon().appendQueryParameter("title","Ekart Flow • Android issue")
                .appendQueryParameter("body","What happened?\n\nSteps to reproduce\n\n~~~\n$preview~~~").build()
            runCatching{ctx.startActivity(Intent(Intent.ACTION_VIEW,uri));preview=""}
                .onFailure{ctx.message("Unable to open GitHub")}
        }){Text("Open draft")}})
}

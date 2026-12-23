package app.strata.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.strata.motion.MovingDialog
import app.strata.skin.LocalSkin
import app.strata.tools.ApkInstaller
import app.strata.tools.InstallState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** A build waiting to be installed. */
class NewBuild(val code: Long, val name: String, val file: String, val size: Long, val sha256: String, val notes: List<String>)

/**
 * Brings Strata up to date by itself. Finished builds are put on the project's "builds" branch by tools/publish.sh:
 * version.json says which is newest, beside the APK it names. Android checks that an update carries the same signature
 * as the app it replaces, and asks before installing.
 */
object Updates {
    private const val FROM = "https://raw.githubusercontent.com/anshuly315/strata-file-manager/builds/"
    private const val DAY = 24L * 60 * 60 * 1000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    /** The newer build found, while its window is open. */
    var found by mutableStateOf<NewBuild?>(null); private set
    /** What the check said, for Settings. */
    var said by mutableStateOf<String?>(null); private set
    var checking by mutableStateOf(false); private set
    /** 0..1 while downloading. */
    var progress by mutableStateOf<Float?>(null); private set
    var problem by mutableStateOf<String?>(null); private set

    private fun prefs(context: Context) = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    fun byItself(context: Context) = prefs(context).getBoolean("daily", true)
    fun setByItself(context: Context, on: Boolean) = prefs(context).edit().putBoolean("daily", on).apply()

    private fun installed(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0).let {
        if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
    }
    private fun folder(context: Context) = File(context.cacheDir, "update")

    /** Once a day at most, and quiet unless there is something new that wasn't put off already. */
    fun lookNowAndThen(context: Context) {
        if (!byItself(context) || System.currentTimeMillis() - prefs(context).getLong("at", 0) in 0 until DAY) return
        look(context, asked = false)
    }

    fun look(context: Context, asked: Boolean) {
        if (checking || progress != null) return
        val app = context.applicationContext
        checking = true
        if (asked) said = null
        scope.launch {
            try {
                val build = withContext(Dispatchers.IO) { newest() }
                prefs(app).edit().putLong("at", System.currentTimeMillis()).apply()
                if (build.code <= installed(app)) {
                    withContext(Dispatchers.IO) { folder(app).deleteRecursively() }
                    if (asked) said = "This is the newest version"
                } else {
                    said = "Version ${build.name} is ready to install"
                    if (asked || prefs(app).getLong("later", 0) != build.code) { problem = null; found = build }
                }
            } catch (e: Exception) {
                if (asked) said = "Couldn't look for updates: ${why(e)}"
            } finally { checking = false }
        }
    }

    private fun why(e: Exception) = when (e) {
        is java.net.UnknownHostException, is java.net.ConnectException -> "there is no internet connection"
        is java.net.SocketTimeoutException -> "the server took too long to answer"
        else -> e.message ?: "something went wrong"
    }

    private fun connect(name: String) = (URL(FROM + name).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        if (responseCode != 200) { val code = responseCode; disconnect(); throw IOException(if (code == 404) "no published version was found" else "the server answered $code") }
    }

    private fun newest(): NewBuild {
        val http = connect("version.json")
        val j = try { JSONObject(http.inputStream.use { String(it.readBytes()) }) } finally { http.disconnect() }
        val file = j.getString("file")
        if (!Regex("[A-Za-z0-9._-]+\\.apk").matches(file)) throw IOException("the version file can't be read")
        val notes = j.optJSONArray("notes")
        return NewBuild(j.getLong("code"), j.getString("name"), file, j.getLong("size"), j.getString("sha256").lowercase(), (0 until (notes?.length() ?: 0)).map { notes!!.getString(it) })
    }

    fun install(context: Context) {
        val build = found ?: return
        if (progress != null) return
        val app = context.applicationContext
        problem = null
        progress = 0f
        ApkInstaller.reset()
        job = scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) { fetch(app, build) }
                progress = null
                ApkInstaller.install(app, listOf(apk))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't get the update: ${why(e)}"
            } finally { progress = null }
        }
    }

    private suspend fun fetch(app: Context, build: NewBuild): File {
        val dir = folder(app).apply { mkdirs() }
        val done = File(dir, build.file)
        if (done.length() == build.size && sum(done) == build.sha256) return done
        dir.listFiles()?.forEach { it.delete() }
        if (dir.usableSpace < build.size * 2) throw IOException("there isn't enough free space")
        val part = File(dir, "part")
        val http = connect(build.file)
        try {
            http.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(128 * 1024)
                    var got = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        got += n
                        if (got > build.size) throw IOException("the download isn't what was expected")
                        out.write(buffer, 0, n)
                        progress = got.toFloat() / build.size
                    }
                }
            }
        } finally { http.disconnect() }
        if (sum(part) != build.sha256) { part.delete(); throw IOException("the download was damaged; try again") }
        if (app.packageManager.getPackageArchiveInfo(part.path, 0)?.packageName != app.packageName) { part.delete(); throw IOException("the download isn't Strata") }
        if (!part.renameTo(done)) throw IOException("the download couldn't be saved")
        return done
    }

    private fun sum(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val b = ByteArray(128 * 1024); while (true) { val n = input.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** Closes the window; this version isn't offered by itself again. */
    fun later(context: Context) {
        job?.cancel()
        progress = null
        found?.let { prefs(context).edit().putLong("later", it.code).apply() }
        found = null
        problem = null
    }
}

/** What is new, and the button that installs it. */
@Composable
fun UpdateDialog() {
    val build = Updates.found ?: return
    val context = LocalContext.current
    val colors = LocalSkin.current.colors
    val state by ApkInstaller.state.collectAsState()
    val at = Updates.progress
    val wrong = Updates.problem ?: (state as? InstallState.Failed)?.reason
    MovingDialog(
        // A tap beside the window mustn't throw a download away.
        onDismissRequest = { if (at == null) Updates.later(context) },
        title = { Text("Strata ${build.name} is here") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (note in build.notes) Text("•  $note")
                Text("${Sizes.short(context, build.size)} to download. Your files and settings stay as they are.", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                if (at != null) {
                    LinearProgressIndicator(progress = { at }, modifier = Modifier.fillMaxWidth())
                    Text("Downloading… ${(at * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                } else if (wrong != null) Text(wrong, color = colors.error)
                else (state as? InstallState.Working)?.let { Text(it.text) }
            }
        },
        confirmButton = { TextButton(enabled = at == null, onClick = { Updates.install(context) }) { Text(if (wrong != null) "Try again" else "Update") } },
        dismissButton = { TextButton(onClick = { Updates.later(context) }) { Text(if (at != null) "Cancel" else "Later") } },
    )
}

package studikitesz.avkings.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.content.FileProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import studikitesz.avkings.app.BuildConfig
import studikitesz.avkings.app.studi
import studikitesz.avkings.app.ui.theme.Mono
import studikitesz.avkings.app.ui.theme.R
import studikitesz.avkings.app.ui.theme.Space
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val versionCode: Int, val versionName: String, val url: String, val notes: String)

/** Finds the newest app version in Firebase `app` first, then GitHub releases. */
object UpdateGate {
    private const val GITHUB_REPO = "AVkings/Studiaep"

    suspend fun latest(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val current = BuildConfig.VERSION_CODE
        val fire = withTimeoutOrNull(7000L) { runCatching { firestoreLatest() }.getOrNull() }
        if (fire != null && fire.versionCode > current && fire.url.startsWith("https://")) return@withContext fire
        val gh = withTimeoutOrNull(7000L) { runCatching { githubLatest() }.getOrNull() }
        if (gh != null && gh.versionCode > current && gh.url.isNotBlank()) return@withContext gh
        null
    }

    private fun toInt(value: Any?): Int = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().let { Regex("(\\d+)").findAll(it).map { m -> m.value }.lastOrNull()?.toIntOrNull() ?: 0 }
        else -> 0
    }

    private suspend fun firestoreLatest(): UpdateInfo? {
        val snap = FirebaseFirestore.getInstance().collection("app")
            .orderBy("versionCode", Query.Direction.DESCENDING)
            .limit(1)
            .get()
            .await()
        val doc = snap.documents.firstOrNull() ?: return null
        val data = doc.data.orEmpty()
        val code = toInt(data["versionCode"])
        if (code <= 0) return null
        val url = (data["url"] ?: "").toString().trim()
        val name = (data["version"] ?: "").toString().trim().ifBlank { "v$code" }
        val notes = (data["notes"] ?: "").toString().trim()
        return UpdateInfo(code, name, url, notes)
    }

    private fun githubLatest(): UpdateInfo? {
        val url = URL("https://api.github.com/repos/$GITHUB_REPO/releases/latest")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "StudiKitEZ")
        }
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val tag = json.optString("tag_name").trim()
        val code = toInt(tag)
        if (code <= 0) return null
        val assets = json.optJSONArray("assets")
        var apk = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                val name = a.optString("name")
                if (!name.endsWith(".apk", true)) continue
                val assetUrl = a.optString("browser_download_url")
                if (assetUrl.isBlank()) continue
                if (apk.isBlank() || name.contains("release", true)) apk = assetUrl
            }
        }
        if (apk.isBlank()) {
            apk = "https://github.com/$GITHUB_REPO/releases/latest/download/app-release.apk"
        }
        return UpdateInfo(code, tag, apk, json.optString("body").orEmpty())
    }
}

private fun downloadApk(context: Context, url: String, onProgress: (Int) -> Unit): File {
    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
    val out = File(dir, "studikitez-update.apk")
    if (out.exists()) out.delete()
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = true
        connectTimeout = 15_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "StudiKitEZ/${BuildConfig.VERSION_NAME} (Android)")
    }
    conn.connect()
    val total = conn.contentLengthLong
    try {
        conn.inputStream.use { input ->
            out.outputStream().use { output ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                var last = -1
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                    done += n
                    if (total > 0) {
                        val pct = ((done * 100) / total).toInt().coerceIn(0, 100)
                        if (pct != last) {
                            last = pct
                            onProgress(pct)
                        }
                    }
                }
            }
        }
    } finally {
        conn.disconnect()
    }
    return out
}

private fun installApk(context: Context, file: File): String? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        return "Allow installs from StudiKitEZ, then tap Install update again."
    }
    return runCatching {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        null
    }.getOrElse { it.message ?: "Could not open the installer." }
}

/** Full-screen update gate. The app cannot be used until the new APK is installed. */
@Composable
fun ForceUpdateScreen(info: UpdateInfo) {
    val c = Mono.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val breath = rememberBreath(1800)
    var progress by remember { mutableIntStateOf(-1) }
    var downloaded by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(Space.x6),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Aura(glow = c.ink, intensity = 0.7f + 0.3f * breath, modifier = Modifier.size(76.dp)) {
            BrandMark(size = 30.dp, color = c.ink)
        }
        Spacer(Modifier.height(Space.x4))
        Text("Update required", style = MaterialTheme.typography.headlineLarge, color = c.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Space.x3))
        Text(
            "Version ${info.versionName} is available. Update now to continue using StudiKitEZ.",
            style = MaterialTheme.typography.bodyMedium,
            color = c.muted,
            textAlign = TextAlign.Center,
        )
        if (info.notes.isNotBlank()) {
            Spacer(Modifier.height(Space.x3))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(R.card))
                    .background(c.alt)
                    .padding(Space.x3),
            ) {
                Text(
                    info.notes.take(600),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.ink,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(Space.x5))
        if (progress >= 0) {
            ProgressLine(progress / 100f)
            Spacer(Modifier.height(Space.x2))
            Text("Downloading update... $progress%", style = MaterialTheme.typography.labelMedium, color = c.ink)
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(Space.x3))
            ErrorNote(error)
        }
        if (note.isNotBlank()) {
            Spacer(Modifier.height(Space.x3))
            Text(note, style = MaterialTheme.typography.labelMedium, color = c.muted, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(Space.x4))
        MonoButton(
            text = when {
                progress >= 0 -> "Downloading... $progress%"
                downloaded != null -> "Install update"
                else -> "Update now"
            },
            busy = progress >= 0,
            enabled = progress < 0,
            aura = progress < 0,
            onClick = {
                val file = downloaded
                if (file != null) {
                    error = ""
                    val problem = installApk(context, file)
                    note = problem ?: "Follow the installer to finish the update."
                    return@MonoButton
                }
                scope.launch {
                    error = ""
                    note = ""
                    progress = 0
                    runCatching {
                        withContext(Dispatchers.IO) {
                            downloadApk(context, info.url) { pct -> progress = pct }
                        }
                    }.onSuccess { f ->
                        progress = -1
                        downloaded = f
                        note = "Download complete (${f.length() / (1024 * 1024)} MB). Tap Install update."
                    }.onFailure { e ->
                        progress = -1
                        error = e.message ?: "Download failed. Check your network and try again."
                    }
                }
            },
        )
        Spacer(Modifier.height(Space.x3))
        Text(
            "App version ${BuildConfig.VERSION_NAME} is too old. This screen closes after the update.",
            style = MaterialTheme.typography.labelSmall,
            color = c.muted,
            textAlign = TextAlign.Center,
        )
    }
}

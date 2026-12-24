package studikitesz.avkings.app.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import studikitesz.avkings.app.BuildConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** An available APK update from a GitHub Release or the Firestore app doc. */
data class AvailableUpdate(
    val versionName: String,
    val versionCode: Int,
    val url: String,
    val notes: String = "",
    val sha256: String = "",
    val force: Boolean = false,
)

/**
 * Checks GitHub Releases for a newer signed APK. Android does not allow a
 * normal app to install silently, so the flow is: check → download in-app
 * with progress → verify SHA-256 (when the release provides a digest) →
 * open the system installer for the user's single confirmation tap.
 */
object Updates {

    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/AVkings/Studiaep/releases/latest"

    suspend fun checkGitHub(): AvailableUpdate? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "StudiKitEZ/${BuildConfig.VERSION_CODE} (Android)")
            }
            val text = connection.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            val tag = root.optString("tag_name").removePrefix("v").trim()
            val code = tag.filter { it.isDigit() }.toIntOrNull() ?: return@runCatching null
            if (code <= BuildConfig.VERSION_CODE) return@runCatching null
            val assets = root.optJSONArray("assets") ?: return@runCatching null
            var release: JSONObject? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                if (asset.optString("name") == "app-release.apk") {
                    release = asset
                    break
                }
            }
            val asset = release ?: return@runCatching null
            val url = asset.optString("browser_download_url")
            if (url.isBlank()) return@runCatching null
            AvailableUpdate(
                versionName = root.optString("name").ifBlank { "v$code" },
                versionCode = code,
                url = url,
                notes = root.optString("body").take(400),
                sha256 = asset.optString("digest").removePrefix("sha256:"),
                force = false,
            )
        }.getOrNull()
    }

    fun apkFile(context: Context): File = File(context.cacheDir, "update.apk").apply {
        parentFile?.mkdirs()
    }

    /** Downloads [url] into [target], reporting 0..1 (or -1 if length unknown). */
    suspend fun download(
        url: String,
        target: File,
        onProgress: (Float) -> Unit,
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            target.parentFile?.mkdirs()
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 120_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "StudiKitEZ/${BuildConfig.VERSION_CODE} (Android)")
            }
            val total = connection.contentLengthLong
            var done = 0L
            var lastEmit = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit > 120 || done >= total) {
                            lastEmit = now
                            onProgress(if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else -1f)
                        }
                    }
                }
            }
            onProgress(1f)
            true
        }.getOrDefault(false)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verify(file: File, expectedSha256: String): Boolean =
        expectedSha256.isBlank() || sha256(file).equals(expectedSha256, ignoreCase = true)

    /* ---- downloaded-but-not-installed state (survives restarts) ----
       Flow: an update may be downloaded while the user keeps using the app;
       once the download is complete + verified, the update becomes REQUIRED:
       the app stays locked on the install prompt until the new version is
       installed. Stored in SharedPreferences so killing the app cannot
       dodge the lock; cleared automatically once the installed version
       catches up (or if the cached APK disappears/fails verification). */
    private fun pendingPrefs(context: Context) =
        context.getSharedPreferences("sk_pending_update", Context.MODE_PRIVATE)

    fun savePending(context: Context, versionName: String, versionCode: Int, url: String, notes: String, sha256: String) {
        pendingPrefs(context).edit()
            .putString("versionName", versionName)
            .putInt("versionCode", versionCode)
            .putString("url", url)
            .putString("notes", notes)
            .putString("sha256", sha256)
            .apply()
    }

    fun clearPending(context: Context) {
        pendingPrefs(context).edit().clear().apply()
    }

    fun pending(context: Context): AvailableUpdate? {
        val p = pendingPrefs(context)
        val code = p.getInt("versionCode", 0)
        if (code <= 0) return null
        if (code <= BuildConfig.VERSION_CODE) {
            clearPending(context)
            return null
        }
        val file = apkFile(context)
        if (!file.exists() || file.length() == 0L) return null
        val upd = AvailableUpdate(
            versionName = p.getString("versionName", "").orEmpty().ifBlank { "v$code" },
            versionCode = code,
            url = p.getString("url", "").orEmpty(),
            notes = p.getString("notes", "").orEmpty(),
            sha256 = p.getString("sha256", "").orEmpty(),
        )
        return upd.takeIf { it.url.isNotBlank() && verify(file, it.sha256) }
    }

    /** Opens the system installer. Android requires the user's tap here. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (Build.VERSION.SDK_INT >= 28) {
                // Unknown-app installs are gated by a per-app setting on
                // modern Android; the system prompt handles denial.
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(intent)
    }
}

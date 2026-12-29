package com.saifuldeen.drivereportstudio

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ReleaseInfo(
    val versionName: String,
    val downloadUrl: String,
    val notes: String,
)

object AppUpdater {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/saifaldeenalani1-alt/DriveReportStudio/releases/latest"

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun checkForUpdate(): ReleaseInfo? = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val json = JSONObject(res.body?.string() ?: return@withContext null)
                val tag = json.optString("tag_name", "").trim().removePrefix("v")
                if (tag.isBlank() || !isNewerVersion(tag, BuildConfig.VERSION_NAME)) {
                    return@withContext null
                }

                var apkUrl = ""
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        val name = a.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = a.optString("browser_download_url", "")
                            break
                        }
                    }
                }
                if (apkUrl.isBlank()) return@withContext null

                ReleaseInfo(
                    versionName = tag,
                    downloadUrl = apkUrl,
                    notes = json.optString("body", "").trim(),
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadUpdate(
        context: Context,
        url: String,
        onProgress: (pct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File? = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.cacheDir, "apk_updates")
            if (!dir.exists()) dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val outFile = File(dir, "DriveReportStudio-update.apk")

            val req = Request.Builder().url(url).build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val body = res.body ?: return@withContext null
                val total = body.contentLength()
                var downloaded = 0L
                val buf = ByteArray(16 * 1024)
                var lastEmit = 0L

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 150) {
                                lastEmit = now
                                val pct = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else -1
                                withContext(Dispatchers.Main) {
                                    onProgress(pct, downloaded, total)
                                }
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    onProgress(100, downloaded, if (total > 0) total else downloaded)
                }
            }
            if (outFile.exists() && outFile.length() > 0) outFile else null
        } catch (_: Exception) {
            null
        }
    }

    fun installApk(context: Context, apkFile: File): Boolean {
        return try {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val cParts = current.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }
}

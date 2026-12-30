package com.saifuldeen.drivereportstudio

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class SyncResult(
    val success: Boolean,
    val downloadedCount: Int,
    val skippedCount: Int,
    val message: String,
)

object DriveApi {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
    private const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
    private const val SCOPE = "https://www.googleapis.com/auth/drive.readonly"

    suspend fun authenticateWithLoopback(context: Context, prefs: Prefs): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (prefs.clientId.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException("يرجى إدخال Client ID في الإعدادات أولاً.")
                )
            }

            var server: ServerSocket? = null
            try {
                server = ServerSocket(0, 10)
                server.soTimeout = 180_000
                val redirectUri = "http://127.0.0.1:${server.localPort}"

                val authUri = Uri.parse(AUTH_URL).buildUpon()
                    .appendQueryParameter("client_id", prefs.clientId)
                    .appendQueryParameter("redirect_uri", redirectUri)
                    .appendQueryParameter("response_type", "code")
                    .appendQueryParameter("scope", SCOPE)
                    .appendQueryParameter("access_type", "offline")
                    .appendQueryParameter("prompt", "consent")
                    .build()

                withContext(Dispatchers.Main) {
                    val customTabs = CustomTabsIntent.Builder().build()
                    customTabs.launchUrl(context, authUri)
                }

                var code: String? = null
                var error: String? = null
                val deadline = System.currentTimeMillis() + 180_000

                while (System.currentTimeMillis() < deadline) {
                    val socket = server.accept()
                    socket.soTimeout = 5_000
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                    val requestLine = runCatching { reader.readLine() }.getOrNull() ?: ""
                    if (requestLine.isBlank()) {
                        runCatching { socket.close() }
                        continue
                    }

                    val candidateCode = extractQueryParam(requestLine, "code")
                    val candidateError = extractQueryParam(requestLine, "error")

                    if (candidateCode == null && candidateError == null) {
                        val emptyResp = "HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n"
                        runCatching {
                            socket.getOutputStream().write(emptyResp.toByteArray(Charsets.UTF_8))
                            socket.getOutputStream().flush()
                            socket.close()
                        }
                        continue
                    }

                    code = candidateCode
                    error = candidateError

                    val html = if (code != null) {
                        "<html><body dir='rtl' style='font-family:sans-serif;text-align:center;padding:40px'><h2>تم تسجيل الدخول بنجاح ✔</h2><p>يمكنك العودة الآن إلى التطبيق.</p></body></html>"
                    } else {
                        "<html><body dir='rtl' style='font-family:sans-serif;text-align:center;padding:40px'><h2>فشل تسجيل الدخول</h2><p>${error ?: "تم الإلغاء"}</p></body></html>"
                    }
                    val bodyBytes = html.toByteArray(Charsets.UTF_8)
                    val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
                    runCatching {
                        val out = socket.getOutputStream()
                        out.write(header.toByteArray(Charsets.UTF_8))
                        out.write(bodyBytes)
                        out.flush()
                        socket.shutdownOutput()
                        socket.close()
                    }
                    break
                }

                if (code == null) {
                    return@withContext Result.failure(IllegalStateException(error ?: "انتهت المهلة أو لم يتم استلام رمز الدخول"))
                }

                val tokenRes = exchangeCodeForToken(prefs, code, redirectUri)
                withContext(Dispatchers.Main) {
                    val backIntent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(backIntent) }
                }
                tokenRes
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { server?.close() }
            }
        }

    private fun extractQueryParam(requestLine: String, key: String): String? {
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null
        val uri = Uri.parse("http://localhost${parts[1]}")
        return uri.getQueryParameter(key)
    }

    private fun exchangeCodeForToken(prefs: Prefs, code: String, redirectUri: String): Result<Unit> {
        val form = FormBody.Builder()
            .add("code", code)
            .add("client_id", prefs.clientId)
            .add("redirect_uri", redirectUri)
            .add("grant_type", "authorization_code")
            .apply {
                if (prefs.clientSecret.isNotBlank()) {
                    add("client_secret", prefs.clientSecret)
                }
            }
            .build()

        val req = Request.Builder().url(TOKEN_URL).post(form).build()
        http.newCall(req).execute().use { res ->
            val body = res.body?.string() ?: ""
            if (!res.isSuccessful) {
                return Result.failure(IllegalStateException("فشل استبدال الرمز: $body"))
            }
            val json = JSONObject(body)
            prefs.accessToken = json.getString("access_token")
            if (json.has("refresh_token")) {
                prefs.refreshToken = json.getString("refresh_token")
            }
            val expiresIn = json.optLong("expires_in", 3600)
            prefs.tokenExpiresAt = System.currentTimeMillis() + (expiresIn - 60) * 1000
            return Result.success(Unit)
        }
    }

    private fun ensureValidAccessToken(prefs: Prefs): String {
        if (prefs.accessToken.isNotBlank() && System.currentTimeMillis() < prefs.tokenExpiresAt) {
            return prefs.accessToken
        }
        val refresh = prefs.refreshToken
        if (refresh.isBlank()) {
            throw IllegalStateException("الحساب غير متصل. يرجى إعادة تسجيل الدخول.")
        }
        val form = FormBody.Builder()
            .add("client_id", prefs.clientId)
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .apply {
                if (prefs.clientSecret.isNotBlank()) {
                    add("client_secret", prefs.clientSecret)
                }
            }
            .build()

        val req = Request.Builder().url(TOKEN_URL).post(form).build()
        http.newCall(req).execute().use { res ->
            val body = res.body?.string() ?: ""
            if (!res.isSuccessful) {
                throw IllegalStateException("فشل تحديث رمز الدخول: $body")
            }
            val json = JSONObject(body)
            prefs.accessToken = json.getString("access_token")
            val expiresIn = json.optLong("expires_in", 3600)
            prefs.tokenExpiresAt = System.currentTimeMillis() + (expiresIn - 60) * 1000
            return prefs.accessToken
        }
    }

    suspend fun syncTodayFolder(
        context: Context,
        prefs: Prefs,
        onProgress: ((msg: String, current: Int, total: Int) -> Unit)? = null,
    ): SyncResult = withContext(Dispatchers.IO) {
        try {
            StorageManager.cleanupOldReports(context, prefs.retentionDays)
            val token = ensureValidAccessToken(prefs)
            val todayStr = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))

            onProgress?.invoke("البحث عن المجلد: ${prefs.driveFolderName}", 0, 0)
            val parentId = findFolderId(token, prefs.driveFolderName, parentId = null)
                ?: return@withContext SyncResult(
                    false, 0, 0, "لم يتم العثور على المجلد '${prefs.driveFolderName}' في Google Drive."
                )

            onProgress?.invoke("البحث عن مجلد اليوم: $todayStr", 0, 0)
            val todayId = findFolderId(token, todayStr, parentId = parentId)
                ?: return@withContext SyncResult(
                    false, 0, 0, "مجلد اليوم ($todayStr) غير موجود بعد في Google Drive."
                )

            val localTodayDir = StorageManager.getDateDir(context, todayStr)
            val pendingDownloads = mutableListOf<Pair<String, File>>()
            var skipped = 0

            onProgress?.invoke("جاري حصر ملفات اليوم...", 0, 0)
            fun collectRecursive(driveFolderId: String, localDir: File) {
                if (!localDir.exists()) localDir.mkdirs()
                val children = listFolderChildren(token, driveFolderId)
                for (child in children) {
                    if (child.mimeType == "application/vnd.google-apps.folder") {
                        collectRecursive(child.id, File(localDir, sanitizeName(child.name)))
                    } else {
                        val target = File(localDir, sanitizeName(child.name))
                        if (target.exists() && (StorageManager.isFileResized(localTodayDir, target) || StorageManager.isFileMuted(localTodayDir, target) || (child.size > 0 && target.length() == child.size))) {
                            skipped++
                        } else {
                            pendingDownloads.add(child.id to target)
                        }
                    }
                }
            }

            collectRecursive(todayId, localTodayDir)
            val total = pendingDownloads.size
            var downloaded = 0

            for ((fileId, target) in pendingDownloads) {
                downloaded++
                onProgress?.invoke("تنزيل ($downloaded/$total): ${target.parentFile?.name}/${target.name}", downloaded, total)
                downloadFile(token, fileId, target)
            }

            val msg = "تمت المزامنة: نُزّل $downloaded ملفاً (تم تخطي $skipped موجود مسبقاً)."
            prefs.lastSyncStatus = msg
            SyncResult(true, downloaded, skipped, msg)
        } catch (e: Exception) {
            val err = "فشلت المزامنة: ${e.message}"
            prefs.lastSyncStatus = err
            SyncResult(false, 0, 0, err)
        }
    }

    private data class DriveEntry(
        val id: String,
        val name: String,
        val mimeType: String,
        val size: Long,
    )

    private fun findFolderId(token: String, name: String, parentId: String?): String? {
        val escaped = name.replace("'", "\\'")
        val q = buildString {
            append("name = '$escaped' and mimeType = 'application/vnd.google-apps.folder' and trashed = false")
            if (parentId != null) {
                append(" and '$parentId' in parents")
            }
        }
        val encodedQ = URLEncoder.encode(q, "UTF-8")
        val url = "$DRIVE_FILES_URL?q=$encodedQ&fields=files(id,name)&pageSize=10"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Drive API ${res.code}")
            val files = JSONObject(res.body?.string() ?: "{}").optJSONArray("files") ?: return null
            if (files.length() == 0) return null
            return files.getJSONObject(0).getString("id")
        }
    }

    private fun listFolderChildren(token: String, folderId: String): List<DriveEntry> {
        val list = mutableListOf<DriveEntry>()
        var pageToken: String? = null
        do {
            val q = URLEncoder.encode("'$folderId' in parents and trashed = false", "UTF-8")
            val pt = if (pageToken != null) "&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}" else ""
            val url = "$DRIVE_FILES_URL?q=$q&fields=nextPageToken,files(id,name,mimeType,size)&pageSize=200$pt"
            val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) throw IllegalStateException("Drive API ${res.code}")
                val json = JSONObject(res.body?.string() ?: "{}")
                val arr = json.optJSONArray("files")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        list.add(
                            DriveEntry(
                                id = obj.getString("id"),
                                name = obj.getString("name"),
                                mimeType = obj.getString("mimeType"),
                                size = obj.optString("size", "0").toLongOrNull() ?: 0L,
                            )
                        )
                    }
                }
                pageToken = if (json.has("nextPageToken")) json.getString("nextPageToken") else null
            }
        } while (pageToken != null)
        return list
    }

    private fun downloadFile(token: String, fileId: String, dest: File) {
        val tmp = File(dest.parentFile, "${dest.name}.part")
        val url = "$DRIVE_FILES_URL/$fileId?alt=media"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("Download failed ${res.code}")
            res.body?.byteStream()?.use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
        if (dest.exists()) dest.delete()
        tmp.renameTo(dest)
    }

    private fun sanitizeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|]"), "_")
}

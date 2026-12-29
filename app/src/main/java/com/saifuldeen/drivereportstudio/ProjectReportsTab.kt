package com.saifuldeen.drivereportstudio

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.print.PrintManager
import android.provider.MediaStore
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewClientCompat
import java.io.File
import java.io.FileOutputStream

private const val REPORTS_APP_URL = "https://appassets.androidplatform.net/assets/index.html"
private const val DOWNLOADS_SUBDIR = "التقرير اليومي للمشاريع"

private class FileChooserHolder {
    var callback: ValueCallback<Array<Uri>>? = null
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ProjectReportsTab(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val chooserHolder = remember { FileChooserHolder() }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        chooserHolder.callback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        chooserHolder.callback = null
    }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                OutlinedButton(
                    onClick = {
                        webViewRef?.evaluateJavascript(
                            "window.autoMarkTodayFromFolders && window.autoMarkTodayFromFolders(true);",
                            null,
                        )
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("تأشير تلقائي لليوم (✓ / ✗)", fontSize = 12.sp)
                }
            }
        }

        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
            val assetLoader = WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(ctx))
                .build()

            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                isFocusable = true
                isFocusableInTouchMode = true
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    @Suppress("DEPRECATION")
                    databaseEnabled = true
                    allowFileAccess = true
                    allowContentAccess = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    textZoom = 100
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }

                webViewClient = object : WebViewClientCompat() {
                    override fun shouldInterceptRequest(
                        view: WebView,
                        request: WebResourceRequest,
                    ): WebResourceResponse? {
                        return assetLoader.shouldInterceptRequest(request.url)
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onJsAlert(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        result: JsResult?,
                    ): Boolean {
                        AlertDialog.Builder(ctx)
                            .setMessage(message ?: "")
                            .setPositiveButton("حسناً") { _, _ -> result?.confirm() }
                            .setOnCancelListener { result?.cancel() }
                            .show()
                        return true
                    }

                    override fun onJsConfirm(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        result: JsResult?,
                    ): Boolean {
                        AlertDialog.Builder(ctx)
                            .setMessage(message ?: "")
                            .setPositiveButton("نعم") { _, _ -> result?.confirm() }
                            .setNegativeButton("إلغاء") { _, _ -> result?.cancel() }
                            .setOnCancelListener { result?.cancel() }
                            .show()
                        return true
                    }

                    override fun onShowFileChooser(
                        webView: WebView?,
                        callback: ValueCallback<Array<Uri>>?,
                        params: FileChooserParams?,
                    ): Boolean {
                        chooserHolder.callback?.onReceiveValue(null)
                        chooserHolder.callback = callback
                        return try {
                            filePickerLauncher.launch(arrayOf("*/*"))
                            true
                        } catch (_: Exception) {
                            chooserHolder.callback = null
                            Toast.makeText(ctx, "تعذر فتح منتقي الملفات", Toast.LENGTH_SHORT).show()
                            false
                        }
                    }

                    override fun onPermissionRequest(request: PermissionRequest?) {
                        request?.deny()
                    }
                }

                addJavascriptInterface(ReportsAndroidBridge(ctx), "AndroidBridge")
                loadUrl(REPORTS_APP_URL)
                webViewRef = this
            }
        }
    )
    }
}

private class ReportsAndroidBridge(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastPrintView: WebView? = null

    @JavascriptInterface
    fun getTodayFoldersJson(): String {
        val folders = StorageManager.listTodayFolderNames(context)
        return JSONArray(folders).toString()
    }

    @JavascriptInterface
    fun shareImageBase64(filename: String, mime: String, base64: String) {
        try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            StorageManager.clearPreparedShareDir(context)
            val outFile = File(StorageManager.getPreparedShareDir(context), filename)
            FileOutputStream(outFile).use { it.write(bytes) }

            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, outFile)

            mainHandler.post {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mime.ifBlank { "image/png" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val pm = context.packageManager
                    for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                        val ok = runCatching { pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES); true }.getOrDefault(false)
                        if (ok) { setPackage(pkg); break }
                    }
                }
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {
                    intent.setPackage(null)
                    context.startActivity(Intent.createChooser(intent, "إرسال التقرير عبر واتساب"))
                }
            }
        } catch (e: Exception) {
            toast("تعذر مشاركة الصورة: ${e.message}")
        }
    }

    @JavascriptInterface
    fun saveBase64(filename: String, mime: String, base64: String) {
        try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val location = saveToDownloads(filename, mime, bytes)
            toast("تم الحفظ في: $location")
        } catch (e: Exception) {
            toast("تعذر حفظ الملف: ${e.message}")
        }
    }

    @JavascriptInterface
    fun printHtml(html: String) {
        mainHandler.post {
            try {
                lastPrintView?.destroy()
                val printView = WebView(context).apply {
                    settings.javaScriptEnabled = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            val pm = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                            val jobName = "التقرير اليومي للمشاريع"
                            pm.print(jobName, view.createPrintDocumentAdapter(jobName), null)
                        }
                    }
                }
                lastPrintView = printView
                printView.loadDataWithBaseURL(REPORTS_APP_URL, html, "text/html", "utf-8", null)
            } catch (e: Exception) {
                toast("تعذر فتح نافذة الطباعة: ${e.message}")
            }
        }
    }

    @JavascriptInterface
    fun toast(msg: String) {
        mainHandler.post {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun saveToDownloads(filename: String, mime: String, bytes: ByteArray): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBDIR",
                )
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("تعذر إنشاء الملف في مجلد التنزيلات")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("تعذر الكتابة في الملف")
            "التنزيلات/$DOWNLOADS_SUBDIR/$filename"
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                DOWNLOADS_SUBDIR,
            )
            if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("تعذر إنشاء مجلد التنزيلات")
            val outFile = File(dir, filename)
            FileOutputStream(outFile).use { it.write(bytes) }
            outFile.absolutePath
        }
    }
}

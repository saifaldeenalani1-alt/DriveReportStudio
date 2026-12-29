package com.saifuldeen.drivereportstudio

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZohoCleanerTab(prefs: Prefs, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(prefs.zohoEntriesUrl) }
    var statusMsg by remember { mutableStateOf("سجّل الدخول وافتح صفحة الردود (Entries)") }
    var isLoading by remember { mutableStateOf(false) }

    BackHandler(enabled = webViewRef?.canGoBack() == true) {
        webViewRef?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            CookieManager.getInstance().flush()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text("تنظيف ردود Zoho Forms", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        statusMsg,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            actions = {
                IconButton(onClick = { webViewRef?.reload() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "تحديث")
                }
                IconButton(onClick = {
                    val url = webViewRef?.url ?: currentUrl
                    prefs.zohoEntriesUrl = url
                    statusMsg = "تم حفظ رابط صفحة الردود"
                    Toast.makeText(context, "تم حفظ الرابط الحالي لصفحة الردود", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = "حفظ الرابط")
                }
            }
        )

        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        // Action bar for automated selection & deletion
        Surface(tonalElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        val js = buildSelectAllEntriesJs()
                        webViewRef?.evaluateJavascript(js) { result ->
                            val clean = result?.trim('"') ?: "0"
                            statusMsg = "تم تحديد جميع الردود المعروضة ($clean)"
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("تحديد جميع الردود", fontSize = 11.sp, maxLines = 1)
                }

                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB00020)),
                    onClick = {
                        val js = buildClickDeleteJs()
                        webViewRef?.evaluateJavascript(js) { result ->
                            val clean = result?.trim('"') ?: ""
                            statusMsg = if (clean == "CLICKED") {
                                "تم الضغط على حذف — تأكد من نافذة التأكيد"
                            } else {
                                "لم يُعثر على زر الحذف تلقائياً، اضغط حذف من الصفحة"
                            }
                        }
                    },
                    modifier = Modifier.weight(0.85f),
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("حذف المحدد", fontSize = 11.sp, maxLines = 1)
                }
            }
        }

        AndroidView(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            factory = { ctx ->
                CookieManager.getInstance().setAcceptCookie(true)
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        @Suppress("DEPRECATION")
                        databaseEnabled = true
                        javaScriptCanOpenWindowsAutomatically = true
                        setSupportMultipleWindows(false)
                        allowContentAccess = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        val defaultUa = WebSettings.getDefaultUserAgent(ctx)
                        userAgentString = defaultUa.replace("; wv)", ")").replace("; wv", "")
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        builtInZoomControls = true
                        displayZoomControls = false
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = false

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            isLoading = true
                            if (url != null) currentUrl = url
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            isLoading = false
                            if (url != null) currentUrl = url
                            CookieManager.getInstance().flush()
                        }
                    }
                    webChromeClient = WebChromeClient()
                    loadUrl(prefs.zohoEntriesUrl)
                    webViewRef = this
                }
            }
        )
    }
}

private fun buildSelectAllEntriesJs(): String {
    return """
        (function() {
            function selectInDoc(doc) {
                var headerCb = doc.querySelector('thead input[type="checkbox"], th input[type="checkbox"]');
                if (headerCb && headerCb.offsetParent !== null) {
                    if (!headerCb.checked) headerCb.click();
                }
                var count = 0;
                var rows = doc.querySelectorAll('tbody tr input[type="checkbox"], [role="row"] input[type="checkbox"], .entry-row input[type="checkbox"], .zf-entry-row input[type="checkbox"]');
                if (rows.length === 0) {
                    rows = doc.querySelectorAll('input[type="checkbox"]');
                }
                rows.forEach(function(cb) {
                    if (cb === headerCb) return;
                    if (cb.offsetParent !== null) {
                        if (!cb.checked) cb.click();
                        count++;
                    }
                });
                return count;
            }

            var total = selectInDoc(document);
            var iframes = document.querySelectorAll('iframe');
            iframes.forEach(function(f) {
                try {
                    if (f.contentDocument) total += selectInDoc(f.contentDocument);
                } catch(e) {}
            });
            return String(total);
        })();
    """.trimIndent()
}

private fun buildClickDeleteJs(): String {
    return """
        (function() {
            function findAndClick(doc) {
                var btns = doc.querySelectorAll('button, a, [role="button"], span[title]');
                for (var i = 0; i < btns.length; i++) {
                    var el = btns[i];
                    var txt = ((el.innerText || '') + ' ' + (el.getAttribute('title') || '') + ' ' + (el.getAttribute('aria-label') || '')).toLowerCase();
                    if (txt.indexOf('delete') !== -1 || txt.indexOf('حذف') !== -1) {
                        if (el.offsetParent !== null) {
                            el.click();
                            return true;
                        }
                    }
                }
                return false;
            }
            if (findAndClick(document)) return 'CLICKED';
            var iframes = document.querySelectorAll('iframe');
            for (var j = 0; j < iframes.length; j++) {
                try {
                    if (iframes[j].contentDocument && findAndClick(iframes[j].contentDocument)) return 'CLICKED';
                } catch(e) {}
            }
            return 'NOT_FOUND';
        })();
    """.trimIndent()
}

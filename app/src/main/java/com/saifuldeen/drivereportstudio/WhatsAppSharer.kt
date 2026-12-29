package com.saifuldeen.drivereportstudio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object WhatsAppSharer {
    private val INPUT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val BANNER_FMT = DateTimeFormatter.ofPattern("dd-MM-yyyy")

    fun buildDateBanner(dateStr: String): String {
        val date = runCatching { LocalDate.parse(dateStr, INPUT_FMT) }.getOrElse { LocalDate.now() }
        return "⬇️ ${date.format(BANNER_FMT)} ⬇️"
    }

    fun copyDateBannerToClipboard(context: Context, dateStr: String): String {
        val banner = buildDateBanner(dateStr)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Report Date", banner))
        return banner
    }

    fun shareDateBannerOnly(context: Context, dateStr: String) {
        val banner = copyDateBannerToClipboard(context, dateStr)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, banner)
            resolveWhatsAppPackage(context)?.let { setPackage(it) }
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            context.startActivity(Intent.createChooser(intent, "إرسال رسالة التاريخ"))
        }
    }

    fun shareMediaBatch(
        context: Context,
        files: List<File>,
        isVideo: Boolean,
        dateStr: String,
    ) {
        if (files.isEmpty()) return
        val authority = "${context.packageName}.fileprovider"
        val uris = ArrayList<Uri>(files.size)
        for (f in files) {
            uris.add(FileProvider.getUriForFile(context, authority, f))
        }

        val mime = if (isVideo) "video/*" else "image/jpeg"
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            resolveWhatsAppPackage(context)?.let { setPackage(it) }
        }

        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            intent.setPackage(null)
            context.startActivity(Intent.createChooser(intent, "إرسال عبر واتساب"))
        }
    }

    fun openVideoExternally(context: Context, file: File) {
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "لا يوجد مشغل فيديو متاح.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveWhatsAppPackage(context: Context): String? {
        val pm = context.packageManager
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val installed = runCatching {
                pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES)
                true
            }.getOrDefault(false)
            if (installed) return pkg
        }
        return null
    }
}

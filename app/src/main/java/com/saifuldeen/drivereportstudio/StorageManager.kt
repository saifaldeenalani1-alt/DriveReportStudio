package com.saifuldeen.drivereportstudio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class MediaFilter {
    ALL,
    IMAGES_ONLY,
    VIDEOS_ONLY,
}

data class MediaItem(
    val file: File,
    val projectName: String,
    val isVideo: Boolean,
) {
    val id: String get() = file.absolutePath
}

data class ProjectGroup(
    val projectName: String,
    val folder: File,
    val items: List<MediaItem>,
)

object StorageManager {
    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic")
    private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "avi", "3gp", "webm")
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun getReportsRoot(context: Context): File {
        val root = File(context.filesDir, "reports")
        if (!root.exists()) root.mkdirs()
        val nomedia = File(root, ".nomedia")
        if (!nomedia.exists()) nomedia.createNewFile()
        return root
    }

    fun getDateDir(context: Context, dateStr: String): File {
        val dir = File(getReportsRoot(context), dateStr)
        if (!dir.exists()) dir.mkdirs()
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) nomedia.createNewFile()
        return dir
    }

    private fun getResizedIndexFile(dateDir: File): File = File(dateDir, ".resized_index")

    fun loadResizedSet(dateDir: File): MutableSet<String> {
        val idx = getResizedIndexFile(dateDir)
        if (!idx.exists()) return mutableSetOf()
        return idx.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
    }

    fun markFileResized(dateDir: File, file: File) {
        val rel = file.relativeToOrSelf(dateDir).path
        val set = loadResizedSet(dateDir)
        if (set.add(rel)) {
            getResizedIndexFile(dateDir).appendText(rel + "\n")
        }
    }

    fun isFileResized(dateDir: File, file: File): Boolean {
        val rel = file.relativeToOrSelf(dateDir).path
        return rel in loadResizedSet(dateDir)
    }

    private fun getMutedIndexFile(dateDir: File): File = File(dateDir, ".muted_index")

    fun loadMutedSet(dateDir: File): MutableSet<String> {
        val idx = getMutedIndexFile(dateDir)
        if (!idx.exists()) return mutableSetOf()
        return idx.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet()
    }

    fun markFileMuted(dateDir: File, file: File) {
        val rel = file.relativeToOrSelf(dateDir).path
        val set = loadMutedSet(dateDir)
        if (set.add(rel)) {
            getMutedIndexFile(dateDir).appendText(rel + "\n")
        }
    }

    fun isFileMuted(dateDir: File, file: File): Boolean {
        val rel = file.relativeToOrSelf(dateDir).path
        return rel in loadMutedSet(dateDir)
    }

    fun getMutedCopyFile(dateDir: File, origFile: File): File {
        val rel = origFile.relativeToOrSelf(dateDir).path
        val cacheRoot = File(dateDir, ".muted_cache")
        val target = File(cacheRoot, "$rel.mp4")
        target.parentFile?.mkdirs()
        return target
    }

    fun unmarkFileMuted(dateDir: File, origFile: File): Boolean {
        val rel = origFile.relativeToOrSelf(dateDir).path
        val set = loadMutedSet(dateDir)
        val removed = set.remove(rel)
        if (removed) {
            getMutedIndexFile(dateDir).writeText(
                if (set.isEmpty()) "" else set.joinToString("\n") + "\n"
            )
        }
        val mutedCopy = getMutedCopyFile(dateDir, origFile)
        if (mutedCopy.exists()) mutedCopy.delete()
        return removed
    }

    fun resolveVideoFileForAction(context: Context, dateStr: String, origFile: File): File {
        val dateDir = getDateDir(context, dateStr)
        if (isFileMuted(dateDir, origFile)) {
            val mutedCopy = getMutedCopyFile(dateDir, origFile)
            if (mutedCopy.exists()) return mutedCopy
        }
        return origFile
    }

    fun importMediaToFolder(
        context: Context,
        dateStr: String,
        projectName: String,
        uris: List<Uri>,
    ): Int {
        if (uris.isEmpty()) return 0
        val dateDir = getDateDir(context, dateStr)
        val targetDir = if (projectName == "عام") dateDir else File(dateDir, projectName)
        if (!targetDir.exists()) targetDir.mkdirs()

        var imported = 0
        for (uri in uris) {
            val mime = context.contentResolver.getType(uri) ?: ""
            val displayName = queryDisplayName(context, uri)
            val fallbackExt = if (mime.startsWith("video/")) "mp4" else "jpg"
            val safeName = (displayName ?: "import_${System.currentTimeMillis()}.$fallbackExt")
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            val finalName = if ('.' in safeName) safeName else "$safeName.$fallbackExt"

            var dest = File(targetDir, finalName)
            if (dest.exists()) {
                val base = dest.nameWithoutExtension
                val ext = dest.extension
                dest = File(targetDir, "${base}_${System.currentTimeMillis() % 10000}.$ext")
            }

            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                }
                if (dest.exists() && dest.length() > 0) imported++
            }
        }
        return imported
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    fun getPreparedShareDir(context: Context): File {
        val dir = File(context.cacheDir, "prepared_share")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun clearPreparedShareDir(context: Context) {
        val dir = getPreparedShareDir(context)
        dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    fun cleanupOldReports(context: Context, retentionDays: Int): Int {
        val root = getReportsRoot(context)
        val today = LocalDate.now()
        var deletedCount = 0
        root.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val parsed = runCatching { LocalDate.parse(child.name, DATE_FMT) }.getOrNull()
                if (parsed != null) {
                    val ageDays = ChronoUnit.DAYS.between(parsed, today)
                    if (ageDays >= retentionDays) {
                        if (child.deleteRecursively()) {
                            deletedCount++
                        }
                    }
                }
            }
        }
        return deletedCount
    }

    fun listAvailableDates(context: Context): List<String> {
        val root = getReportsRoot(context)
        return root.listFiles()
            ?.filter { it.isDirectory && runCatching { LocalDate.parse(it.name, DATE_FMT) }.isSuccess }
            ?.map { it.name }
            ?.sortedDescending()
            ?: emptyList()
    }

    fun listTodayFolderNames(context: Context): List<String> {
        val todayStr = LocalDate.now().format(DATE_FMT)
        val dateDir = File(getReportsRoot(context), todayStr)
        if (!dateDir.exists()) return emptyList()
        return dateDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.map { it.name }
            ?: emptyList()
    }

    fun loadProjectGroups(
        context: Context,
        dateStr: String,
        filter: MediaFilter,
    ): List<ProjectGroup> {
        val dateDir = File(getReportsRoot(context), dateStr)
        if (!dateDir.exists()) return emptyList()

        val groups = mutableListOf<ProjectGroup>()

        // Direct files inside date folder (if any)
        val rootItems = collectMedia(dateDir, "عام", filter)
        if (rootItems.isNotEmpty()) {
            groups.add(ProjectGroup("عام", dateDir, rootItems))
        }

        // Original project subfolders
        val subDirs = dateDir.listFiles()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name }
            ?: emptyList()

        for (sub in subDirs) {
            val items = collectMediaRecursive(sub, sub.name, filter)
            if (items.isNotEmpty()) {
                groups.add(ProjectGroup(sub.name, sub, items))
            }
        }
        return groups
    }

    private fun collectMedia(dir: File, projectName: String, filter: MediaFilter): List<MediaItem> {
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.mapNotNull { file -> toMediaItem(file, projectName, filter) }
            ?.sortedBy { it.file.name }
            ?: emptyList()
    }

    private fun collectMediaRecursive(dir: File, projectName: String, filter: MediaFilter): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        dir.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                toMediaItem(file, projectName, filter)?.let { out.add(it) }
            }
        return out.sortedBy { it.file.name }
    }

    private fun toMediaItem(file: File, projectName: String, filter: MediaFilter): MediaItem? {
        val ext = file.extension.lowercase()
        val isImg = ext in IMAGE_EXTS
        val isVid = ext in VIDEO_EXTS
        if (!isImg && !isVid) return null
        return when (filter) {
            MediaFilter.ALL -> MediaItem(file, projectName, isVid)
            MediaFilter.IMAGES_ONLY -> if (isImg) MediaItem(file, projectName, false) else null
            MediaFilter.VIDEOS_ONLY -> if (isVid) MediaItem(file, projectName, true) else null
        }
    }
}

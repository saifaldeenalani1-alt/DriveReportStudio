package com.saifuldeen.drivereportstudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

object ImageProcessor {
    const val TARGET_WIDTH = 1200
    const val TARGET_HEIGHT = 900

    suspend fun resizeAllImagesInPlace(
        context: Context,
        dateStr: String,
        sourceFiles: List<File>,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): Int = withContext(Dispatchers.IO) {
        val dateDir = StorageManager.getDateDir(context, dateStr)
        var converted = 0
        sourceFiles.forEachIndexed { index, src ->
            onProgress?.invoke(index + 1, sourceFiles.size)
            if (StorageManager.isFileResized(dateDir, src)) {
                return@forEachIndexed
            }
            val tmp = File(src.parentFile, "${src.name}.tmp1200.jpg")
            if (resizeSingleImage(src, tmp)) {
                if (src.delete() && tmp.renameTo(src)) {
                    StorageManager.markFileResized(dateDir, src)
                    converted++
                } else {
                    tmp.delete()
                }
            } else {
                tmp.delete()
            }
        }
        converted
    }

    suspend fun resizeBatchTo1200x900(
        context: Context,
        sourceFiles: List<File>,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<File> = withContext(Dispatchers.IO) {
        StorageManager.clearPreparedShareDir(context)
        val outDir = StorageManager.getPreparedShareDir(context)
        val result = mutableListOf<File>()

        sourceFiles.forEachIndexed { index, src ->
            onProgress?.invoke(index + 1, sourceFiles.size)
            val outFile = File(outDir, "img_${index + 1}_${src.nameWithoutExtension}.jpg")
            if (resizeSingleImage(src, outFile)) {
                result.add(outFile)
            }
        }
        result
    }

    private fun resizeSingleImage(src: File, dest: File): Boolean {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(src.absolutePath, boundsOpts)
            val rawW = boundsOpts.outWidth
            val rawH = boundsOpts.outHeight
            if (rawW <= 0 || rawH <= 0) return false

            var sampleSize = 1
            while (rawW / sampleSize > TARGET_WIDTH * 2 && rawH / sampleSize > TARGET_HEIGHT * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(src.absolutePath, decodeOpts) ?: return false
            val oriented = applyExifOrientation(src, decoded)
            if (oriented !== decoded) decoded.recycle()

            val srcW = oriented.width
            val srcH = oriented.height
            val scale = max(TARGET_WIDTH.toFloat() / srcW, TARGET_HEIGHT.toFloat() / srcH)
            val scaledW = (srcW * scale).roundToInt().coerceAtLeast(TARGET_WIDTH)
            val scaledH = (srcH * scale).roundToInt().coerceAtLeast(TARGET_HEIGHT)

            val scaled = Bitmap.createScaledBitmap(oriented, scaledW, scaledH, true)
            if (scaled !== oriented) oriented.recycle()

            val cropX = ((scaledW - TARGET_WIDTH) / 2).coerceAtLeast(0)
            val cropY = ((scaledH - TARGET_HEIGHT) / 2).coerceAtLeast(0)
            val finalBmp = Bitmap.createBitmap(scaled, cropX, cropY, TARGET_WIDTH, TARGET_HEIGHT)
            if (finalBmp !== scaled) scaled.recycle()

            FileOutputStream(dest).use { fos ->
                finalBmp.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            finalBmp.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun applyExifOrientation(file: File, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    suspend fun cropImageInPlace(
        context: Context,
        dateStr: String,
        src: File,
        normLeft: Float,
        normTop: Float,
        normRight: Float,
        normBottom: Float,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val decoded = BitmapFactory.decodeFile(src.absolutePath) ?: return@withContext false
            val oriented = applyExifOrientation(src, decoded)
            if (oriented !== decoded) decoded.recycle()

            val w = oriented.width
            val h = oriented.height
            val left = (normLeft.coerceIn(0f, 0.95f) * w).roundToInt()
            val top = (normTop.coerceIn(0f, 0.95f) * h).roundToInt()
            val right = (normRight.coerceIn(normLeft + 0.05f, 1f) * w).roundToInt()
            val bottom = (normBottom.coerceIn(normTop + 0.05f, 1f) * h).roundToInt()
            val cropW = (right - left).coerceAtLeast(10)
            val cropH = (bottom - top).coerceAtLeast(10)

            val cropped = Bitmap.createBitmap(oriented, left, top, cropW, cropH)
            if (cropped !== oriented) oriented.recycle()

            val tmp = File(src.parentFile, "${src.name}.crop.jpg")
            FileOutputStream(tmp).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            cropped.recycle()

            if (src.delete() && tmp.renameTo(src)) {
                val dateDir = StorageManager.getDateDir(context, dateStr)
                StorageManager.markFileResized(dateDir, src)
                true
            } else {
                tmp.delete()
                false
            }
        } catch (_: Exception) {
            false
        }
    }
}

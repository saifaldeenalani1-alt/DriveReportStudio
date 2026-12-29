package com.saifuldeen.drivereportstudio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

object VideoProcessor {

    suspend fun muteVideosInPlace(
        context: Context,
        dateStr: String,
        files: List<File>,
        onProgress: ((Int, Int) -> Unit)? = null,
    ): Int = withContext(Dispatchers.IO) {
        val dateDir = StorageManager.getDateDir(context, dateStr)
        var mutedCount = 0

        files.forEachIndexed { index, src ->
            onProgress?.invoke(index + 1, files.size)
            val mutedDest = StorageManager.getMutedCopyFile(dateDir, src)
            if (StorageManager.isFileMuted(dateDir, src) && mutedDest.exists()) {
                return@forEachIndexed
            }
            val tmp = File(mutedDest.parentFile, "${mutedDest.name}.tmp")
            if (remuxWithoutAudio(src, tmp)) {
                if (mutedDest.exists()) mutedDest.delete()
                if (tmp.renameTo(mutedDest)) {
                    StorageManager.markFileMuted(dateDir, src)
                    mutedCount++
                } else {
                    tmp.delete()
                }
            } else {
                tmp.delete()
            }
        }
        mutedCount
    }

    suspend fun unmuteVideos(
        context: Context,
        dateStr: String,
        files: List<File>,
    ): Int = withContext(Dispatchers.IO) {
        val dateDir = StorageManager.getDateDir(context, dateStr)
        var count = 0
        for (f in files) {
            if (StorageManager.unmarkFileMuted(dateDir, f)) {
                count++
            }
        }
        count
    }

    private fun remuxWithoutAudio(src: File, dest: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(src.absolutePath)

            var videoTrackIndex = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndex = i
                    videoFormat = format
                    break
                }
            }
            if (videoTrackIndex < 0 || videoFormat == null) return false

            val rotation = readVideoRotation(src)
            muxer = MediaMuxer(dest.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (rotation != 0) {
                muxer.setOrientationHint(rotation)
            }

            val muxerTrackIndex = muxer.addTrack(videoFormat)
            extractor.selectTrack(videoTrackIndex)

            val maxInputSize = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
            } else {
                1024 * 1024
            }
            val buffer = ByteBuffer.allocate(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()

            muxer.start()
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime
                @Suppress("DEPRECATION")
                bufferInfo.flags = extractor.sampleFlags

                muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                extractor.advance()
            }
            muxer.stop()
            true
        } catch (_: Exception) {
            false
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun readVideoRotation(file: File): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }
}

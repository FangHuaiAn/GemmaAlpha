package com.example.gemmaalpha.download

import android.content.Context
import android.util.Log
import com.example.gemmaalpha.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

sealed interface DownloadEvent {
    data class Progress(val bytesRead: Long, val totalBytes: Long, val bytesPerSec: Long) : DownloadEvent
    data object Verifying : DownloadEvent
    data object Done : DownloadEvent
    data class Failed(val cause: Throwable) : DownloadEvent
}

class ModelDownloader(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .connectTimeout(30, TimeUnit.SECONDS)
        .build()

    val finalFile: File get() = File(context.filesDir, Constants.MODEL_FILE_NAME)
    private val partFile: File get() = File(context.filesDir, "${Constants.MODEL_FILE_NAME}.part")

    fun isModelReady(): Boolean {
        if (!finalFile.exists()) return false
        if (Constants.MODEL_SHA256.isBlank()) return true
        return verifySha256(finalFile)
    }

    /**
     * Download with Range-resume. Caller drives via emit lambda.
     * Caller must ensure network is acceptable (Wi-Fi gating handled outside).
     * Suspends until done, failed, or thrown CancellationException.
     */
    suspend fun download(
        emit: (DownloadEvent) -> Unit,
        shouldPause: () -> Boolean,
    ) = withContext(Dispatchers.IO) {
        try {
            val existing = if (partFile.exists()) partFile.length() else 0L
            val req = Request.Builder()
                .url(Constants.MODEL_URL)
                .apply { if (existing > 0) header("Range", "bytes=$existing-") }
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    throw RuntimeException("HTTP ${resp.code}")
                }
                val body = resp.body ?: throw RuntimeException("Empty body")
                val contentLength = body.contentLength()
                val total = if (resp.code == 206) existing + contentLength else contentLength
                Log.i(Constants.LOG_TAG, "download start: existing=$existing total=$total code=${resp.code}")

                val raf = RandomAccessFile(partFile, "rw")
                raf.seek(existing)

                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var bytes = existing
                    var lastEmit = System.currentTimeMillis()
                    var lastBytes = existing
                    while (true) {
                        if (shouldPause()) {
                            // bail; caller restarts when ready
                            raf.close()
                            return@withContext
                        }
                        val n = input.read(buf)
                        if (n <= 0) break
                        raf.write(buf, 0, n)
                        bytes += n
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 250) {
                            val rate = ((bytes - lastBytes) * 1000L) / (now - lastEmit).coerceAtLeast(1)
                            emit(DownloadEvent.Progress(bytes, total, rate))
                            lastEmit = now
                            lastBytes = bytes
                        }
                    }
                    raf.close()
                    emit(DownloadEvent.Progress(bytes, total, 0))
                }
            }

            // Verify
            emit(DownloadEvent.Verifying)
            if (Constants.MODEL_SHA256.isNotBlank()) {
                if (!verifySha256(partFile)) {
                    partFile.delete()
                    throw RuntimeException("SHA-256 mismatch; deleted partial")
                }
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                throw RuntimeException("Failed to rename .part → final")
            }
            emit(DownloadEvent.Done)
        } catch (t: Throwable) {
            Log.w(Constants.LOG_TAG, "download failed", t)
            emit(DownloadEvent.Failed(t))
        }
    }

    private fun verifySha256(f: File): Boolean {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        val match = hex.equals(Constants.MODEL_SHA256, ignoreCase = true)
        Log.i(Constants.LOG_TAG, "sha256 actual=$hex match=$match")
        return match
    }
}

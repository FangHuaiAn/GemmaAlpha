package com.example.gemmaalpha.instrumentation

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import com.example.gemmaalpha.Constants

data class TurnStats(
    val coldLoadMs: Long? = null,    // null after the first turn
    val sessionRebuildMs: Long? = null,
    val prefillMs: Long = 0,
    val decodeTokPerSec: Double = 0.0,
    val outputTokens: Int = 0,
) {
    fun render(): String {
        val parts = mutableListOf<String>()
        coldLoadMs?.let { parts += "冷啟 ${"%.1f".format(it / 1000.0)}s" }
        sessionRebuildMs?.let { parts += "載入 ${"%.1f".format(it / 1000.0)}s" }
        parts += "prefill ${"%.2f".format(prefillMs / 1000.0)}s"
        parts += "decode ${"%.1f".format(decodeTokPerSec)} tok/s"
        parts += "out $outputTokens tok"
        return parts.joinToString(" · ")
    }
}

class TurnTimer {
    private var startNs: Long = 0
    private var firstTokenNs: Long = 0
    private var endNs: Long = 0
    private var tokens: Int = 0

    fun begin() { startNs = SystemClock.elapsedRealtimeNanos(); firstTokenNs = 0; endNs = 0; tokens = 0 }
    fun onPartial(text: String) {
        if (firstTokenNs == 0L) firstTokenNs = SystemClock.elapsedRealtimeNanos()
        // crude token approximation by whitespace + CJK char count; MediaPipe API does not surface token count per chunk
        tokens += approxTokens(text)
    }
    fun finish(): TurnStatsRaw {
        endNs = SystemClock.elapsedRealtimeNanos()
        val prefillMs = ((firstTokenNs - startNs).coerceAtLeast(0)) / 1_000_000L
        val decodeNs = (endNs - firstTokenNs).coerceAtLeast(1)
        val tps = tokens * 1e9 / decodeNs
        return TurnStatsRaw(prefillMs, tps, tokens)
    }

    private fun approxTokens(s: String): Int {
        // Rough: each whitespace-delimited token = 1; each CJK ideograph ≈ 1 token.
        var n = 0
        var inWord = false
        for (c in s) {
            val cjk = c.code in 0x3400..0x9FFF || c.code in 0xF900..0xFAFF
            if (cjk) { n += 1; inWord = false }
            else if (c.isWhitespace()) { if (inWord) { n += 1; inWord = false } }
            else inWord = true
        }
        if (inWord) n += 1
        return n
    }
}

data class TurnStatsRaw(val prefillMs: Long, val decodeTokPerSec: Double, val outputTokens: Int)

fun logMemorySnapshot(tag: String) {
    val rt = Runtime.getRuntime()
    val pssKb = Debug.getPss()
    Log.i(Constants.LOG_TAG, "[$tag] rss=${pssKb / 1024}MB heap=${rt.totalMemory() / 1024 / 1024}MB free=${rt.freeMemory() / 1024 / 1024}MB")
}

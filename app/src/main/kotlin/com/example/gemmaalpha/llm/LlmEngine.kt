package com.example.gemmaalpha.llm

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.gemmaalpha.Constants
import com.example.gemmaalpha.instrumentation.TurnTimer
import com.example.gemmaalpha.instrumentation.logMemorySnapshot
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.io.File

data class GenerationChunk(val text: String, val done: Boolean)

class LlmEngine(private val context: Context) {

    private var inference: LlmInference? = null
    private var session: LlmInferenceSession? = null
    private var systemPrompt: String = ""

    var lastColdLoadMs: Long? = null
        private set
    var lastRebuildMs: Long? = null
        private set

    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        if (inference != null) return@withContext
        val path = File(context.filesDir, Constants.MODEL_FILE_NAME).absolutePath
        Log.i(Constants.LOG_TAG, "loading model: $path")
        val t0 = SystemClock.elapsedRealtime()
        val opts = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(path)
            .setMaxTokens(Constants.MAX_TOKENS)
            .setPreferredBackend(LlmInference.Backend.GPU)
            .build()
        inference = try {
            LlmInference.createFromOptions(context, opts)
        } catch (t: Throwable) {
            Log.w(Constants.LOG_TAG, "GPU backend failed; falling back to CPU", t)
            val cpu = LlmInference.LlmInferenceOptions.builder()
                .setModelPath(path)
                .setMaxTokens(Constants.MAX_TOKENS)
                .setPreferredBackend(LlmInference.Backend.CPU)
                .build()
            LlmInference.createFromOptions(context, cpu)
        }
        lastColdLoadMs = SystemClock.elapsedRealtime() - t0
        Log.i(Constants.LOG_TAG, "model loaded in ${lastColdLoadMs}ms")
        logMemorySnapshot("post-load")
        rebuildSession(systemPrompt)
    }

    /** Set / clear the system prompt and rebuild the session (drops KV cache). */
    suspend fun setSystemPrompt(prompt: String) = withContext(Dispatchers.IO) {
        if (prompt == systemPrompt && session != null) return@withContext
        systemPrompt = prompt
        rebuildSession(prompt)
    }

    private fun rebuildSession(prompt: String) {
        val infer = inference ?: error("inference not initialized")
        session?.close()
        val t0 = SystemClock.elapsedRealtime()
        val sopts = LlmInferenceSession.LlmInferenceSessionOptions.builder()
            .setTemperature(Constants.TEMPERATURE)
            .setTopK(Constants.TOP_K)
            .build()
        val s = LlmInferenceSession.createFromOptions(infer, sopts)
        if (prompt.isNotEmpty()) {
            s.addQueryChunk(prompt)
        }
        session = s
        lastRebuildMs = SystemClock.elapsedRealtime() - t0
        Log.i(Constants.LOG_TAG, "session rebuilt in ${lastRebuildMs}ms (prompt ${prompt.length} chars)")
    }

    fun generate(userText: String, timer: TurnTimer): Flow<GenerationChunk> = callbackFlow {
        val s = session ?: error("session not initialized")
        timer.begin()
        s.addQueryChunk(userText)
        s.generateResponseAsync { partial: String, done: Boolean ->
            timer.onPartial(partial)
            trySend(GenerationChunk(partial, done))
            if (done) close()
        }
        awaitClose {
            try { s.cancelGenerateResponseAsync() } catch (_: Throwable) {}
        }
    }

    fun close() {
        session?.close()
        inference?.close()
        session = null
        inference = null
    }
}

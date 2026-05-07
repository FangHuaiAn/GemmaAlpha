package com.example.gemmaalpha.chat

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.gemmaalpha.Constants
import com.example.gemmaalpha.instrumentation.TurnStats
import com.example.gemmaalpha.instrumentation.TurnTimer
import com.example.gemmaalpha.instrumentation.logMemorySnapshot
import com.example.gemmaalpha.llm.LlmEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val engine = LlmEngine(app)

    val messages = mutableStateListOf<Message>()
    val attachedDoc = mutableStateOf<AttachedDoc?>(null)
    val truncationNotice = mutableStateOf<String?>(null)
    val engineLoading = mutableStateOf(false)
    val streaming = mutableStateOf(false)

    private var currentJob: Job? = null
    private var firstTurnDone = false
    private var nextId = 0L

    fun preloadEngine() {
        if (engineLoading.value) return
        viewModelScope.launch {
            engineLoading.value = true
            try {
                engine.ensureLoaded()
                applySystemPromptForCurrentDoc()
            } catch (t: Throwable) {
                Log.e(Constants.LOG_TAG, "preload failed", t)
            } finally {
                engineLoading.value = false
            }
        }
    }

    fun attach(uri: Uri) {
        viewModelScope.launch {
            val doc = try { TxtReader.read(getApplication(), uri) }
                catch (t: Throwable) { Log.e(Constants.LOG_TAG, "txt read failed", t); return@launch }
            attachedDoc.value = doc
            truncationNotice.value = if (doc.truncated)
                "文件超過 ${Constants.MAX_CONTEXT_CHARS} 字，已截斷" else null
            engine.ensureLoaded()
            applySystemPromptForCurrentDoc()
        }
    }

    fun detach() {
        attachedDoc.value = null
        truncationNotice.value = null
        viewModelScope.launch {
            engine.ensureLoaded()
            applySystemPromptForCurrentDoc()
        }
    }

    fun consumeTruncationNotice() { truncationNotice.value = null }

    private suspend fun applySystemPromptForCurrentDoc() {
        val doc = attachedDoc.value
        val prompt = if (doc != null) {
            """
            你是文件問答助手。以下是使用者提供的文件，請依此回答。
            若沒有附文件就照一般助手回應。

            <<<DOCUMENT>>>
            ${doc.text}
            <<<END>>>
            """.trimIndent()
        } else ""
        engine.setSystemPrompt(prompt)
    }

    fun send(userText: String) {
        if (streaming.value || userText.isBlank()) return
        val userMsg = Message(id = nextId++, role = Role.User, text = userText.trim())
        messages.add(userMsg)
        val placeholder = Message(id = nextId++, role = Role.Assistant, text = "", streaming = true)
        messages.add(placeholder)

        currentJob = viewModelScope.launch {
            streaming.value = true
            val timer = TurnTimer()
            var buf = StringBuilder()
            try {
                engine.ensureLoaded()
                logMemorySnapshot("pre-generate")
                engine.generate(userText.trim(), timer).collect { chunk ->
                    buf.append(chunk.text)
                    val idx = messages.indexOfFirst { it.id == placeholder.id }
                    if (idx >= 0) {
                        messages[idx] = messages[idx].copy(text = buf.toString(), streaming = !chunk.done)
                    }
                }
            } catch (t: Throwable) {
                Log.e(Constants.LOG_TAG, "generate failed", t)
                val idx = messages.indexOfFirst { it.id == placeholder.id }
                if (idx >= 0) {
                    messages[idx] = messages[idx].copy(streaming = false, error = t.message ?: "error")
                }
            } finally {
                val raw = timer.finish()
                val stats = TurnStats(
                    coldLoadMs = if (!firstTurnDone) engine.lastColdLoadMs else null,
                    sessionRebuildMs = engine.lastRebuildMs,
                    prefillMs = raw.prefillMs,
                    decodeTokPerSec = raw.decodeTokPerSec,
                    outputTokens = raw.outputTokens,
                )
                val idx = messages.indexOfFirst { it.id == placeholder.id }
                if (idx >= 0) {
                    messages[idx] = messages[idx].copy(streaming = false, stats = stats)
                }
                firstTurnDone = true
                streaming.value = false
                logMemorySnapshot("post-generate")
                Log.i(Constants.LOG_TAG, "turn stats: ${stats.render()}")
            }
        }
    }

    fun cancel() {
        currentJob?.cancel()
        val idx = messages.indexOfLast { it.role == Role.Assistant && it.streaming }
        if (idx >= 0) {
            messages[idx] = messages[idx].copy(streaming = false, cancelled = true)
        }
        streaming.value = false
    }

    override fun onCleared() {
        engine.close()
        super.onCleared()
    }
}

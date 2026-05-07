# Gemma 4 E2B Android POC — Design

**Date:** 2026-05-07
**Author:** brainstormed with Claude
**Status:** approved (pending final review)

## Purpose

Technical proof-of-concept Android app to evaluate the **practical ceiling**
of running Gemma 4 E2B fully on-device on a Pixel 9a (Tensor G4, 8 GB RAM)
via Google's MediaPipe LLM Inference API. Not a product. Goal: measurement,
not polish.

### What we want to learn

1. First-run download UX cost (size, time, Wi-Fi-only behavior, resume).
2. Cold start latency: app open → model ready → first token.
3. Decode throughput (tok/s) for Traditional Chinese on Tensor G4.
4. Prefill cost when injecting a ~4K-char document as context.
5. KV cache benefit on multi-turn within the same attached document.
6. Memory pressure: how much headroom remains for backgrounded apps.

Success = we have numbers for each of the above. Not "it works."

## Scope

**In:**
- Single-Activity Compose app, Kotlin, `minSdk=26`, `targetSdk=35`.
- MediaPipe `tasks-genai` LLM Inference (GPU backend, CPU fallback).
- One-time model download from a configurable URL into private app storage.
- Chat UI with streaming output and per-message instrumentation strip.
- Attach a single `.txt` file (≤ 4K chars) as system-prompt context.

**Out (deliberately):**
- No persisted chat history (in-memory only).
- No multi-file / RAG / embeddings.
- No PDF / DOCX parsing.
- No model auto-update / version management.
- No background download service / push notifications.
- No i18n (UI is Traditional Chinese only).
- No unit / instrumented tests, no Crashlytics.
- No CI.

## Architecture

Single module, Compose-only. No Hilt, no Room.

```
app/
├── ui/
│   ├── DownloadScreen.kt    # progress, retry, cancel, wifi-only toggle
│   ├── ChatScreen.kt        # message list, streaming, attach .txt
│   └── theme/
├── llm/
│   └── LlmEngine.kt         # wraps LlmInference + LlmInferenceSession
├── download/
│   └── ModelDownloader.kt   # OkHttp Range-resumable download
├── data/
│   └── TxtReader.kt         # SAF Uri -> String, with truncation
├── instrumentation/
│   └── TurnStats.kt         # captures per-turn timing & token counts
├── MainViewModel.kt         # owns AppState, holds Engine
├── Constants.kt             # MODEL_URL, hashes, limits
└── MainActivity.kt
```

## State machine

```
AppState.CheckingModel
    │
    ├── (file missing or corrupt) → AppState.Downloading(progress)
    │                                      │
    │                                      └── (success) → AppState.Ready
    │
    └── (file ok)              → AppState.Ready
                                       │
                                       └── user starts chat → AppState.Chatting
```

Transitions are unidirectional except `Chatting → Ready` (via "clear session"
in overflow menu) which rebuilds the engine to drop accumulated KV state.

## Download flow

- `Constants.MODEL_URL` points to a HuggingFace `.task` direct URL
  (filled in at dev time; placeholder in repo).
- Target path: `context.filesDir/gemma4-e2b-it.task`.
- Implementation: OkHttp with `Range:` header for resume; write to
  `.task.part`, atomic rename on completion.
- Progress is exposed as a `MutableStateFlow<DownloadState>` to ViewModel:
  - `Idle`, `Connecting`, `Downloading(bytesRead, totalBytes, bytesPerSec)`,
    `Verifying`, `Done`, `Failed(throwable)`.
- Wi-Fi-only toggle (default ON): observed via
  `ConnectivityManager.NetworkCallback`; switching to cellular pauses the
  in-flight read loop until Wi-Fi returns.
- Integrity: after download, compute SHA-256 and compare to
  `Constants.MODEL_SHA256`. Mismatch → delete and offer retry.
- Cancellation preserves `.part` for resume.

### Permissions
- `INTERNET`, `ACCESS_NETWORK_STATE`. Nothing else.

## Chat + file context flow

### Attach
1. Tap 📎 → `ActivityResultContracts.OpenDocument(arrayOf("text/plain"))`.
2. Read via `contentResolver.openInputStream(uri)`, UTF-8 decode.
3. Truncate to `Constants.MAX_CONTEXT_CHARS` (= 4000), warn user via
   snackbar if truncated.
4. Store as `attachedContext: String?` on the ViewModel.
5. Attaching or detaching → rebuild `LlmInferenceSession` to apply new
   system prompt; in-flight generation is cancelled first.

### Prompt template (per session, set once on session creation)

```
你是文件問答助手。以下是使用者提供的文件，請依此回答。
若沒有附文件就照一般助手回應。

<<<DOCUMENT>>>
{attachedContext or empty}
<<<END>>>
```

User and model turns flow through `session.addQueryChunk(...)` and
`session.generateResponseAsync { partial, done -> ... }` — MediaPipe handles
the chat template (`<start_of_turn>user…<end_of_turn>` etc.) internally.

### Cancel
While streaming, the send button becomes a stop button that calls
`session.cancelGenerateResponseAsync()`. Partial response is kept in the
message list with a "(中止)" suffix.

### Storage
`SnapshotStateList<Message>`. Lost on process death. POC.

## Instrumentation (key for ceiling evaluation)

Each AI message renders a small monospace stats line below it:

```
冷啟 8.2s · 載入 0.3s · prefill 1.2s · decode 18.4 tok/s · out 312 tok
```

Captured per turn in `TurnStats`:
- `engineColdLoadMs` — only on first turn after process start
- `sessionRebuildMs` — on attach/detach context
- `prefillMs` — `t(first token) − t(generateResponseAsync called)`
- `decodeTokPerSec` — `outputTokens / (t(done) − t(first token))`
- `outputTokens` — tokens generated this turn

Also logged via `Log.i("GemmaPOC", ...)` so they show in `adb logcat`.

Memory snapshot (peak RSS, Java heap) printed once on every `Ready → Chatting`
transition and after each turn ends:
```
Log.i("GemmaPOC", "rss=${Debug.getPss()/1024}MB heap=${Runtime.getRuntime().totalMemory()/1024/1024}MB")
```

That's enough to map out the ceiling without inflating scope.

## Configuration (`Constants.kt`)

```kotlin
object Constants {
    const val MODEL_URL = "https://huggingface.co/<TBD>/<TBD>/resolve/main/<TBD>.task"
    const val MODEL_SHA256 = "TBD"
    const val MODEL_FILE_NAME = "gemma4-e2b-it.task"
    const val EXPECTED_SIZE_BYTES = 1_900_000_000L
    const val MAX_CONTEXT_CHARS = 4000
    const val MAX_TOKENS = 1024
    const val TEMPERATURE = 0.7f
    const val TOP_K = 40
}
```

The three TBDs are filled at dev time by:
1. Browsing HuggingFace `litert-community/` (or wherever Google publishes
   the Gemma 4 E2B `.task` file) for the latest E2B IT q4 build.
2. Copying the resolve URL (one with `/resolve/main/`, not `/blob/`).
3. Copying the SHA-256 from the file's metadata page.

## Tech versions

- Kotlin 2.x
- Android Gradle Plugin 8.x
- Compose BOM (latest stable at build time)
- `com.google.mediapipe:tasks-genai` (latest stable)
- OkHttp 4.x

`minSdk=26`, `targetSdk=35`.

## Error handling

| Failure | Behavior |
|---|---|
| Download network drop | Pause + show retry; `.part` preserved |
| SHA mismatch | Delete file, show error, retry button |
| MediaPipe `createFromOptions` throws | Surface message, button "重新建立 Engine" |
| OOM during generate | Catch, mark message red, suggest detaching context |
| Session generate timeout | None — let it run; user can cancel |

## Risks / open issues

- **`.task` availability for Gemma 4 E2B**: at design time we don't have
  the canonical URL. If only GGUF / safetensors exist, fallback path is
  llama.cpp + JNI (separate spec, larger scope).
- **GPU delegate stability on Tensor G4**: should be best-case (Google's
  own silicon + Google's own runtime), but if it crashes we fall back to
  CPU and accept lower tok/s.
- **MediaPipe SDK ↔ `.task` version skew**: `createFromOptions` will throw
  with a cryptic error if mismatched. Plan: pin SDK to whatever is current
  on HF for the chosen model.

## Done definition

POC is "done" when, on Pixel 9a:
1. Cold install → Wi-Fi download finishes → app shows "Ready".
2. Send a Chinese prompt with no attachment → streaming response appears,
   stats line shows decode tok/s.
3. Attach a 3K-char `.txt` → ask a question about it → answer references
   the document.
4. We have logged numbers for all six metrics in the "What we want to
   learn" list above.

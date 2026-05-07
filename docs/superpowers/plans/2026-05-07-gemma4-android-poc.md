# Gemma 4 E2B Android POC Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build a single-Activity Compose Android app that downloads Gemma 4 E2B (`.task`), runs it on-device via MediaPipe LLM Inference, and supports chat with optional `.txt` file context — instrumented to measure cold load, prefill, decode tok/s, and memory.

**Architecture:** State-driven single Activity. `MainViewModel` holds a sealed `AppState` (CheckingModel / Downloading / Ready / Chatting). Two screens (`DownloadScreen`, `ChatScreen`) chosen by state. `LlmEngine` wraps MediaPipe; `ModelDownloader` uses OkHttp with `Range:` resume + SHA-256 verify. Per-turn timing captured by `TurnStats` and rendered as a stats line under each AI message.

**Tech Stack:** Kotlin 2.1, Jetpack Compose (BOM), MediaPipe `tasks-genai`, OkHttp 4, Kotlin Coroutines, Android Gradle Plugin 8.9. `minSdk=26`, `targetSdk=35`. No tests, no Hilt, no Room (POC scope per spec).

**Spec:** [docs/superpowers/specs/2026-05-07-gemma4-android-poc-design.md](../specs/2026-05-07-gemma4-android-poc-design.md)

---

## File map

```
GemmaAlpha/
├── settings.gradle.kts
├── build.gradle.kts                          # root
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
├── gradlew, gradlew.bat
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── res/values/strings.xml
        ├── res/values/themes.xml
        └── kotlin/com/example/gemmaalpha/
            ├── MainActivity.kt
            ├── MainViewModel.kt
            ├── AppState.kt
            ├── Constants.kt
            ├── llm/
            │   └── LlmEngine.kt
            ├── download/
            │   ├── ModelDownloader.kt
            │   ├── NetworkObserver.kt
            │   └── DownloadViewModel.kt
            ├── chat/
            │   ├── ChatViewModel.kt
            │   ├── Message.kt
            │   └── TxtReader.kt
            ├── ui/
            │   ├── DownloadScreen.kt
            │   ├── ChatScreen.kt
            │   └── theme/Theme.kt
            └── instrumentation/
                └── TurnStats.kt
```

Package `com.example.gemmaalpha`. Application id same.

---

## Task 1: Gradle scaffold

**Files:**
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `gradle/wrapper/gradle-wrapper.properties`
- Create: `gradlew` (executable shell script — copy from any modern AS project, or run `gradle wrapper` after step 1 if `gradle` is on PATH)

- [ ] **Step 1: Write `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "GemmaAlpha"
include(":app")
```

- [ ] **Step 2: Write root `build.gradle.kts`**

```kotlin
plugins {
    id("com.android.application") version "8.9.0" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}
```

- [ ] **Step 3: Write `gradle.properties`**

```properties
org.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8
org.gradle.parallel=true
android.useAndroidX=true
android.nonTransitiveRClass=true
kotlin.code.style=official
```

- [ ] **Step 4: Write `gradle/wrapper/gradle-wrapper.properties`**

```properties
distributionBase=GRADLE_USER_HOME
distributionPath=wrapper/dists
distributionUrl=https\://services.gradle.org/distributions/gradle-8.13-bin.zip
zipStoreBase=GRADLE_USER_HOME
zipStorePath=wrapper/dists
```

- [ ] **Step 5: Generate wrapper jar + scripts**

If `gradle` is not on PATH, open the project in Android Studio and let it sync — AS will create `gradle/wrapper/gradle-wrapper.jar`, `gradlew`, `gradlew.bat` automatically. If `gradle` is on PATH:

```bash
gradle wrapper --gradle-version 8.13
chmod +x gradlew
```

- [ ] **Step 6: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle/
git commit -m "Add Gradle scaffold (Kotlin 2.1, AGP 8.9)"
```

---

## Task 2: App module — build, manifest, theme, strings

**Files:**
- Create: `app/build.gradle.kts`
- Create: `app/proguard-rules.pro`
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/values/themes.xml`
- Create: `app/src/main/kotlin/com/example/gemmaalpha/ui/theme/Theme.kt`

- [ ] **Step 1: Write `app/build.gradle.kts`**

```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.gemmaalpha"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.gemmaalpha"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    sourceSets["main"].kotlin.srcDir("src/main/kotlin")

    packaging {
        resources.excludes += listOf("META-INF/AL2.0", "META-INF/LGPL2.1")
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    implementation("com.google.mediapipe:tasks-genai:0.10.24")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
```

> Bump versions if newer stables exist when you build. Compose BOM date in particular drifts.

- [ ] **Step 2: Write `app/proguard-rules.pro`**

```
# Keep MediaPipe native bridge classes
-keep class com.google.mediapipe.** { *; }
-keep class com.google.mediapipe.tasks.** { *; }
```

- [ ] **Step 3: Write `app/src/main/AndroidManifest.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <application
        android:label="@string/app_name"
        android:theme="@style/Theme.GemmaAlpha"
        android:supportsRtl="true">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:configChanges="orientation|screenSize|keyboardHidden">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

- [ ] **Step 4: Write `app/src/main/res/values/strings.xml`**

```xml
<resources>
    <string name="app_name">GemmaAlpha</string>
</resources>
```

- [ ] **Step 5: Write `app/src/main/res/values/themes.xml`**

```xml
<resources>
    <style name="Theme.GemmaAlpha" parent="android:Theme.Material.Light.NoActionBar" />
</resources>
```

- [ ] **Step 6: Write `app/src/main/kotlin/com/example/gemmaalpha/ui/theme/Theme.kt`**

```kotlin
package com.example.gemmaalpha.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

@Composable
fun GemmaAlphaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(), content = content)
}
```

- [ ] **Step 7: Commit**

```bash
git add app/
git commit -m "Add app module skeleton with Compose, MediaPipe, OkHttp"
```

---

## Task 3: Constants + AppState

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/Constants.kt`
- Create: `app/src/main/kotlin/com/example/gemmaalpha/AppState.kt`

- [ ] **Step 1: Write `Constants.kt`**

```kotlin
package com.example.gemmaalpha

object Constants {
    // TODO at dev time: paste real HF resolve URL for Gemma 4 E2B IT q4 .task
    const val MODEL_URL = "https://huggingface.co/CHANGE_ME/CHANGE_ME/resolve/main/CHANGE_ME.task"
    // TODO at dev time: paste SHA-256 from HF file metadata; empty disables verify (POC convenience)
    const val MODEL_SHA256 = ""

    const val MODEL_FILE_NAME = "gemma4-e2b-it.task"
    const val EXPECTED_SIZE_BYTES = 1_900_000_000L  // approximate, for sanity log only

    const val MAX_CONTEXT_CHARS = 4000
    const val MAX_TOKENS = 1024
    const val TEMPERATURE = 0.7f
    const val TOP_K = 40

    const val LOG_TAG = "GemmaPOC"
}
```

- [ ] **Step 2: Write `AppState.kt`**

```kotlin
package com.example.gemmaalpha

sealed interface AppState {
    data object CheckingModel : AppState
    data class Downloading(
        val bytesRead: Long,
        val totalBytes: Long,
        val bytesPerSec: Long,
        val wifiOnly: Boolean,
        val paused: Boolean,
        val error: String? = null,
    ) : AppState
    data object Verifying : AppState
    data object Ready : AppState
    data object Chatting : AppState
    data class Fatal(val message: String) : AppState
}
```

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/Constants.kt app/src/main/kotlin/com/example/gemmaalpha/AppState.kt
git commit -m "Add Constants and AppState sealed hierarchy"
```

---

## Task 4: NetworkObserver

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/download/NetworkObserver.kt`

- [ ] **Step 1: Write `NetworkObserver.kt`**

```kotlin
package com.example.gemmaalpha.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class NetworkType { WIFI, CELLULAR, OTHER, NONE }

class NetworkObserver(context: Context) {
    private val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    fun observe(): Flow<NetworkType> = callbackFlow {
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { trySend(currentType()) }
            override fun onLost(network: Network) { trySend(currentType()) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(currentType()) }
        }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerNetworkCallback(req, cb)
        trySend(currentType())
        awaitClose { cm.unregisterNetworkCallback(cb) }
    }

    fun currentType(): NetworkType {
        val net = cm.activeNetwork ?: return NetworkType.NONE
        val caps = cm.getNetworkCapabilities(net) ?: return NetworkType.NONE
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
            else -> NetworkType.OTHER
        }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/download/NetworkObserver.kt
git commit -m "Add NetworkObserver flow for Wi-Fi gating"
```

---

## Task 5: ModelDownloader

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/download/ModelDownloader.kt`

- [ ] **Step 1: Write `ModelDownloader.kt`**

```kotlin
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
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/download/ModelDownloader.kt
git commit -m "Add ModelDownloader with Range resume and SHA-256 verify"
```

---

## Task 6: DownloadViewModel

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/download/DownloadViewModel.kt`

- [ ] **Step 1: Write `DownloadViewModel.kt`**

```kotlin
package com.example.gemmaalpha.download

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.gemmaalpha.AppState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class DownloadViewModel(app: Application) : AndroidViewModel(app) {
    private val downloader = ModelDownloader(app)
    private val net = NetworkObserver(app)

    private val _state = MutableStateFlow<AppState>(AppState.CheckingModel)
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _wifiOnly = MutableStateFlow(true)
    val wifiOnly: StateFlow<Boolean> = _wifiOnly.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            if (downloader.isModelReady()) {
                _state.value = AppState.Ready
            } else {
                start()
            }
        }
    }

    fun setWifiOnly(value: Boolean) {
        _wifiOnly.value = value
    }

    fun start() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = AppState.Downloading(0, 0, 0, _wifiOnly.value, paused = false)
            downloader.download(
                emit = { ev ->
                    when (ev) {
                        is DownloadEvent.Progress -> {
                            _state.value = AppState.Downloading(
                                bytesRead = ev.bytesRead,
                                totalBytes = ev.totalBytes,
                                bytesPerSec = ev.bytesPerSec,
                                wifiOnly = _wifiOnly.value,
                                paused = false,
                            )
                        }
                        DownloadEvent.Verifying -> _state.value = AppState.Verifying
                        DownloadEvent.Done -> _state.value = AppState.Ready
                        is DownloadEvent.Failed -> {
                            val s = _state.value
                            val keepProgress = if (s is AppState.Downloading) s
                                else AppState.Downloading(0, 0, 0, _wifiOnly.value, false)
                            _state.value = keepProgress.copy(error = ev.cause.message ?: "download failed", paused = true)
                        }
                    }
                },
                shouldPause = {
                    _wifiOnly.value && net.currentType() != NetworkType.WIFI
                },
            )
        }
    }

    fun cancel() {
        job?.cancel()
        val s = _state.value
        if (s is AppState.Downloading) {
            _state.value = s.copy(paused = true)
        }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/download/DownloadViewModel.kt
git commit -m "Add DownloadViewModel"
```

---

## Task 7: DownloadScreen

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/ui/DownloadScreen.kt`

- [ ] **Step 1: Write `DownloadScreen.kt`**

```kotlin
package com.example.gemmaalpha.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gemmaalpha.AppState
import com.example.gemmaalpha.download.DownloadViewModel

@Composable
fun DownloadScreen(vm: DownloadViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val wifiOnly by vm.wifiOnly.collectAsStateWithLifecycle()

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("下載 Gemma 4 E2B", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text("約 1.8 GB，建議使用 Wi-Fi", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(24.dp))

            when (val s = state) {
                AppState.CheckingModel -> CircularProgressIndicator()
                is AppState.Downloading -> DownloadingBlock(s, vm)
                AppState.Verifying -> {
                    Text("驗證檔案中…")
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                AppState.Ready -> Text("✅ 已就緒")
                AppState.Chatting -> Text("Chatting…")
                is AppState.Fatal -> Text("❌ ${s.message}")
            }

            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = wifiOnly, onCheckedChange = { vm.setWifiOnly(it) })
                Text("僅 Wi-Fi 下載")
            }
        }
    }
}

@Composable
private fun DownloadingBlock(s: AppState.Downloading, vm: DownloadViewModel) {
    val progress = if (s.totalBytes > 0) (s.bytesRead.toFloat() / s.totalBytes) else 0f
    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    val mbRead = s.bytesRead / 1_000_000.0
    val mbTotal = s.totalBytes / 1_000_000.0
    val mbps = s.bytesPerSec / 1_000_000.0
    Text(
        "%.0f / %.0f MB · %.1f MB/s".format(mbRead, mbTotal, mbps),
        fontFamily = FontFamily.Monospace,
    )
    if (s.paused && s.error != null) {
        Spacer(Modifier.height(8.dp))
        Text("錯誤：${s.error}", style = MaterialTheme.typography.bodySmall)
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.paused) Button(onClick = { vm.start() }) { Text("重試 / 繼續") }
        else OutlinedButton(onClick = { vm.cancel() }) { Text("取消") }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/ui/DownloadScreen.kt
git commit -m "Add DownloadScreen Compose UI"
```

---

## Task 8: TurnStats

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/instrumentation/TurnStats.kt`

- [ ] **Step 1: Write `TurnStats.kt`**

```kotlin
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
```

> Note on token counting: MediaPipe's `LlmInferenceSession` partial callback yields decoded text, not token IDs. We approximate to keep the stats line useful — exact token counts would require digging into the C++ API. The decode tok/s is therefore approximate but consistent across runs, which is what we need for relative comparison.

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/instrumentation/TurnStats.kt
git commit -m "Add TurnStats instrumentation with approximate token counting"
```

---

## Task 9: LlmEngine

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/llm/LlmEngine.kt`

- [ ] **Step 1: Write `LlmEngine.kt`**

```kotlin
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
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/llm/LlmEngine.kt
git commit -m "Add LlmEngine wrapping MediaPipe LlmInference with GPU/CPU fallback"
```

---

## Task 10: Message + TxtReader

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/chat/Message.kt`
- Create: `app/src/main/kotlin/com/example/gemmaalpha/chat/TxtReader.kt`

- [ ] **Step 1: Write `Message.kt`**

```kotlin
package com.example.gemmaalpha.chat

import com.example.gemmaalpha.instrumentation.TurnStats

enum class Role { User, Assistant }

data class Message(
    val id: Long,
    val role: Role,
    val text: String,
    val streaming: Boolean = false,
    val cancelled: Boolean = false,
    val error: String? = null,
    val stats: TurnStats? = null,
)
```

- [ ] **Step 2: Write `TxtReader.kt`**

```kotlin
package com.example.gemmaalpha.chat

import android.content.Context
import android.net.Uri
import com.example.gemmaalpha.Constants

data class AttachedDoc(val displayName: String, val text: String, val truncated: Boolean)

object TxtReader {
    fun read(context: Context, uri: Uri): AttachedDoc {
        val name = queryDisplayName(context, uri) ?: "document.txt"
        val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: error("Cannot open $uri")
        val truncated = raw.length > Constants.MAX_CONTEXT_CHARS
        val text = if (truncated) raw.substring(0, Constants.MAX_CONTEXT_CHARS) else raw
        return AttachedDoc(name, text, truncated)
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/chat/
git commit -m "Add Message model and TxtReader"
```

---

## Task 11: ChatViewModel

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/chat/ChatViewModel.kt`

- [ ] **Step 1: Write `ChatViewModel.kt`**

```kotlin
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
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/chat/ChatViewModel.kt
git commit -m "Add ChatViewModel"
```

---

## Task 12: ChatScreen

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/ui/ChatScreen.kt`

- [ ] **Step 1: Write `ChatScreen.kt`**

```kotlin
package com.example.gemmaalpha.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.gemmaalpha.chat.ChatViewModel
import com.example.gemmaalpha.chat.Message
import com.example.gemmaalpha.chat.Role
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: ChatViewModel) {
    LaunchedEffect(Unit) { vm.preloadEngine() }

    val attached = vm.attachedDoc.value
    val streaming = vm.streaming.value
    val engineLoading = vm.engineLoading.value
    val truncation = vm.truncationNotice.value

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(truncation) {
        truncation?.let {
            scope.launch { snackbar.showSnackbar(it); vm.consumeTruncationNotice() }
        }
    }

    val pickFile = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) vm.attach(uri) }

    var input by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gemma 4 E2B") },
                actions = {
                    IconButton(onClick = { pickFile.launch(arrayOf("text/plain")) }) {
                        Icon(Icons.Default.AttachFile, contentDescription = "附加 .txt")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("輸入訊息…") },
                        enabled = !engineLoading,
                        maxLines = 4,
                    )
                    Spacer(Modifier.width(8.dp))
                    if (streaming) {
                        IconButton(onClick = { vm.cancel() }) {
                            Icon(Icons.Default.Stop, contentDescription = "停止")
                        }
                    } else {
                        IconButton(
                            onClick = {
                                val text = input
                                if (text.isNotBlank()) {
                                    vm.send(text)
                                    input = ""
                                }
                            },
                            enabled = !engineLoading && input.isNotBlank(),
                        ) {
                            Icon(Icons.Default.Send, contentDescription = "送出")
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (attached != null) {
                AssistChip(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    onClick = { vm.detach() },
                    label = { Text("📄 ${attached.displayName}（點擊移除）") },
                    trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                )
            }
            if (engineLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            val listState = rememberLazyListState()
            LaunchedEffect(vm.messages.size) {
                if (vm.messages.isNotEmpty()) {
                    listState.animateScrollToItem(vm.messages.size - 1)
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(vm.messages, key = { it.id }) { msg -> MessageBubble(msg) }
            }
        }
    }
}

@Composable
private fun MessageBubble(m: Message) {
    val align = if (m.role == Role.User) Alignment.End else Alignment.Start
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = align) {
        Surface(
            tonalElevation = 1.dp,
            color = if (m.role == Role.User) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                val displayText = if (m.text.isEmpty() && m.streaming) "…" else m.text
                Text(displayText, color = if (m.error != null) Color.Red else Color.Unspecified)
                if (m.cancelled) {
                    Text(" (中止)", style = MaterialTheme.typography.bodySmall)
                }
                if (m.error != null) {
                    Text("錯誤：${m.error}", color = Color.Red, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (m.role == Role.Assistant && m.stats != null) {
            Text(
                m.stats.render(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(top = 2.dp, start = 4.dp),
            )
        }
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/ui/ChatScreen.kt
git commit -m "Add ChatScreen Compose UI with streaming, attach, and stats line"
```

---

## Task 13: MainViewModel + MainActivity

**Files:**
- Create: `app/src/main/kotlin/com/example/gemmaalpha/MainViewModel.kt`
- Create: `app/src/main/kotlin/com/example/gemmaalpha/MainActivity.kt`

- [ ] **Step 1: Write `MainViewModel.kt`**

```kotlin
package com.example.gemmaalpha

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val downloadDone = mutableStateOf(false)
    fun onDownloadDone() { downloadDone.value = true }
}
```

- [ ] **Step 2: Write `MainActivity.kt`**

```kotlin
package com.example.gemmaalpha

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.gemmaalpha.chat.ChatViewModel
import com.example.gemmaalpha.download.DownloadViewModel
import com.example.gemmaalpha.ui.ChatScreen
import com.example.gemmaalpha.ui.DownloadScreen
import com.example.gemmaalpha.ui.theme.GemmaAlphaTheme

class MainActivity : ComponentActivity() {

    private val downloadVm: DownloadViewModel by viewModels()
    private val chatVm: ChatViewModel by viewModels()
    private val mainVm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GemmaAlphaTheme {
                val state by downloadVm.state.collectAsStateWithLifecycle()
                LaunchedEffect(state) {
                    if (state == AppState.Ready) mainVm.onDownloadDone()
                }
                if (mainVm.downloadDone.value) {
                    ChatScreen(chatVm)
                } else {
                    DownloadScreen(downloadVm)
                }
            }
        }
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add app/src/main/kotlin/com/example/gemmaalpha/MainViewModel.kt app/src/main/kotlin/com/example/gemmaalpha/MainActivity.kt
git commit -m "Wire MainActivity to switch between Download and Chat screens"
```

---

## Task 14: Build, install on Pixel 9a, collect metrics

**Files:** none new — verification only.

- [ ] **Step 1: Resolve real model URL & SHA**

Open `app/src/main/kotlin/com/example/gemmaalpha/Constants.kt` and replace:
- `MODEL_URL` with a real HuggingFace `/resolve/main/<file>.task` URL for Gemma 4 E2B IT (q4 / int4). Browse HF orgs `litert-community` and `google` and pick the Gemma 4 E2B `.task` upload.
- `MODEL_SHA256` with the SHA-256 from that file's HF page (or leave empty to skip verification during initial dev).

Commit: `git commit -am "Set Constants.MODEL_URL and SHA-256 for Gemma 4 E2B"`

- [ ] **Step 2: Open in Android Studio and let Gradle sync**

If `gradlew` was missing, AS creates the wrapper on first sync. Resolve any version warnings (Compose BOM, MediaPipe) by bumping to current stable.

- [ ] **Step 3: Connect Pixel 9a**

On the phone: Settings → About phone → tap Build number 7× → Developer options → enable USB debugging. Plug into Mac, accept the RSA fingerprint dialog.

Verify:
```bash
~/Library/Android/sdk/platform-tools/adb devices
```
Expected: one device listed in `device` state (not `unauthorized`).

- [ ] **Step 4: Build and install**

In Android Studio: choose the Pixel 9a as the run target → Run. Or from CLI:
```bash
./gradlew installDebug
~/Library/Android/sdk/platform-tools/adb shell am start -n com.example.gemmaalpha/.MainActivity
```

- [ ] **Step 5: First-run download flow**

App opens to `DownloadScreen`. Verify:
- Progress and rate update.
- Toggling Wi-Fi off (force cellular) pauses download (with `wifiOnly` checked).
- Killing the app mid-download and reopening resumes from `.part`.
- Verification step runs (if SHA set), then transitions to ChatScreen.

- [ ] **Step 6: Cold-start chat without attachment**

Send: `用三句話介紹台北 101`. Expected:
- Streaming response begins after a prefill delay.
- Stats line shows: `冷啟 X.Xs · prefill X.XXs · decode XX.X tok/s · out NNN tok`.
- Record numbers.

- [ ] **Step 7: Multi-turn KV cache check**

Send a follow-up like `再短一點`. Expected:
- No `冷啟` shown (engine already loaded).
- `prefill` should be lower than turn 1.
- `decode tok/s` similar to turn 1.

- [ ] **Step 8: Attach a `.txt` and ask a question**

Use Files / Drive picker to select a Traditional Chinese `.txt` file ~3K chars. Expected:
- Chip shows file name. If truncated, snackbar warns.
- Ask: `這份文件主要在講什麼？`. Answer should reference document content.
- Stats line shows non-null `載入` (session rebuild ms).

- [ ] **Step 9: Capture logcat**

```bash
~/Library/Android/sdk/platform-tools/adb logcat -s GemmaPOC > metrics.log
```

Reproduce steps 6–8, then Ctrl-C. The log contains cold load ms, session rebuild ms, per-turn stats, and memory snapshots — that's the dataset for evaluating the ceiling.

- [ ] **Step 10: Commit metrics**

```bash
mkdir -p docs/superpowers/results
mv metrics.log docs/superpowers/results/2026-05-07-pixel9a-metrics.log
git add docs/superpowers/results/
git commit -m "Capture initial Pixel 9a metrics for Gemma 4 E2B POC"
```

---

## Done definition (mirrors spec)

POC complete when, on Pixel 9a:
1. Cold install → Wi-Fi download finishes → app shows `Ready`.
2. Send a Chinese prompt, no attachment → streaming response with stats line.
3. Attach a 3K-char `.txt` → ask about it → answer references the document.
4. `metrics.log` contains numbers for: cold load ms, session rebuild ms, prefill ms, decode tok/s, output tokens, RSS / heap.

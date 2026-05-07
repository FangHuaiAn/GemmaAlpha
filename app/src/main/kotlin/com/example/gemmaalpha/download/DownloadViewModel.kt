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

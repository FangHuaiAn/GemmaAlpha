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

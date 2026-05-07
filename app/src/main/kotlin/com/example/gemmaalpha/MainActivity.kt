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

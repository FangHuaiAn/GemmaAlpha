package com.example.gemmaalpha

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel

class MainViewModel(app: Application) : AndroidViewModel(app) {
    val downloadDone = mutableStateOf(false)
    fun onDownloadDone() { downloadDone.value = true }
}

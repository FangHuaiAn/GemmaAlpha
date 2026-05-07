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

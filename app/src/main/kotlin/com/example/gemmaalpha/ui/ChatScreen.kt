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

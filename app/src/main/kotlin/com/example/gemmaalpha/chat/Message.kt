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

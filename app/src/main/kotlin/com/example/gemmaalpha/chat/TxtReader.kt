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

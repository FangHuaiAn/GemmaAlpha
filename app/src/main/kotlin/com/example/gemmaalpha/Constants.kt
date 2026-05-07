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

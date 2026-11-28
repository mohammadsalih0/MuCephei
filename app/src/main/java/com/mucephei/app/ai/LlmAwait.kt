package com.mucephei.app.ai

import android.os.SystemClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Runs a prompt and returns the finished text. The engines disagree about [LLMEngine.generateResponse]:
 * llama.cpp suspends until the model is done, while MediaPipe returns immediately and keeps calling
 * back. This waits for the final "done" callback either way, and gives up only if the model goes
 * silent for [idleTimeoutMs].
 *
 * [onPartial] receives the text so far (from any thread).
 */
suspend fun LLMEngine.generateAwait(
    prompt: String,
    idleTimeoutMs: Long = 120_000L,
    onPartial: (String) -> Unit = {}
): String {
    val buffer = StringBuilder()
    val done = CompletableDeferred<Unit>()
    var lastSignal = SystemClock.uptimeMillis()

    withContext(Dispatchers.IO) {
        generateResponse(prompt) { token, isDone ->
            val snapshot = synchronized(buffer) {
                buffer.append(token)
                buffer.toString()
            }
            lastSignal = SystemClock.uptimeMillis()
            onPartial(snapshot)
            if (isDone) done.complete(Unit)
        }
    }
    while (!done.isCompleted) {
        delay(150)
        if (SystemClock.uptimeMillis() - lastSignal > idleTimeoutMs) {
            throw NoteAiException("The AI model stopped responding. Try again, or pick a different model.")
        }
    }
    return synchronized(buffer) { buffer.toString() }.trim()
}

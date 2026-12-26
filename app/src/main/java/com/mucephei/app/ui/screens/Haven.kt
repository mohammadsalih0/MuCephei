@file:Suppress("DEPRECATION")
package com.mucephei.app.ui.screens

import androidx.compose.material.icons.rounded.Send
import com.mucephei.app.ui.components.ThemedActionButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Psychology
import com.mucephei.app.ui.components.glassAccent
import com.mucephei.app.ui.components.GlassChip
import com.mucephei.app.ui.components.GlassChoiceTile
import com.mucephei.app.ui.components.GlassButton
import com.mucephei.app.ui.components.GlassSection
import com.mucephei.app.ui.components.GlassCollapsible
import com.mucephei.app.ui.components.GlassSwitchRow
import com.mucephei.app.ui.components.GlassSegmented
import com.mucephei.app.ui.components.GlassDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import com.mucephei.app.util.jBool
import com.mucephei.app.util.jLong
import com.mucephei.app.util.jStrings
import com.mucephei.app.util.jString
import com.google.gson.reflect.TypeToken
import com.mucephei.app.ai.LocalModelInfo
import com.mucephei.app.ai.ModelManager
import com.mucephei.app.ai.ModelOperation
import com.mucephei.app.ai.ModelUtils
import com.mucephei.app.ai.SuggestionGenerator
import com.mucephei.app.data.model.Note
import com.mucephei.app.data.repository.NoteRepository
import com.mucephei.app.theme.HandwritingTypography
import com.mucephei.app.ui.components.MarkdownText
import com.mucephei.app.ai.websearch.WebSearchOptions
import com.mucephei.app.ai.websearch.WebSearchOutcome
import com.mucephei.app.ai.websearch.WebSearchService
import com.mucephei.app.ai.websearch.WebSearchSettings
import com.mucephei.app.ui.components.WebSearchToggle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

/** The one Haven conversation, shared by every Haven view (main page and the floating panel). */
object HavenChatHolder {
    var initialized = false
    var messages by androidx.compose.runtime.mutableStateOf<List<ChatMessage>>(emptyList())
}

data class ChatMessage(
    @field:com.google.gson.annotations.SerializedName("id") val id: String = UUID.randomUUID().toString(),
    @field:com.google.gson.annotations.SerializedName("isUser") val isUser: Boolean,
    @field:com.google.gson.annotations.SerializedName("text") val text: String,
    @field:com.google.gson.annotations.SerializedName("suggestions") val suggestions: List<String> = emptyList(),
    @field:com.google.gson.annotations.SerializedName("timestamp") val timestamp: Long = System.currentTimeMillis()
)

/** Reads a saved chat under the real field names or the single letters older release builds wrote (a..e). */
fun parseChatMessages(json: String?): List<ChatMessage>? = com.mucephei.app.util.parseJsonList(json) { o ->
    val text = o.jString("text", "c") ?: return@parseJsonList null
    ChatMessage(
        id = o.jString("id", "a") ?: UUID.randomUUID().toString(),
        isUser = o.jBool("isUser", "b") ?: false,
        text = text,
        suggestions = o.jStrings("suggestions", "d") ?: emptyList(),
        timestamp = o.jLong("timestamp", "e") ?: 0L
    )
}

/**
 * Structured request models for accepting tasks, inputs, and prompts from other composables.
 */
sealed interface HavenRequest {
    val promptText: String
    val displayTitle: String? get() = null

    data class TextPrompt(
        val prompt: String
    ) : HavenRequest {
        override val promptText: String get() = prompt
    }

    data class Summarize(
        val content: String,
        val title: String? = null
    ) : HavenRequest {
        override val displayTitle: String? get() = title
        override val promptText: String
            get() = if (!title.isNullOrBlank()) {
                "Please summarize the following document/note titled '$title':\n\n$content"
            } else {
                "Please summarize the following text:\n\n$content"
            }
    }

    data class Explain(
        val content: String
    ) : HavenRequest {
        override val promptText: String
            get() = "Please explain the following text in simple, clear terms:\n\n$content"
    }

    data class Define(
        val term: String
    ) : HavenRequest {
        override val promptText: String
            get() = "Please define and explain the term or concept: '$term'"
    }

    data class AnalyzeNote(
        val title: String,
        val bodyText: String
    ) : HavenRequest {
        override val displayTitle: String get() = title
        override val promptText: String
            get() = "Here is a note titled '$title':\n\n$bodyText\n\nPlease analyze this note, extract key takeaways, and suggest actionable next steps or improvements."
    }

    data class CustomAction(
        val actionName: String,
        val payload: String
    ) : HavenRequest {
        override val promptText: String
            get() = "Task: $actionName\n\nContent:\n$payload"
    }

    /**
     * An existing conversation (e.g. from "Ask AI about this page") handed over so the user can carry
     * on with it in Haven. It is loaded into the chat as-is; nothing is sent to the model until the
     * user writes the next message. [turns] are (question, answer) pairs.
     */
    data class ImportConversation(
        val title: String,
        val turns: List<Pair<String, String>>
    ) : HavenRequest {
        override val displayTitle: String get() = title
        override val promptText: String get() = ""

        fun toChatMessages(): List<ChatMessage> = buildList {
            add(
                ChatMessage(
                    isUser = false,
                    text = "Continuing your Ask AI conversation" +
                        (if (title.isNotBlank()) " about \u201C$title\u201D" else "") + ". Ask me anything else."
                )
            )
            turns.forEach { (question, answer) ->
                add(ChatMessage(isUser = true, text = question))
                add(ChatMessage(isUser = false, text = answer))
            }
        }
    }
}

data class TweakOption(
    val promptText: String,
    val label: String,
    val keyword: String
)

/**
 * Haven Screen: Local AI conversation haven.
 * Follows active theme parameters, avoids top/bottom bars from Capsule,
 * uses maximum available cores by default, uses existing AI implementations in com/mucephei/app/ai,
 * respects system insets, and includes natural language settings with guideline prompt support.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Haven(
    pagerState: androidx.compose.foundation.pager.PagerState,
    repository: NoteRepository,
    incomingRequest: HavenRequest? = null,
    incomingPrompt: String? = null,
    onPromptConsumed: () -> Unit = {},
    onSearchWithOasis: (String) -> Unit = {},
    introSetup: com.mucephei.app.ui.intro.AiSetup? = null,
    onIntroSetupConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val maxCores = remember { Runtime.getRuntime().availableProcessors() }
    val prefs = remember { context.getSharedPreferences("haven_ai_prefs", Context.MODE_PRIVATE) }
    val gson = remember { Gson() }

    var selectedModelPath by remember { mutableStateOf(prefs.getString("model_path", null)) }
    var availableModels by remember { mutableStateOf(ModelUtils.getAllAvailableModels(context, prefs, gson)) }
    var selectedPreset by remember { mutableStateOf(prefs.getString("ai_preset", "AUTO") ?: "AUTO") }
    var cpuCores by remember { mutableFloatStateOf(prefs.getFloat("cpu_cores", maxCores.toFloat())) }
    var creativityLevel by remember { mutableFloatStateOf(prefs.getFloat("temperature", 0.7f)) }
    var maxAnswerLength by remember {
        val saved = prefs.getFloat("max_tokens", 4096f)
        mutableFloatStateOf(if (saved < 64f) 4096f else saved)
    }
    var topP by remember { mutableFloatStateOf(prefs.getFloat("top_p", 0.9f)) }
    var topK by remember { mutableFloatStateOf(prefs.getFloat("top_k", 40f)) }
    var repeatPenalty by remember { mutableFloatStateOf(prefs.getFloat("repeat_penalty", 1.1f)) }
    var contextLength by remember { mutableFloatStateOf(prefs.getFloat("context_length", 4096f)) }
    var guidelinePrompt by remember { mutableStateOf(prefs.getString("guideline_prompt", "") ?: "") }
    var showAdvancedSettings by remember { mutableStateOf(prefs.getBoolean("show_advanced", false)) }
    var showWordCountDialog by remember { mutableStateOf(false) }

    val wordCountTweaks = remember {
        listOf(
            TweakOption(com.mucephei.app.ai.HavenStyle.LENGTH_CONCISE, "Concise", "concise"),
            TweakOption(com.mucephei.app.ai.HavenStyle.LENGTH_BALANCED, "Balanced", "moderate detail"),
            TweakOption(com.mucephei.app.ai.HavenStyle.LENGTH_COMPREHENSIVE, "Comprehensive", "comprehensive")
        )
    }

    val toneTweaks = remember {
        listOf(
            TweakOption(com.mucephei.app.ai.HavenStyle.TONE_SCIENTIFIC, "Scientific", "scientific"),
            TweakOption(com.mucephei.app.ai.HavenStyle.TONE_EMOTIONAL, "Emotional", "emotional"),
            TweakOption(com.mucephei.app.ai.HavenStyle.TONE_REFLECTIONAL, "Reflectional", "reflectional")
        )
    }

    val formatTweaks = remember {
        listOf(
            TweakOption("Format response as clear bullet points.", "Bullet Points", "bullet"),
            TweakOption("Format response as an ordered numbered list.", "Numbered List", "numbered"),
            TweakOption("Format response in well-structured prose paragraphs.", "Paragraphs", "prose")
        )
    }

    val audienceTweaks = remember {
        listOf(
            TweakOption("Explain for a complete beginner using simple analogies.", "Beginner", "beginner"),
            TweakOption("Target an informed audience with moderate technical detail.", "Intermediate", "informed"),
            TweakOption("Provide an advanced, deep-dive technical response for experts.", "Expert", "expert")
        )
    }

    val focusTweaks = remember {
        listOf(
            TweakOption("Focus on practical, actionable takeaways and concrete steps.", "Actionable", "actionable"),
            TweakOption("Present a balanced, multi-perspective, and neutral breakdown.", "Balanced", "balanced"),
            TweakOption("Analyze critically, highlighting risks, edge cases, and pitfalls.", "Critical", "critical")
        )
    }

    var selectedWordCountPrompt by remember {
        val saved = prefs.getString("tweak_word_count", null)
        mutableStateOf(
            saved ?: wordCountTweaks.find { guidelinePrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
        )
    }

    var selectedTonePrompt by remember {
        val saved = prefs.getString("tweak_tone", null)
        mutableStateOf(
            saved ?: toneTweaks.find { guidelinePrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
        )
    }

    var selectedFormatPrompt by remember {
        val saved = prefs.getString("tweak_format", null)
        mutableStateOf(
            saved ?: formatTweaks.find { guidelinePrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
        )
    }

    var selectedAudiencePrompt by remember {
        val saved = prefs.getString("tweak_audience", null)
        mutableStateOf(
            saved ?: audienceTweaks.find { guidelinePrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
        )
    }

    var selectedFocusPrompt by remember {
        val saved = prefs.getString("tweak_focus", null)
        mutableStateOf(
            saved ?: focusTweaks.find { guidelinePrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
        )
    }

    val updateTweaks: (String, String, String, String, String) -> Unit = { newWordCount, newTone, newFormat, newAudience, newFocus ->
        selectedWordCountPrompt = newWordCount
        selectedTonePrompt = newTone
        selectedFormatPrompt = newFormat
        selectedAudiencePrompt = newAudience
        selectedFocusPrompt = newFocus

        val combined = listOf(newWordCount, newTone, newFormat, newAudience, newFocus)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        guidelinePrompt = combined

        prefs.edit()
            .putString("tweak_word_count", newWordCount)
            .putString("tweak_tone", newTone)
            .putString("tweak_format", newFormat)
            .putString("tweak_audience", newAudience)
            .putString("tweak_focus", newFocus)
            .putString("guideline_prompt", combined)
            .apply()
    }

    val applyPreset: (String) -> Unit = { presetName ->
        selectedPreset = presetName
        prefs.edit().putString("ai_preset", presetName).apply()
        when (presetName) {
            "MAX" -> {
                cpuCores = maxCores.toFloat()
                creativityLevel = 0.8f
                maxAnswerLength = 8192f
                topP = 0.95f
                topK = 40f
                repeatPenalty = 1.1f
                contextLength = 8192f
            }
            "AUTO" -> {
                cpuCores = maxCores.toFloat()
                creativityLevel = 0.7f
                maxAnswerLength = 4096f
                topP = 0.9f
                topK = 40f
                repeatPenalty = 1.1f
                contextLength = 4096f
            }
            "MEMORY_EFFICIENT" -> {
                cpuCores = (maxCores / 2).coerceAtLeast(1).toFloat()
                creativityLevel = 0.6f
                maxAnswerLength = 2048f
                topP = 0.85f
                topK = 20f
                repeatPenalty = 1.15f
                contextLength = 2048f
            }
            "SPEED_OPTIMIZED" -> {
                cpuCores = maxCores.toFloat()
                creativityLevel = 0.7f
                maxAnswerLength = 2048f
                topP = 0.9f
                topK = 30f
                repeatPenalty = 1.1f
                contextLength = 4096f
            }
            "BATTERY_SAVER" -> {
                cpuCores = 2f.coerceAtMost(maxCores.toFloat())
                creativityLevel = 0.5f
                maxAnswerLength = 1024f
                topP = 0.8f
                topK = 20f
                repeatPenalty = 1.1f
                contextLength = 2048f
            }
        }
        prefs.edit()
            .putFloat("cpu_cores", cpuCores)
            .putFloat("temperature", creativityLevel)
            .putFloat("max_tokens", maxAnswerLength)
            .putFloat("top_p", topP)
            .putFloat("top_k", topK)
            .putFloat("repeat_penalty", repeatPenalty)
            .putFloat("context_length", contextLength)
            .apply()
    }

    // The conversation lives in HavenChatHolder, so the floating Haven panel in Oasis and this page
    // always show (and extend) the same chat.
    remember {
        val json = prefs.getString("chat_messages_json", null)
        val initial = (
            if (json != null) {
                try {
                    parseChatMessages(json) ?: listOf(
                        ChatMessage(
                            isUser = false,
                            text = "Welcome to AI Haven. Converse with your AI model or configure it via the top-right settings button."
                        )
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                    listOf(
                        ChatMessage(
                            isUser = false,
                            text = "Welcome to AI Haven. Converse with your AI model or configure it via the top-right settings button."
                        )
                    )
                }
            } else {
                listOf(
                    ChatMessage(
                        isUser = false,
                        text = "Welcome to AI Haven. Converse with your AI model or configure it via the top-right settings button."
                    )
                )
            }
        )
        if (!HavenChatHolder.initialized) {
            HavenChatHolder.messages = initial
            HavenChatHolder.initialized = true
        }
    }
    var messages by HavenChatHolder::messages

    // Saved a moment after the chat stops changing. Streaming adds a token many times a second, and
    // writing the whole conversation for each one made long chats stutter.
    LaunchedEffect(messages) {
        kotlinx.coroutines.delay(700)
        val json = withContext(Dispatchers.Default) { gson.toJson(messages) }
        prefs.edit().putString("chat_messages_json", json).apply()
    }

    var inputPrompt by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }
    var isGeneratingSuggestions by remember { mutableStateOf(false) }
    var currentGenerationJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var suggestionJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var activeAiMessageIndex by remember { mutableStateOf<Int?>(null) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var messageToExport by remember { mutableStateOf<String?>(null) }
    var isLoadingModel by remember { mutableStateOf(false) }
    // Derived from ModelManager on every change, so it cannot go stale (startup, settings, Stop, other screens).
    val remoteEngine = ModelManager.remoteEngine as? com.mucephei.app.ai.RemoteLLMEngine
    val modelStatusText = when {
        remoteEngine != null -> remoteEngine.label
        isLoadingModel -> "Loading model..."
        ModelManager.localEngine != null ->
            "On-device \u00B7 " + (ModelManager.localModelName ?: "model ready")
        else -> "On-device model not loaded"
    }

    val stopGeneration: () -> Unit = {
        currentGenerationJob?.cancel()
        currentGenerationJob = null
        isGenerating = false
        isGeneratingSuggestions = false
        suggestionJob?.cancel()
        // Releases the model and forgets it, so the next prompt reloads it rather than waiting on a dead engine.
        ModelManager.stopGeneration()
        activeAiMessageIndex?.let { idx ->
            if (idx in messages.indices) {
                messages = messages.mapIndexed { i, m ->
                    if (i == idx) {
                        val t = m.text
                        val stoppedText = if (t == "..." || t.isBlank()) "[Generation stopped by user]" else "${t.trimEnd()} [Stopped]"
                        m.copy(text = stoppedText)
                    } else {
                        m
                    }
                }
            }
        }
        activeAiMessageIndex = null
    }

    // allowWeb: true only for text the user typed themselves. Prompts handed over by other screens
    // (notes, summaries...) may contain private documents and are never turned into web searches.
    val processPrompt: (String, Boolean) -> Unit = { promptText, allowWeb ->
        if (promptText.isNotBlank() && !isGenerating) {
            val userMsg = ChatMessage(isUser = true, text = promptText)
            val aiMsg = ChatMessage(isUser = false, text = "...")
            messages = messages + userMsg + aiMsg
            val aiMessageIndex = messages.size - 1
            activeAiMessageIndex = aiMessageIndex

            isGenerating = true
            isGeneratingSuggestions = false
            suggestionJob?.cancel()

            currentGenerationJob = scope.launch(Dispatchers.IO) {
                try {
                    var engine = ModelManager.activeEngine
                    if (engine == null) {
                        withContext(Dispatchers.Main) { isLoadingModel = true }
                        val modelOp = ModelOperation(context)
                        val modelFile = if (!selectedModelPath.isNullOrBlank()) File(selectedModelPath!!) else null
                        try {
                            modelOp.loadModel(modelFile)
                        } finally {
                            isLoadingModel = false
                        }
                        engine = ModelManager.activeEngine
                    }

                    if (engine == null) {
                        withContext(Dispatchers.Main) {
                            messages = messages.mapIndexed { idx, m ->
                                if (idx == aiMessageIndex) m.copy(text = "Error: No AI model loaded. Please select a model in settings.") else m
                            }
                            isGeneratingSuggestions = false
                            isGenerating = false
                        }
                        return@launch
                    }

                    // Optional live web context: only when the user switched the Web button on. If the web
                    // can't be used (offline, providers down) we say so and answer from the model's own knowledge.
                    var webBlock = ""
                    var webSources = ""
                    var answerPrefix = ""
                    if (allowWeb && WebSearchSettings.isEnabled(context, WebSearchSettings.SCOPE_HAVEN)) {
                        withContext(Dispatchers.Main) {
                            messages = messages.mapIndexed { idx, m ->
                                if (idx == aiMessageIndex) m.copy(text = "Searching the web...") else m
                            }
                        }
                        val outcome = WebSearchService.get(context).search(
                            promptText,
                            // Roughly a fifth of the context window, in characters.
                            WebSearchOptions(maxContextChars = (contextLength * 0.8f).toInt().coerceIn(1200, 4500))
                        )
                        ensureActive()
                        when (outcome) {
                            is WebSearchOutcome.Success -> {
                                webBlock = outcome.context.promptBlock
                                webSources = outcome.context.sourcesFooter
                            }
                            is WebSearchOutcome.Unavailable -> {
                                if (outcome.userMessage.isNotBlank()) answerPrefix = outcome.userMessage + "\n\n"
                            }
                        }
                        withContext(Dispatchers.Main) {
                            messages = messages.mapIndexed { idx, m ->
                                if (idx == aiMessageIndex) m.copy(text = "...") else m
                            }
                        }
                    }

                    // Smart conversation history memory window (preserves multi-turn context safely within model limits)
                    val recentHistory = messages.subList(0, aiMessageIndex).takeLast(6)
                    var historyText = recentHistory.joinToString("\n") { msg ->
                        val snippet = if (msg.text.length > 800) msg.text.take(800) + "..." else msg.text
                        if (msg.isUser) "User: $snippet" else "Assistant: $snippet"
                    }
                    if (historyText.length > 2500) {
                        historyText = historyText.takeLast(2500)
                    }

                    // Input prompt limit for large documents/notes
                    val safePromptText = if (promptText.length > 6000) {
                        promptText.take(6000) + "\n\n[Note: Input truncated at 6,000 characters to fit model sequence limit]"
                    } else {
                        promptText
                    }

                    val webSection = if (webBlock.isNotBlank()) "$webBlock\n\n" else ""
                    val contextPrompt = if (historyText.isNotBlank()) {
                        "Previous Conversation Context:\n$historyText\n\n${webSection}User: $safePromptText\nAssistant:"
                    } else {
                        "${webSection}User: $safePromptText\nAssistant:"
                    }

                    // The user's style prompt plus, when switched on in Settings, the interest-tag tone.
                    val fullGuideline = com.mucephei.app.ai.AiPersonalization.withTone(context, guidelinePrompt)
                    val finalPrompt = if (fullGuideline.isNotBlank()) {
                        "$fullGuideline\n\n$contextPrompt"
                    } else {
                        contextPrompt
                    }

                    var accumulated = ""
                    var lastUiUpdate = 0L
                    engine.generateResponse(finalPrompt) { token, done ->
                        accumulated += token
                        // Redraw the chat at most ~16 times a second while streaming: rebuilding the message list
                        // for every single token made long answers stutter. The final token always goes through.
                        val now = System.currentTimeMillis()
                        if (!done && now - lastUiUpdate < 60) return@generateResponse
                        lastUiUpdate = now
                        val snapshot = accumulated
                        scope.launch(Dispatchers.Main) {
                            // A reasoning model's <think> section is never shown.
                            val visible = com.mucephei.app.ai.AiText.stripThink(snapshot, streaming = !done)
                            messages = messages.mapIndexed { idx, m ->
                                if (idx == aiMessageIndex) m.copy(text = answerPrefix + visible.ifEmpty { "..." }) else m
                            }
                            if (done) {
                                val finalText = com.mucephei.app.ai.AiText.stripThink(snapshot)
                                if (finalText.isBlank()) {
                                    messages = messages.mapIndexed { idx, m ->
                                        if (idx == aiMessageIndex) m.copy(text = "The local AI model did not generate a response. The input prompt or history may exceed the model's memory/context window limit. Try clearing chat history or shortening your prompt.") else m
                                    }
                                    isGeneratingSuggestions = false
                                    isGenerating = false
                                } else if (!snapshot.startsWith("Error") && !snapshot.startsWith("خطأ")) {
                                    // The answer is shown exactly as the model wrote it (no "..." added to answers that
                                    // merely end in a code block, a number or non-English punctuation).
                                    messages = messages.mapIndexed { idx, m ->
                                        if (idx == aiMessageIndex) m.copy(text = answerPrefix + finalText + webSources) else m
                                    }
                                    if (engine is com.mucephei.app.ai.RemoteLLMEngine) {
                                        // A cloud model can write suggestions while the user already types the next
                                        // question, so the chat is free again right away.
                                        isGenerating = false
                                        isGeneratingSuggestions = true
                                        suggestionJob = scope.launch(Dispatchers.IO) {
                                            try {
                                                val followUpPrompt = SuggestionGenerator.buildFollowUpPrompt(finalText)
                                                var sugAccumulated = ""
                                                engine.generateResponse(followUpPrompt) { sugToken, sugDone ->
                                                    sugAccumulated += sugToken
                                                    if (sugDone) {
                                                        val suggestions = SuggestionGenerator.parseFollowUpQuestions(sugAccumulated)
                                                        scope.launch(Dispatchers.Main) {
                                                            messages = messages.mapIndexed { idx, m ->
                                                                if (idx == aiMessageIndex) m.copy(suggestions = suggestions) else m
                                                            }
                                                            isGeneratingSuggestions = false
                                                        }
                                                    }
                                                }
                                            } catch (e: Exception) {
                                                e.printStackTrace()
                                                scope.launch(Dispatchers.Main) { isGeneratingSuggestions = false }
                                            }
                                        }
                                    } else {
                                        // An on-device model cannot write suggestions and answer at the same time, and
                                        // waiting for them kept the input locked for seconds after every reply.
                                        isGeneratingSuggestions = false
                                        isGenerating = false
                                    }
                                } else {
                                    isGeneratingSuggestions = false
                                    isGenerating = false
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        messages = messages.mapIndexed { idx, m ->
                            if (idx == aiMessageIndex) m.copy(text = "Error: ${e.localizedMessage}") else m
                        }
                        isGeneratingSuggestions = false
                        isGenerating = false
                    }
                }
            }
        }
    }

    // Process structured request or plain text prompt if received from other composables
    LaunchedEffect(incomingRequest, incomingPrompt) {
        if (incomingRequest is HavenRequest.ImportConversation) {
            // Hand-over of an existing conversation: show it, don't generate anything.
            onPromptConsumed()
            messages = messages + incomingRequest.toChatMessages()
            return@LaunchedEffect
        }
        val requestToProcess = incomingRequest ?: incomingPrompt?.let { HavenRequest.TextPrompt(it) }
        if (requestToProcess != null && requestToProcess.promptText.isNotBlank()) {
            onPromptConsumed()
            processPrompt(requestToProcess.promptText, false)
        }
    }

    // Scroll to bottom on new messages
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    BackHandler(enabled = pagerState.currentPage == 1) {
        scope.launch {
            pagerState.animateScrollToPage(0)
        }
    }

    // Model file picker launcher
    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                e.printStackTrace()
            }

            scope.launch(Dispatchers.IO) {
                try {
                    val fileName = ModelUtils.getFileNameFromUri(context, uri)
                    val existingAppFile = ModelUtils.checkExistingAppFile(context, fileName)

                    val targetFile: File? = if (existingAppFile != null) {
                        existingAppFile
                    } else {
                        ModelUtils.findDirectModelFile(context, uri, fileName)
                    }

                    if (targetFile == null || !targetFile.exists()) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "Direct path for $fileName not found. Grant All Files Access or place model in Downloads/Mu Cephei/Models.",
                                Toast.LENGTH_LONG
                            ).show()
                            if (!ModelUtils.hasAllFilesAccess()) {
                                ModelUtils.requestAllFilesAccess(context)
                            }
                        }
                        return@launch
                    }

                    if (!targetFile.canRead() && !targetFile.absolutePath.startsWith(context.filesDir.absolutePath)) {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "Permission denied reading ${targetFile.name}. Please grant All Files Access permission.",
                                Toast.LENGTH_LONG
                            ).show()
                            ModelUtils.requestAllFilesAccess(context)
                        }
                        return@launch
                    }

                    val modelOp = ModelOperation(context)
                    modelOp.loadModel(targetFile)

                    val isAppFile = targetFile.parentFile?.absolutePath == context.filesDir.absolutePath
                    val info = LocalModelInfo(
                        name = fileName,
                        path = targetFile.absolutePath,
                        isAppFile = isAppFile,
                        sizeBytes = targetFile.length()
                    )

                    ModelUtils.saveModelInfo(prefs, info, gson)

                    withContext(Dispatchers.Main) {
                        selectedModelPath = targetFile.absolutePath
                        prefs.edit().putString("model_path", targetFile.absolutePath).apply()
                        availableModels = ModelUtils.getAllAvailableModels(context, prefs, gson)
                        val toastMsg = if (existingAppFile != null) {
                            "Loaded existing model from app files: $fileName"
                        } else if (isAppFile) {
                            "Model copied to app files & loaded"
                        } else {
                            "Loaded directly from path without copying: $fileName"
                        }
                        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Failed to load model: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    // Re-check All Files Access whenever the user comes back to the app (e.g. from system settings): the
    // warning disappears at once and the model list refreshes without touching the refresh button.
    var hasAllFiles by remember { mutableStateOf(ModelUtils.hasAllFilesAccess()) }
    DisposableEffect(context) {
        val lifecycle = (context as? androidx.lifecycle.LifecycleOwner)?.lifecycle
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val now = ModelUtils.hasAllFilesAccess()
                if (now != hasAllFiles) {
                    hasAllFiles = now
                    scope.launch(Dispatchers.IO) {
                        val refreshed = ModelUtils.getAllAvailableModels(context, prefs, gson)
                        withContext(Dispatchers.Main) { availableModels = refreshed }
                    }
                }
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    var showRemoteAiSettings by remember { mutableStateOf(false) }
    val linkOpener = com.mucephei.app.ui.components.LocalLinkOpener.current

    if (showRemoteAiSettings) {
        com.mucephei.app.ui.components.RemoteAiDialog(onDismiss = { showRemoteAiSettings = false })
    }

    // The first-run introduction asked for an AI model to be set up: open the matching screen.
    LaunchedEffect(introSetup) {
        when (introSetup) {
            com.mucephei.app.ui.intro.AiSetup.LOCAL_MODEL -> modelPickerLauncher.launch(arrayOf("*/*"))
            com.mucephei.app.ui.intro.AiSetup.REMOTE_KEY -> showRemoteAiSettings = true
            else -> Unit
        }
        if (introSetup != null) onIntroSetupConsumed()
    }

    // Settings Dialog
    if (showSettingsDialog) {
        GlassDialog(
            title = "AI Assistant Settings",
            icon = Icons.Rounded.Psychology,
            subtitle = modelStatusText,
            onDismiss = { showSettingsDialog = false },
            footer = {
                GlassButton(
                    text = "Done",
                    onClick = { showSettingsDialog = false },
                    modifier = Modifier.weight(1f),
                    filled = true
                )
            }
        ) {
            run {
                run {
                    // 0. Remote AI (same dialog as Settings > AI model)
                    GlassCollapsible(
                        title = "AI source",
                        icon = Icons.Rounded.Cloud,
                        summary = com.mucephei.app.ai.RemoteAi.sourceLabel(context)
                    ) {
                        Text(
                            text = "Now using: " + com.mucephei.app.ai.RemoteAi.sourceLabel(context),
                            style = HandwritingTypography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                        )
                        GlassButton(
                            text = "Use a cloud model",
                            icon = Icons.Rounded.Cloud,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { showRemoteAiSettings = true }
                        )
                    }

                    // 1. Model File Selection
                    GlassCollapsible(
                        title = "On-device model",
                        icon = Icons.Rounded.Memory,
                        summary = if (!selectedModelPath.isNullOrBlank()) File(selectedModelPath!!).name else "No model file selected"
                    ) {
                        val currentFileName = if (!selectedModelPath.isNullOrBlank()) File(selectedModelPath!!).name else "No model file selected"
                        Text(
                            text = "Currently Selected: $currentFileName",
                            style = HandwritingTypography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                        GlassButton(
                            text = "Choose model file",
                            icon = Icons.Rounded.FolderOpen,
                            filled = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { modelPickerLauncher.launch(arrayOf("*/*")) }
                        )
                        Text(
                            text = "This app works best with small models such as Gemma-3-1B-INT4 (about 550 MB). " +
                                "Download the .task file from the official page (it needs a free Hugging Face login and " +
                                "accepting Google's license)",
                            style = HandwritingTypography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                        )
                        GlassButton(
                            text = "Open the Gemma-3-1B page in Oasis",
                            icon = Icons.Rounded.Language,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                showSettingsDialog = false
                                com.mucephei.app.ui.components.openLink(
                                    context, linkOpener,
                                    "https://huggingface.co/litert-community/Gemma3-1B-IT"
                                )
                            }
                        )

                        // Storage Permission Banner if All Files Access is not granted
                        if (!hasAllFiles) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "⚠️ Storage Permission Needed",
                                        style = HandwritingTypography.titleSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Text(
                                        text = "To scan and read model files directly from Downloads/Mu Cephei/Models or external storage without copying, All Files Access permission is required.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    GlassButton(
                                        text = "Grant all files access",
                                        tint = MaterialTheme.colorScheme.error,
                                        onClick = { ModelUtils.requestAllFilesAccess(context) }
                                    )
                                }
                            }
                        }


                    }


                    // Requirement 3 & 4 & 5: Saved & Detected Models
                    GlassCollapsible(title = "Saved & detected models", icon = Icons.Rounded.Storage) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tap a model to switch",
                                style = HandwritingTypography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                            IconButton(
                                onClick = {
                                    availableModels = ModelUtils.getAllAvailableModels(context, prefs, gson)
                                    Toast.makeText(context, "Refreshed models list", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Refresh Models",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(
                            text = "Models in Downloads/Mu Cephei/Models, app files, or previously used. Tap to switch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )

                        if (availableModels.isEmpty()) {
                            Text(
                                text = "Currently no models are detected. Place .gguf / .bin / .task / .litertlm files in 'Downloads/Mu Cephei/Models' or choose a file above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                availableModels.forEach { modelItem ->
                                    val isCurrent = selectedModelPath != null &&
                                            (selectedModelPath == modelItem.path || File(selectedModelPath!!).name == modelItem.name)

                                    val isAppFileLocation = modelItem.isAppFile ||
                                            modelItem.path.startsWith(context.filesDir.absolutePath)

                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                scope.launch(Dispatchers.IO) {
                                                    try {
                                                        // Requirement 2: Check app files first
                                                        val appFile = ModelUtils.checkExistingAppFile(context, modelItem.name)
                                                        val targetFile = appFile ?: File(modelItem.path)

                                                        if (!targetFile.exists() || targetFile.length() == 0L) {
                                                            withContext(Dispatchers.Main) {
                                                                Toast.makeText(context, "Model file not found: ${modelItem.name}", Toast.LENGTH_SHORT).show()
                                                                ModelUtils.removeSavedModelInfo(prefs, modelItem.path, gson)
                                                                availableModels = ModelUtils.getAllAvailableModels(context, prefs, gson)
                                                            }
                                                            return@launch
                                                        }

                                                        val modelOp = ModelOperation(context)
                                                        modelOp.loadModel(targetFile)

                                                        val updatedInfo = LocalModelInfo(
                                                            name = modelItem.name,
                                                            path = targetFile.absolutePath,
                                                            isAppFile = targetFile.parentFile?.absolutePath == context.filesDir.absolutePath,
                                                            sizeBytes = targetFile.length()
                                                        )
                                                        ModelUtils.saveModelInfo(prefs, updatedInfo, gson)

                                                        withContext(Dispatchers.Main) {
                                                            selectedModelPath = targetFile.absolutePath
                                                            prefs.edit().putString("model_path", targetFile.absolutePath).apply()
                                                            availableModels = ModelUtils.getAllAvailableModels(context, prefs, gson)
                                                            Toast.makeText(context, "Loaded model: ${targetFile.name}", Toast.LENGTH_SHORT).show()
                                                        }
                                                    } catch (e: Exception) {
                                                        e.printStackTrace()
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(context, "Failed to load model: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                                        }
                                                    }
                                                }
                                            },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isCurrent) glassAccent().copy(alpha = 0.20f) else Color.White.copy(alpha = 0.07f),
                                        border = if (isCurrent) BorderStroke(1.5.dp, glassAccent()) else BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = modelItem.name,
                                                        style = HandwritingTypography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (isCurrent) {
                                                        Text(
                                                            text = "✓ Active",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                                val locTag = if (isAppFileLocation) "App Files" else "Downloads / External"
                                                val sizeStr = ModelUtils.formatFileSize(modelItem.sizeBytes)
                                                Text(
                                                    text = "$locTag • $sizeStr",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                                )
                                            }

                                            // Requirement 4: Ability to delete specific models that were already copied to app files
                                            if (isAppFileLocation) {
                                                IconButton(
                                                    onClick = {
                                                        scope.launch(Dispatchers.IO) {
                                                            try {
                                                                val fileToDelete = File(modelItem.path)
                                                                if (fileToDelete.exists()) {
                                                                    fileToDelete.delete()
                                                                }
                                                                ModelUtils.removeSavedModelInfo(prefs, modelItem.path, gson)

                                                                val wasCurrent = selectedModelPath != null &&
                                                                        (selectedModelPath == modelItem.path || File(selectedModelPath!!).name == modelItem.name)

                                                                if (wasCurrent) {
                                                                    val modelOp = ModelOperation(context)
                                                                    modelOp.unloadModel()
                                                                }

                                                                withContext(Dispatchers.Main) {
                                                                    if (wasCurrent) {
                                                                        selectedModelPath = null
                                                                        prefs.edit().remove("model_path").apply()
                                                                    }
                                                                    availableModels = ModelUtils.getAllAvailableModels(context, prefs, gson)
                                                                    Toast.makeText(context, "Deleted ${modelItem.name} from app files", Toast.LENGTH_SHORT).show()
                                                                }
                                                            } catch (e: Exception) {
                                                                e.printStackTrace()
                                                                withContext(Dispatchers.Main) {
                                                                    Toast.makeText(context, "Failed to delete: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                                                }
                                                            }
                                                        }
                                                    }
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Delete,
                                                        contentDescription = "Delete model from app files",
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }


                    // 2. Presets & Modes (Shown directly by default)
                    GlassCollapsible(
                        title = "Speed & memory",
                        icon = Icons.Rounded.Tune,
                        summary = selectedPreset.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                    ) {
                        Text(
                            text = "Select an operation mode. 'Auto' is the default; 'Max' uses everything for the highest quality.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )

                        val presets = listOf(
                            Triple("MAX", "Max", "Everything maxed: max tokens, max context, all cores & highest quality"),
                            Triple("AUTO", "Auto Mode", "Model determines resources & settings dynamically based on request"),
                            Triple("MEMORY_EFFICIENT", "Memory Efficient", "Optimized memory usage with smaller context and token limits"),
                            Triple("SPEED_OPTIMIZED", "Speed Optimized", "Balanced settings for fast response generation and lower latency"),
                            Triple("BATTERY_SAVER", "Battery Saver", "Conserves battery by using fewer CPU cores and moderate limits")
                        )

                        presets.forEach { (key, title, desc) ->
                            val isSelected = selectedPreset == key
                            GlassChoiceTile(
                                title = title,
                                subtitle = desc,
                                selected = isSelected,
                                onClick = { applyPreset(key) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }


                    // 3. Common Response Prompts & Tweaks (Grouped by Type)
                    GlassCollapsible(
                        title = "Answer style",
                        icon = Icons.Rounded.AutoAwesome,
                        summary = "Tone, length, format, audience, focus"
                    ) {
                        Text(
                            text = "Choose response tweaks by type (select one from each type):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )

                        @OptIn(ExperimentalLayoutApi::class)
                        @Composable
                        fun TweakGroupSection(
                            title: String,
                            tweaks: List<TweakOption>,
                            selectedPrompt: String,
                            onSelectionChanged: (String) -> Unit
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = title,
                                    style = HandwritingTypography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    tweaks.forEach { option ->
                                        val isSelected = selectedPrompt == option.promptText
                                        GlassChip(
                                            text = option.label,
                                            selected = isSelected,
                                            onClick = {
                                                val next = if (isSelected) "" else option.promptText
                                                onSelectionChanged(next)
                                                val msg = if (!isSelected) "Applied: ${option.label}" else "Cleared ${title.lowercase()}"
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        TweakGroupSection(
                            title = "Answer length",
                            tweaks = wordCountTweaks,
                            selectedPrompt = selectedWordCountPrompt
                        ) { next ->
                            updateTweaks(next, selectedTonePrompt, selectedFormatPrompt, selectedAudiencePrompt, selectedFocusPrompt)
                        }

                        TweakGroupSection(
                            title = "Tone of Speech",
                            tweaks = toneTweaks,
                            selectedPrompt = selectedTonePrompt
                        ) { next ->
                            updateTweaks(selectedWordCountPrompt, next, selectedFormatPrompt, selectedAudiencePrompt, selectedFocusPrompt)
                        }

                        TweakGroupSection(
                            title = "Format & Structure",
                            tweaks = formatTweaks,
                            selectedPrompt = selectedFormatPrompt
                        ) { next ->
                            updateTweaks(selectedWordCountPrompt, selectedTonePrompt, next, selectedAudiencePrompt, selectedFocusPrompt)
                        }

                        TweakGroupSection(
                            title = "Target Audience",
                            tweaks = audienceTweaks,
                            selectedPrompt = selectedAudiencePrompt
                        ) { next ->
                            updateTweaks(selectedWordCountPrompt, selectedTonePrompt, selectedFormatPrompt, next, selectedFocusPrompt)
                        }

                        TweakGroupSection(
                            title = "Analytical Focus",
                            tweaks = focusTweaks,
                            selectedPrompt = selectedFocusPrompt
                        ) { next ->
                            updateTweaks(selectedWordCountPrompt, selectedTonePrompt, selectedFormatPrompt, selectedAudiencePrompt, next)
                        }
                    }


                    // Personalization: shared with Settings and with Ask AI, so a change here applies everywhere.
                    run {
                        val askPrefs = remember { context.getSharedPreferences("ask_ai_prefs", Context.MODE_PRIVATE) }
                        var toneOn by remember { mutableStateOf(com.mucephei.app.ai.AiPersonalization.toneEnabled(context)) }
                        var toneLevel by remember { mutableStateOf(com.mucephei.app.ai.AiPersonalization.toneLevel(context)) }
                        var anySource by remember { mutableStateOf(askPrefs.getBoolean("any_source", false)) }
                        var suggest by remember { mutableStateOf(askPrefs.getBoolean("suggest", false)) }
                        GlassCollapsible(
                            title = "Personalization & sources",
                            icon = Icons.Rounded.Psychology,
                            summary = (if (toneOn) "Interests: ${toneLevel.label}" else "Interests: off") +
                                (if (anySource) " \u00B7 any source" else "")
                        ) {
                            GlassSwitchRow(
                                title = "Talk in light of my interests",
                                subtitle = "Uses your interest tags (Settings > Interest tags)",
                                checked = toneOn,
                                onCheckedChange = { toneOn = it; com.mucephei.app.ai.AiPersonalization.setTone(context, it) }
                            )
                            if (toneOn) {
                                GlassSegmented(
                                    options = com.mucephei.app.ai.ToneLevel.values().map { it.label },
                                    selectedIndex = toneLevel.ordinal,
                                    onSelect = {
                                        toneLevel = com.mucephei.app.ai.ToneLevel.values()[it]
                                        com.mucephei.app.ai.AiPersonalization.setToneLevel(context, toneLevel)
                                    }
                                )
                            }
                            GlassSwitchRow(
                                title = "Answer using any source in Ask AI",
                                subtitle = "If the page or notes don\u2019t contain the answer, use the web or the model\u2019s knowledge",
                                checked = anySource,
                                onCheckedChange = { anySource = it; askPrefs.edit().putBoolean("any_source", it).apply() }
                            )
                            GlassSwitchRow(
                                title = "Suggest questions in Ask AI",
                                subtitle = "Shows model-written questions next to the built-in ones",
                                checked = suggest,
                                onCheckedChange = { suggest = it; askPrefs.edit().putBoolean("suggest", it).apply() }
                            )
                        }
                    }

                    // Advanced model parameters (folded by default; remembers its state)
                    GlassCollapsible(
                        title = "Advanced model parameters",
                        icon = Icons.Rounded.Tune,
                        expanded = showAdvancedSettings,
                        onExpandedChange = {
                            showAdvancedSettings = it
                            prefs.edit().putBoolean("show_advanced", it).apply()
                        }
                    ) {
                        if (showAdvancedSettings) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                // Processing Cores
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Processing Cores (${cpuCores.toInt()} / $maxCores available)",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = cpuCores,
                                        onValueChange = {
                                            cpuCores = it
                                            prefs.edit().putInt("cpu_cores", it.toInt()).apply()
                                        },
                                        valueRange = 1f..maxCores.toFloat(),
                                        steps = (maxCores - 2).coerceAtLeast(0)
                                    )
                                }

                                // Creativity Level (Temperature)
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Creativity Level (Temperature): ${String.format(Locale.US, "%.2f", creativityLevel)}",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = creativityLevel,
                                        onValueChange = {
                                            creativityLevel = it
                                            prefs.edit().putFloat("temperature", it).apply()
                                        },
                                        valueRange = 0.0f..1.0f
                                    )
                                }

                                // Top-P
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Top-P Sampling: ${String.format(Locale.US, "%.2f", topP)}",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = topP,
                                        onValueChange = {
                                            topP = it
                                            prefs.edit().putFloat("top_p", it).apply()
                                        },
                                        valueRange = 0.1f..1.0f
                                    )
                                }

                                // Top-K
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Top-K Sampling: ${topK.toInt()}",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = topK,
                                        onValueChange = {
                                            topK = it
                                            prefs.edit().putFloat("top_k", it).apply()
                                        },
                                        valueRange = 1f..100f
                                    )
                                }

                                // Repeat Penalty
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Repeat Penalty: ${String.format(Locale.US, "%.2f", repeatPenalty)}",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = repeatPenalty,
                                        onValueChange = {
                                            repeatPenalty = it
                                            prefs.edit().putFloat("repeat_penalty", it).apply()
                                        },
                                        valueRange = 1.0f..2.0f
                                    )
                                }

                                // Maximum Answer Length
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Maximum Answer Length: ${maxAnswerLength.toInt()} tokens",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = maxAnswerLength,
                                        onValueChange = {
                                            maxAnswerLength = it
                                            prefs.edit().putFloat("max_tokens", it).apply()
                                        },
                                        valueRange = 64f..16384f
                                    )
                                }

                                // Context Length
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Context Window Length: ${contextLength.toInt()} tokens",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Slider(
                                        value = contextLength,
                                        onValueChange = {
                                            contextLength = it
                                            prefs.edit().putFloat("context_length", it).apply()
                                        },
                                        valueRange = 1024f..16384f
                                    )
                                }

                                // Guideline / Custom Instructions Prompt
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Custom Guideline / Prompt",
                                        style = HandwritingTypography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    OutlinedTextField(
                                        value = guidelinePrompt,
                                        onValueChange = { newPrompt ->
                                            guidelinePrompt = newPrompt
                                            prefs.edit().putString("guideline_prompt", newPrompt).apply()
                                            val matchedWordCount = wordCountTweaks.find { newPrompt.contains(it.promptText) || newPrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
                                            val matchedTone = toneTweaks.find { newPrompt.contains(it.promptText) || newPrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
                                            val matchedFormat = formatTweaks.find { newPrompt.contains(it.promptText) || newPrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
                                            val matchedAudience = audienceTweaks.find { newPrompt.contains(it.promptText) || newPrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""
                                            val matchedFocus = focusTweaks.find { newPrompt.contains(it.promptText) || newPrompt.contains(it.keyword, ignoreCase = true) }?.promptText ?: ""

                                            selectedWordCountPrompt = matchedWordCount
                                            selectedTonePrompt = matchedTone
                                            selectedFormatPrompt = matchedFormat
                                            selectedAudiencePrompt = matchedAudience
                                            selectedFocusPrompt = matchedFocus

                                            prefs.edit()
                                                .putString("tweak_word_count", matchedWordCount)
                                                .putString("tweak_tone", matchedTone)
                                                .putString("tweak_format", matchedFormat)
                                                .putString("tweak_audience", matchedAudience)
                                                .putString("tweak_focus", matchedFocus)
                                                .apply()
                                        },
                                        placeholder = { Text("e.g., Respond in 10 words or less") },
                                        modifier = Modifier.fillMaxWidth(),
                                        textStyle = HandwritingTypography.bodyMedium,
                                        maxLines = 3
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Header Row with Clear Chat & Settings buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Haven",
                    style = HandwritingTypography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = modelStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }

            // Actions Row: Clear Chat & Settings
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ThemedActionButton(
                    icon = Icons.Rounded.Delete,
                    contentDescription = "Clear Chat",
                    tint = MaterialTheme.colorScheme.error,
                    onClick = {
                        messages = listOf(
                            ChatMessage(
                                isUser = false,
                                text = "Welcome to AI Haven. Converse with your AI model or configure it via the top-right settings button."
                            )
                        )
                        prefs.edit().remove("chat_messages_json").apply()
                        Toast.makeText(context, "Conversation history cleared", Toast.LENGTH_SHORT).show()
                    }
                )

                ThemedActionButton(
                    onClick = { showSettingsDialog = true },
                    icon = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = glassAccent()
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
            modifier = Modifier.padding(horizontal = 14.dp)
        )

        // Message Export / Send Dialog
        if (messageToExport != null) {
            GlassDialog(
                title = "Use this answer",
                subtitle = "Send it to another screen",
                icon = Icons.Rounded.Send,
                onDismiss = { messageToExport = null },
                footer = {
                    GlassButton(text = "Close", onClick = { messageToExport = null }, modifier = Modifier.weight(1f), filled = true)
                }
            ) {
                run {
                    run {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 110.dp)
                                .border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    RoundedCornerShape(8.dp)
                                ),
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.06f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(8.dp)
                            ) {
                                MarkdownText(
                                    text = messageToExport!!,
                                    style = HandwritingTypography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                )
                            }
                        }


                        GlassButton(
                            text = "Save as New Note in Capsule",
                            filled = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val text = messageToExport!!
                                messageToExport = null
                                scope.launch(Dispatchers.IO) {
                                    val note = Note(title = "AI Haven Output", bodyText = text, folder = com.mucephei.app.data.model.HAVEN_AI_FOLDER)
                                    repository.saveNote(note)
                                    withContext(Dispatchers.Main) {
                                        Toast.makeText(context, "Saved as new note in Capsule", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        )

                        GlassButton(
                            text = "Append to Latest Note",
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val text = messageToExport!!
                                messageToExport = null
                                scope.launch(Dispatchers.IO) {
                                    val latestNote = repository.allNotes.firstOrNull()?.maxByOrNull { it.updatedAt }
                                    if (latestNote != null) {
                                        val updated = latestNote.copy(
                                            bodyText = "${latestNote.bodyText}\n\n$text",
                                            updatedAt = System.currentTimeMillis()
                                        )
                                        repository.saveNote(updated)
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(context, "Appended to latest note", Toast.LENGTH_SHORT).show()
                                        }
                                    } else {
                                        val newNote = Note(title = "AI Haven Output", bodyText = text, folder = com.mucephei.app.data.model.HAVEN_AI_FOLDER)
                                        repository.saveNote(newNote)
                                        withContext(Dispatchers.Main) {
                                            Toast.makeText(context, "Created new note in Capsule", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        )

                        GlassButton(
                            text = "Search with Oasis",
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val text = messageToExport!!
                                messageToExport = null
                                onSearchWithOasis(text)
                            }
                        )

                        GlassButton(
                            text = "Copy to Clipboard",
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val text = messageToExport!!
                                messageToExport = null
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val clip = android.content.ClipData.newPlainText("Haven Output", text)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                            }
                        )

                        GlassButton(
                            text = "Share Text",
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val text = messageToExport!!
                                messageToExport = null
                                val sendIntent = Intent().apply {
                                    action = Intent.ACTION_SEND
                                    putExtra(Intent.EXTRA_TEXT, text)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, null))
                            }
                        )
                    }
                }
            }
        }

        // Chat Messages List
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (msg.isUser) {
                            glassAccent().copy(alpha = 0.26f)
                        } else {
                            Color.White.copy(alpha = 0.08f)
                        },
                        modifier = Modifier
                            .widthIn(max = 350.dp)
                            .border(
                                1.dp,
                                if (msg.isUser) glassAccent().copy(alpha = 0.50f)
                                else Color.White.copy(alpha = 0.16f),
                                RoundedCornerShape(16.dp)
                            )
                            .clickable { messageToExport = msg.text }
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp)
                        ) {
                            MarkdownText(
                                text = msg.text,
                                style = HandwritingTypography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap for options",
                                style = MaterialTheme.typography.labelSmall,
                                color = glassAccent().copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // Indicator while generating follow-up suggestions
            if (isGeneratingSuggestions) {
                item(key = "generating_suggestions_indicator") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Generating follow-up question / actions for you",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }

            // Contextual Follow-up Suggestions (Generated directly by the Model)
            val lastMessage = messages.lastOrNull()
            if (lastMessage != null && !lastMessage.isUser && !isGenerating && lastMessage.text.isNotBlank() && lastMessage.suggestions.isNotEmpty()) {
                item(key = "follow_up_suggestions_${lastMessage.id}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = "Suggested follow-ups:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
                        )
                        lastMessage.suggestions.forEach { suggestion ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.07f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        glassAccent().copy(alpha = 0.45f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { processPrompt(suggestion, true) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "✨",
                                        style = HandwritingTypography.bodySmall
                                    )
                                    MarkdownText(
                                        text = suggestion,
                                        style = HandwritingTypography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Input Bar
        Surface(
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WebSearchToggle(scope = WebSearchSettings.SCOPE_HAVEN)

                OutlinedTextField(
                    value = inputPrompt,
                    onValueChange = { inputPrompt = it },
                    placeholder = {
                        Text(
                            if (remoteEngine != null) "Ask ${remoteEngine.providerName}..." else "Ask your local AI model...",
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.weight(1f),
                    textStyle = HandwritingTypography.bodyMedium,
                    shape = RoundedCornerShape(26.dp),
                    maxLines = 4,
                    enabled = !isGenerating,
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = glassAccent(),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                        focusedContainerColor = Color.White.copy(alpha = 0.08f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.05f)
                    )
                )

                if (isGenerating) {
                    IconButton(
                        onClick = stopGeneration,
                        modifier = Modifier
                            .size(44.dp)
                            .background(MaterialTheme.colorScheme.errorContainer, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop Generation",
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            if (inputPrompt.isBlank() || isGenerating) return@IconButton
                            val promptText = inputPrompt.trim()
                            inputPrompt = ""
                            processPrompt(promptText, true)
                        },
                        enabled = inputPrompt.isNotBlank() && !isGenerating,
                        modifier = Modifier
                            .size(48.dp)
                            .background(
                                if (inputPrompt.isNotBlank() && !isGenerating) glassAccent().copy(alpha = 0.92f)
                                else Color.White.copy(alpha = 0.12f),
                                CircleShape
                            )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send Message",
                            tint = if (inputPrompt.isNotBlank() && !isGenerating) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview
@Composable
private fun HavenPreview() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val db = remember {
        androidx.room.Room.inMemoryDatabaseBuilder(context, com.mucephei.app.data.db.AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }
    val repo = remember { NoteRepository(context, db.noteDao()) }
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { 3 })
    com.mucephei.app.theme.GlassMaterialTheme(
        colorScheme = androidx.compose.material3.darkColorScheme(),
        typography = androidx.compose.material3.Typography(),
        glassify = true
    ) {
        Haven(
            pagerState = pagerState,
            repository = repo
        )
    }
}


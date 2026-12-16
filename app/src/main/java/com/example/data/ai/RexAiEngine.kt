package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.data.parsers.OnDeviceVisionAnalyzer
import com.example.domain.model.ApkInspectionReport
import com.example.domain.model.GitHubInspectionReport
import com.example.domain.model.WebsiteInspectionReport
import com.example.security.isFirebaseInitialized
import com.example.data.prefs.AiEngineMode
import com.example.data.prefs.RexLocalSettings
import com.example.domain.model.ChatMessageItem
import com.example.domain.model.GeneratedFile
import com.example.domain.model.ModCategory
import com.example.domain.model.ModificationRecommendation
import com.example.domain.model.ModificationReport
import com.example.domain.model.ScreenVisionItem
import com.example.domain.model.ScreenshotAnalysisReport
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val TAG = "RexAiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class ChatResponseResult(
    val text: String,
    val modelUsed: String,
    val groundingSources: List<String>
)

class RexAiEngine(private val context: Context) {

    private val customHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    // --- Structured Schemas ---

    private val modificationReportSchema = Schema.obj(
        properties = mapOf(
            "existingFeatures" to Schema.array(Schema.string()),
            "existingArchitecture" to Schema.string(),
            "uiDesignAnalysis" to Schema.string(),
            "potentialBugs" to Schema.array(Schema.string()),
            "missingFeatures" to Schema.array(Schema.string()),
            "performanceIssues" to Schema.array(Schema.string()),
            "securityIssues" to Schema.array(Schema.string()),
            "reconstructionSteps" to Schema.array(Schema.string()),
            "recommendations" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "category" to Schema.enumeration(
                            listOf("FEATURE", "ARCHITECTURE", "UI_DESIGN", "BUG_FIX", "PERFORMANCE", "SECURITY", "ENHANCEMENT")
                        ),
                        "title" to Schema.string(),
                        "whatChanges" to Schema.string(),
                        "whyChange" to Schema.string(),
                        "affectedScreen" to Schema.string(),
                        "affectedFiles" to Schema.array(Schema.string()),
                        "expectedResult" to Schema.string()
                    )
                )
            )
        )
    )

    private val screenshotSchema = Schema.obj(
        properties = mapOf(
            "appRelationshipSummary" to Schema.string(),
            "reconstructionPlan" to Schema.array(Schema.string()),
            "screens" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "screenName" to Schema.string(),
                        "layoutSummary" to Schema.string(),
                        "components" to Schema.array(Schema.string()),
                        "colorTokens" to Schema.array(Schema.string()),
                        "typographyNotes" to Schema.string(),
                        "navigationHints" to Schema.string(),
                        "inferredInteractions" to Schema.array(Schema.string())
                    )
                )
            )
        )
    )

    private val codeGenSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(),
            "files" to Schema.array(
                Schema.obj(
                    properties = mapOf(
                        "path" to Schema.string(),
                        "language" to Schema.string(),
                        "content" to Schema.string()
                    )
                )
            )
        )
    )

    // --- Lazy Models ---

    private fun systemArchitectInstruction(): Content = content {
        text(
            "You are REX AI (Reverse Engineer Anything AI), a senior software architect and native Android Kotlin/Compose engineer. " +
                "Always clearly distinguish verified extracted facts from AI-inferred behavior. Never claim to recover private server source code, " +
                "original signing keys, or DRM-protected secrets. Generate clean, original, independently implemented Kotlin, Jetpack Compose, Material 3, or web code."
        )
    }

    private val primaryReportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = modificationReportSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackReportModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = modificationReportSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val primaryVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-neon",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = screenshotSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackVisionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = screenshotSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val primaryCodeGenModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = codeGenSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackCodeGenModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = codeGenSchema
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    private val standardChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
            }
        )
    }

    // High thinking mode: gemini-4-carbon with ThinkingLevel.HIGH and NO maxOutputTokens set
    private val highThinkingChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-carbon",
            systemInstruction = systemArchitectInstruction(),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.HIGH }
            }
        )
    }

    // Google Search grounding mode: gemini-4-hydrogen with Tool.googleSearch()
    private val groundedChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            systemInstruction = systemArchitectInstruction(),
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
            }
        )
    }

    // --- Failover helper ---

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    // --- Public Capabilities ---

    suspend fun generateModificationReport(
        evidenceSummary: String,
        settings: RexLocalSettings
    ): Result<ModificationReport> {
        return try {
            val prompt = """
                Analyze the following verified software inspection evidence and generate a comprehensive modification and reconstruction report.
                Include: existingFeatures, existingArchitecture, uiDesignAnalysis, potentialBugs, missingFeatures, performanceIssues, securityIssues, reconstructionSteps, and detailed actionable recommendations (each with category, title, whatChanges, whyChange, affectedScreen, affectedFiles, expectedResult).

                VERIFIED EVIDENCE:
                $evidenceSummary
            """.trimIndent()

            val jsonText = if (settings.aiEngineMode == AiEngineMode.CUSTOM_ENDPOINT && settings.customEndpointUrl.isNotBlank()) {
                callCustomOpenAiCompatible(
                    settings = settings,
                    prompt = "$prompt\n\nRespond strictly with valid JSON matching keys: existingFeatures, existingArchitecture, uiDesignAnalysis, potentialBugs, missingFeatures, performanceIssues, securityIssues, reconstructionSteps, recommendations."
                )
            } else {
                if (!isFirebaseInitialized(context)) {
                    return Result.failure(
                        IllegalStateException(
                            "Firebase AI Logic needs google-services.json (or enable Custom Endpoint in Settings). Static extraction files were preserved."
                        )
                    )
                }
                runWithFallback(primaryReportModel, fallbackReportModel) { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                    sb.toString()
                }
            }

            Result.success(parseModificationReport(jsonText))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed generating modification report", e)
            Result.failure(e)
        }
    }

    suspend fun analyzeScreenshots(
        uris: List<Uri>,
        contextNotes: String
    ): Result<ScreenshotAnalysisReport> {
        return try {
            if (uris.isEmpty()) {
                return Result.failure(IllegalArgumentException("Select at least one screenshot to analyze."))
            }
            val bitmaps = withContext(Dispatchers.IO) {
                uris.take(5).mapNotNull { loadScaledBitmap(it, maxDimension = 1280) }
            }
            if (bitmaps.isEmpty()) {
                return Result.failure(IllegalStateException("Unable to decode selected screenshots."))
            }

            val promptContent = content {
                text(
                    """
                    Analyze these ${bitmaps.size} UI screenshot(s).
                    Identify for each screen: screenName, layoutSummary, components, colorTokens (hex), typographyNotes, navigationHints, and inferredInteractions (clearly noting inferred behaviors vs visible appearance).
                    Also provide appRelationshipSummary showing how the screens relate to one another and reconstructionPlan steps for building an original Kotlin Jetpack Compose Material 3 implementation.
                    Additional user notes: ${contextNotes.ifBlank { "None" }}
                    """.trimIndent()
                )
                bitmaps.forEach { image(it) }
            }

            if (!isFirebaseInitialized(context)) {
                return OnDeviceVisionAnalyzer.analyze(context, uris, contextNotes)
            }

            val jsonText = runWithFallback(primaryVisionModel, fallbackVisionModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }

            Result.success(parseScreenshotReport(jsonText, bitmaps.size))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Screenshot analysis failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateReconstructedCode(
        projectName: String,
        evidenceContext: String,
        instructions: String,
        existingFiles: List<GeneratedFile>,
        settings: RexLocalSettings
    ): Result<Pair<String, List<GeneratedFile>>> {
        return try {
            val fileContext = existingFiles.take(8).joinToString("\n\n") { f ->
                "--- FILE: ${f.path} ---\n${f.content.take(3500)}"
            }
            val prompt = """
                Generate or update an original, production-clean Android Kotlin + Jetpack Compose + Material 3 project (or web files if targeting a website reconstruction) for project "$projectName".
                Provide complete, compilable source files (e.g., app/src/main/AndroidManifest.xml, app/src/main/java/com/rexgenerated/app/MainActivity.kt, app/src/main/java/com/rexgenerated/app/ui/theme/Theme.kt, screens, and ViewModel).
                Never write TODO stubs or omit implementation.

                MODIFICATION / RECONSTRUCTION INSTRUCTIONS:
                $instructions

                VERIFIED EVIDENCE CONTEXT:
                ${evidenceContext.take(4500)}

                EXISTING FILES SNAPSHOT:
                $fileContext
            """.trimIndent()

            val jsonText = if (settings.aiEngineMode == AiEngineMode.CUSTOM_ENDPOINT && settings.customEndpointUrl.isNotBlank()) {
                callCustomOpenAiCompatible(
                    settings = settings,
                    prompt = "$prompt\n\nRespond strictly with valid JSON: {\"summary\": \"...\", \"files\": [{\"path\": \"...\", \"language\": \"kotlin\", \"content\": \"...\"}]}"
                )
            } else {
                if (!isFirebaseInitialized(context)) {
                    return Result.failure(
                        IllegalStateException(
                            "Firebase AI code generation requires google-services.json (or enable Custom Endpoint in Settings)."
                        )
                    )
                }
                runWithFallback(primaryCodeGenModel, fallbackCodeGenModel) { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                    sb.toString()
                }
            }

            val parsed = parseGeneratedFiles(jsonText, existingFiles)
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Code generation failed", e)
            Result.failure(e)
        }
    }

    suspend fun streamArchitectChat(
        history: List<ChatMessageItem>,
        userPrompt: String,
        projectContext: String,
        useDeepThinking: Boolean,
        useSearchGrounding: Boolean,
        settings: RexLocalSettings,
        onStreamDelta: (String) -> Unit
    ): Result<ChatResponseResult> {
        return try {
            if (settings.aiEngineMode == AiEngineMode.CUSTOM_ENDPOINT && settings.customEndpointUrl.isNotBlank()) {
                val fullPrompt = buildString {
                    if (projectContext.isNotBlank()) {
                        append("ACTIVE PROJECT CONTEXT:\n").append(projectContext.take(4000)).append("\n\n")
                    }
                    history.takeLast(8).forEach { msg ->
                        append(msg.role.uppercase()).append(": ").append(msg.content).append("\n")
                    }
                    append("USER: ").append(userPrompt)
                }
                val answer = callCustomOpenAiCompatible(settings, fullPrompt)
                onStreamDelta(answer)
                return Result.success(
                    ChatResponseResult(
                        text = answer,
                        modelUsed = settings.customModelName,
                        groundingSources = emptyList()
                    )
                )
            }

            if (!isFirebaseInitialized(context)) {
                return Result.failure(
                    IllegalStateException(
                        "Cloud AI chat requires google-services.json in the APK, or configure a Custom Endpoint in Settings."
                    )
                )
            }

            val chatHistory = buildList {
                if (projectContext.isNotBlank()) {
                    add(content("user") { text("Active project evidence context:\n${projectContext.take(4000)}") })
                    add(content("model") { text("Understood. I have loaded the active REX AI project context.") })
                }
                history.takeLast(12).forEach { item ->
                    add(content(if (item.role == "user") "user" else "model") { text(item.content) })
                }
            }

            when {
                useSearchGrounding -> {
                    val response = withTimeout(45_000L) {
                        val chat = groundedChatModel.startChat(history = chatHistory)
                        chat.sendMessage(userPrompt)
                    }
                    val text = response.text.orEmpty()
                    val sources = response.candidates.firstOrNull()
                        ?.groundingMetadata
                        ?.groundingChunks
                        ?.mapNotNull { chunk ->
                            val title = chunk.web?.title
                            val uri = chunk.web?.uri
                            if (!title.isNullOrBlank() && !uri.isNullOrBlank()) "$title — $uri" else uri ?: title
                        }
                        ?.distinct()
                        ?: emptyList()
                    onStreamDelta(text)
                    Result.success(
                        ChatResponseResult(
                            text = text.ifBlank { "No grounded answer returned." },
                            modelUsed = "gemini-4-hydrogen (Search Grounding)",
                            groundingSources = sources
                        )
                    )
                }

                useDeepThinking -> {
                    // High thinking mode on gemini-4-carbon (ThinkingLevel.HIGH, no maxOutputTokens)
                    val fullText = withTimeout(55_000L) {
                        val chat = highThinkingChatModel.startChat(history = chatHistory)
                        val sb = StringBuilder()
                        chat.sendMessageStream(userPrompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                sb.append(delta)
                                onStreamDelta(sb.toString())
                            }
                        }
                        sb.toString()
                    }
                    Result.success(
                        ChatResponseResult(
                            text = fullText.ifBlank { "No response returned." },
                            modelUsed = "gemini-4-carbon (High Thinking)",
                            groundingSources = emptyList()
                        )
                    )
                }

                else -> {
                    var modelUsed = "gemini-4-hydrogen"
                    val fullText = runWithFallback(standardChatModel, fallbackChatModel) { model ->
                        modelUsed = if (model === fallbackChatModel) "gemini-3.5-flash-lite" else "gemini-4-hydrogen"
                        val chat = model.startChat(history = chatHistory)
                        val sb = StringBuilder()
                        chat.sendMessageStream(userPrompt).collect { chunk ->
                            val delta = chunk.text
                            if (!delta.isNullOrEmpty()) {
                                sb.append(delta)
                                onStreamDelta(sb.toString())
                            }
                        }
                        sb.toString()
                    }
                    Result.success(
                        ChatResponseResult(
                            text = fullText.ifBlank { "No response returned." },
                            modelUsed = modelUsed,
                            groundingSources = emptyList()
                        )
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Chat request timed out", e)
            Result.failure(IllegalStateException("AI request timed out. Try again or disable deep thinking for faster replies."))
        } catch (e: Exception) {
            Log.e(TAG, "Chat inference failed", e)
            Result.failure(e)
        }
    }

    // --- Helpers ---

    private suspend fun callCustomOpenAiCompatible(
        settings: RexLocalSettings,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        val base = settings.customEndpointUrl.trim().trimEnd('/')
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

        val messagesArr = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", "You are REX AI, an expert reverse engineering and Kotlin/Compose software architect."))
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val bodyJson = JSONObject().apply {
            put("model", settings.customModelName)
            put("messages", messagesArr)
            put("temperature", 0.2)
        }
        val reqBuilder = Request.Builder()
            .url(url)
            .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
        if (settings.customApiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${settings.customApiKey}")
        }
        customHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("Custom AI endpoint returned HTTP ${resp.code}: ${raw.take(200)}")
            }
            val obj = JSONObject(raw)
            val choices = obj.optJSONArray("choices")
            if (choices != null && choices.length() > 0) {
                return@withContext choices.getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            }
            obj.optString("response", raw)
        }
    }

    private fun parseModificationReport(rawJson: String): ModificationReport {
        val clean = extractJsonObjectString(rawJson)
        val json = JSONObject(clean)
        fun strList(key: String): List<String> {
            val arr = json.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }
        val recsArr = json.optJSONArray("recommendations") ?: JSONArray()
        val recs = (0 until recsArr.length()).map { idx ->
            val r = recsArr.getJSONObject(idx)
            val catRaw = r.optString("category", "ENHANCEMENT")
            val category = ModCategory.entries.firstOrNull { it.name.equals(catRaw, true) }
                ?: ModCategory.ENHANCEMENT
            val filesArr = r.optJSONArray("affectedFiles") ?: JSONArray()
            val files = (0 until filesArr.length()).map { filesArr.optString(it) }
            ModificationRecommendation(
                id = UUID.randomUUID().toString(),
                category = category,
                title = r.optString("title", "Recommended Improvement"),
                whatChanges = r.optString("whatChanges"),
                whyChange = r.optString("whyChange"),
                affectedScreen = r.optString("affectedScreen", "MainScreen"),
                affectedFiles = files,
                expectedResult = r.optString("expectedResult"),
                selected = true
            )
        }
        return ModificationReport(
            existingFeatures = strList("existingFeatures"),
            existingArchitecture = json.optString("existingArchitecture"),
            uiDesignAnalysis = json.optString("uiDesignAnalysis"),
            potentialBugs = strList("potentialBugs"),
            missingFeatures = strList("missingFeatures"),
            performanceIssues = strList("performanceIssues"),
            securityIssues = strList("securityIssues"),
            recommendations = recs,
            reconstructionSteps = strList("reconstructionSteps")
        )
    }

    private fun parseScreenshotReport(rawJson: String, count: Int): ScreenshotAnalysisReport {
        val clean = extractJsonObjectString(rawJson)
        val json = JSONObject(clean)
        fun arrStrings(obj: JSONObject, key: String): List<String> {
            val arr = obj.optJSONArray(key) ?: return emptyList()
            return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }
        val screensArr = json.optJSONArray("screens") ?: JSONArray()
        val screens = (0 until screensArr.length()).map { idx ->
            val s = screensArr.getJSONObject(idx)
            ScreenVisionItem(
                screenName = s.optString("screenName", "Screen ${idx + 1}"),
                layoutSummary = s.optString("layoutSummary"),
                components = arrStrings(s, "components"),
                colorTokens = arrStrings(s, "colorTokens"),
                typographyNotes = s.optString("typographyNotes"),
                navigationHints = s.optString("navigationHints"),
                inferredInteractions = arrStrings(s, "inferredInteractions")
            )
        }
        return ScreenshotAnalysisReport(
            screenCount = count,
            appRelationshipSummary = json.optString("appRelationshipSummary"),
            screens = screens,
            reconstructionPlan = arrStrings(json, "reconstructionPlan")
        )
    }

    private fun parseGeneratedFiles(
        rawJson: String,
        existingFiles: List<GeneratedFile>
    ): Pair<String, List<GeneratedFile>> {
        val clean = extractJsonObjectString(rawJson)
        val json = JSONObject(clean)
        val summary = json.optString("summary", "Generated reconstructed source files")
        val arr = json.optJSONArray("files") ?: JSONArray()
        val existingByPath = existingFiles.associateBy { it.path }

        val updatedMap = existingByPath.toMutableMap()
        for (i in 0 until arr.length()) {
            val f = arr.getJSONObject(i)
            val path = f.optString("path").trimStart('/')
            val lang = f.optString("language", "kotlin")
            val content = f.optString("content")
            if (path.isNotBlank() && content.isNotBlank()) {
                val prev = existingByPath[path]?.content
                updatedMap[path] = GeneratedFile(
                    path = path,
                    language = lang,
                    content = content,
                    isModified = prev != content,
                    previousContent = prev
                )
            }
        }
        return summary to updatedMap.values.toList()
    }

    private fun extractJsonObjectString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) return trimmed
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        return if (start >= 0 && end > start) trimmed.substring(start, end + 1) else trimmed
    }

    private fun loadScaledBitmap(uri: Uri, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        var sampleSize = 1
        while (boundsOpts.outWidth / sampleSize > maxDimension || boundsOpts.outHeight / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    companion object {
        fun buildEvidenceSummary(
            apk: ApkInspectionReport?,
            web: WebsiteInspectionReport?,
            git: GitHubInspectionReport?,
            shots: ScreenshotAnalysisReport?
        ): String = buildString {
            apk?.let {
                appendLine("=== VERIFIED APK BINARY FACTS ===")
                appendLine("File: ${it.fileName} (${it.fileSizeBytes} bytes, SHA-256: ${it.sha256.take(16)}...)")
                appendLine("Package: ${it.packageName} | Version: ${it.versionName} (${it.versionCode})")
                appendLine("SDK: min=${it.minSdk}, target=${it.targetSdk}")
                appendLine("Permissions (${it.permissions.size}): ${it.permissions.take(15).joinToString()}")
                appendLine("Activities (${it.activities.size}): ${it.activities.take(12).joinToString()}")
                appendLine("Services (${it.services.size}): ${it.services.take(8).joinToString()}")
                appendLine("DEX: ${it.dexFileCount} files, ${it.dexTotalClasses} classes, ${it.dexTotalMethods} methods")
                appendLine("Detected Libraries: ${it.detectedDependencies.joinToString()}")
                appendLine("API Endpoints Found: ${it.apiEndpointsFound.take(10).joinToString()}")
                appendLine("Native Libs: ${it.nativeLibraries.take(10).joinToString()}")
                if (it.architectureGraph.isNotEmpty()) {
                    appendLine("Recovered Architecture Layers: ${it.architectureGraph.joinToString(" | ")}")
                }
            }
            web?.let {
                appendLine("=== VERIFIED WEBSITE FACTS ===")
                appendLine("Origin: ${it.url} | Title: ${it.title} (${it.htmlByteSize} bytes)")
                appendLine("Frameworks: ${it.frameworksDetected.joinToString()}")
                appendLine("Stylesheets: ${it.stylesheets.take(8).joinToString()}")
                appendLine("Scripts: ${it.scripts.take(8).joinToString()}")
                appendLine("Responsive Viewport Meta: ${it.responsiveMetaDetected}")
                appendLine("Public APIs: ${it.publicApiReferences.take(10).joinToString()}")
            }
            git?.let {
                appendLine("=== VERIFIED REPOSITORY / ZIP FACTS ===")
                appendLine("Source: ${it.sourceLabel} (branch: ${it.defaultBranch}), Total files: ${it.totalFiles}")
                appendLine("Languages: ${it.languages}")
                appendLine("Dependencies: ${it.dependencies.joinToString()}")
                appendLine("Entry Points: ${it.entryPoints.joinToString()}")
                appendLine("Build Configs: ${it.buildConfigs.joinToString()}")
                appendLine("Static Issues: ${it.detectedIssues.joinToString()}")
            }
            shots?.let {
                appendLine("=== SCREENSHOT VISION ANALYSIS (${it.screenCount} screens) ===")
                appendLine("Relationships: ${it.appRelationshipSummary}")
                it.screens.forEach { s ->
                    appendLine("- ${s.screenName}: ${s.layoutSummary}; Components: ${s.components.joinToString()}")
                }
            }
        }
    }
}

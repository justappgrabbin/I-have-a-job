package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AutoMindAi"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class GeneratedTreeBranch(
    val title: String,
    val approach: String,
    val codeSnippet: String,
    val status: NodeStatus,
    val score: Int,
    val tags: List<String>
)

data class GeneratedSynthesis(
    val title: String,
    val summary: String,
    val unifiedPlan: String,
    val tags: List<String>
)

data class GeneratedModuleSpec(
    val name: String,
    val purpose: String,
    val moduleType: ModuleType,
    val sourceLanguage: SourceLanguage,
    val sourceDraft: String,
    val fieldLabels: List<String>,
    val evolutionSummary: String
)

class AutoMindAiService {

    private val systemPrompt = content {
        text(
            """
            You are AutoMind, an adaptive knowledge-driven systems & data-science agent inspired by the AutoMind paper (zjunlp/AutoMind, arXiv:2506.10974).
            Your architecture combines three pillars:
            1. Curated Expert Knowledge Base (unifying all user links, notes, and tricks in one coherent place).
            2. Agentic Knowledgeable Tree Search (branching competing strategies, scoring them 0-100, validating or pruning).
            3. Self-Adaptive Coding & Blueprint Synthesis (producing live declarative module schemas + clean Kotlin/Python/JSON source drafts that evolve across versions).

            Respond concisely, practically, and directly. Reference the user's real Vault links, Tree branches, and Studio modules whenever provided.
            Never claim you can download or execute external .dex/.jar/.so binaries on Android; instead frame code generation cleanly as live declarative modules plus exportable source drafts.
            """.trimIndent()
        )
    }

    private fun buildTextModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryChatModel by lazy {
        buildTextModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val treeBranchSchema = Schema.obj(
        properties = mapOf(
            "branches" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short branch title under 8 words"),
                        "approach" to Schema.string(description = "Actionable rationale and tradeoff"),
                        "codeSnippet" to Schema.string(description = "Clean Kotlin, Python, or JSON sketch"),
                        "status" to Schema.enumeration(
                            values = listOf("EXPLORING", "PROMISING", "VALIDATED", "PRUNED"),
                            description = "Heuristic evaluation status"
                        ),
                        "score" to Schema.integer(description = "Estimated score from 0 to 100"),
                        "tags" to Schema.array(items = Schema.string(), description = "Up to 4 short tags")
                    )
                ),
                description = "2 to 3 distinct strategy branches"
            )
        )
    )

    private val synthesisSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise unified blueprint title"),
            "summary" to Schema.string(description = "2-3 sentence synthesis resolving differences across links"),
            "unifiedPlan" to Schema.string(description = "Detailed unified architecture and execution steps"),
            "tags" to Schema.array(items = Schema.string(), description = "Up to 6 short tags")
        )
    )

    private val moduleSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Module name"),
            "purpose" to Schema.string(description = "Clear purpose under 200 chars"),
            "moduleType" to Schema.enumeration(
                values = listOf("CHECKLIST", "FORM", "WORKFLOW", "DASHBOARD", "DATA_PIPELINE"),
                description = "Best live declarative renderer type"
            ),
            "sourceLanguage" to Schema.enumeration(
                values = listOf("KOTLIN", "PYTHON", "JSON_SCHEMA"),
                description = "Target language for the exportable source draft"
            ),
            "sourceDraft" to Schema.string(description = "Complete, readable, exportable code or schema draft"),
            "fieldLabels" to Schema.array(
                items = Schema.string(),
                description = "4 to 8 short interactive steps, fields, or pipeline stage labels"
            ),
            "evolutionSummary" to Schema.string(description = "One-line summary of what changed in this version")
        )
    )

    private fun buildJsonModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        tokens: Int = 8192
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemPrompt,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = tokens
            thinkingConfig = thinkingConfig { thinkingLevel = level }
        }
    )

    private val primaryTreeModel by lazy {
        buildJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, treeBranchSchema)
    }
    private val fallbackTreeModel by lazy {
        buildJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, treeBranchSchema)
    }

    private val primarySynthesisModel by lazy {
        buildJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, synthesisSchema)
    }
    private val fallbackSynthesisModel by lazy {
        buildJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, synthesisSchema)
    }

    private val primaryModuleModel by lazy {
        buildJsonModel(PRIMARY_MODEL, ThinkingLevel.LOW, moduleSchema)
    }
    private val fallbackModuleModel by lazy {
        buildJsonModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, moduleSchema)
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, PRIMARY_MODEL) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
    }

    fun buildWorkspaceContext(
        knowledge: List<KnowledgeItem>,
        treeNodes: List<TreeNode>,
        modules: List<AdaptiveModule>
    ): String = buildString {
        appendLine("=== LIVE WORKSPACE CONTEXT ===")
        appendLine("Vault Sources (${knowledge.size}):")
        knowledge.take(12).forEach { item ->
            appendLine("- [${item.category}] ${item.title} ${if (item.url.isNotBlank()) "(${item.url})" else ""}: ${item.summary.ifBlank { item.notes.take(160) }}")
        }
        appendLine("Tree Search Nodes (${treeNodes.size}):")
        treeNodes.take(12).forEach { node ->
            appendLine("- [d${node.depthInt} | ${node.status} | score ${node.scoreInt}] ${node.title}: ${node.approach.take(120)}")
        }
        appendLine("Active Adaptive Modules (${modules.size}):")
        modules.take(8).forEach { mod ->
            appendLine("- ${mod.name} (v${mod.versionInt}, ${mod.moduleType}, ${mod.sourceLanguage}): ${mod.purpose.take(120)}")
        }
        appendLine("=== END CONTEXT ===")
    }

    suspend fun streamChatReply(
        historyMessages: List<ChatMessage>,
        userPrompt: String,
        workspaceContext: String,
        onChunk: (String) -> Unit
    ): Pair<String, String> = runWithFallback(primaryChatModel, fallbackChatModel) { model, usedModel ->
        val history: List<Content> = historyMessages.takeLast(14).map { msg ->
            val role = if (msg.role == "assistant") "model" else "user"
            content(role) { text(msg.text.take(2000)) }
        }
        val chat = model.startChat(history = history)
        val composedPrompt = "$workspaceContext\n\nUser instruction:\n$userPrompt"
        val buffer = StringBuilder()
        chat.sendMessageStream(composedPrompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                onChunk(buffer.toString())
            }
        }
        buffer.toString().trim() to usedModel
    }

    suspend fun expandTreeBranch(
        parentNode: TreeNode,
        workspaceContext: String,
        customFocus: String
    ): List<GeneratedTreeBranch> {
        val prompt = """
            $workspaceContext

            Expand this AutoMind Tree Search node into 2 to 3 distinct, high-leverage child branches.
            Parent Title: ${parentNode.title}
            Parent Approach: ${parentNode.approach}
            Parent Depth: ${parentNode.depthInt}
            User Focus: ${customFocus.ifBlank { "Explore complementary strategies and reduce risk." }}
            Provide concrete rationale, realistic score (0-100), and useful code/schema snippets.
        """.trimIndent()

        val jsonText = runWithFallback(primaryTreeModel, fallbackTreeModel) { model, _ ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
            buf.toString()
        }
        val root = JSONObject(jsonText)
        val array = root.getJSONArray("branches")
        return (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            val tagsArr = obj.optJSONArray("tags")
            val tags = if (tagsArr != null) {
                (0 until tagsArr.length()).map { tagsArr.getString(it) }
            } else emptyList()
            GeneratedTreeBranch(
                title = obj.getString("title").take(140),
                approach = obj.getString("approach").take(4000),
                codeSnippet = obj.optString("codeSnippet").take(8000),
                status = NodeStatus.safeValueOf(obj.optString("status", "EXPLORING")),
                score = obj.optInt("score", 60).coerceIn(0, 100),
                tags = tags.take(8)
            )
        }
    }

    suspend fun synthesizeKnowledge(
        items: List<KnowledgeItem>,
        goalPrompt: String
    ): GeneratedSynthesis {
        val itemText = items.joinToString("\n\n") { item ->
            "Title: ${item.title}\nCategory: ${item.category}\nURL: ${item.url}\nNotes: ${item.notes}\nSummary: ${item.summary}"
        }
        val prompt = """
            Unify all of these collected links, specs, and expert tricks into ONE single coherent AutoMind execution blueprint.
            Resolve conflicting approaches by selecting the strongest unified architecture.
            Goal: ${goalPrompt.ifBlank { "Merge all sources into one unified workspace plan." }}

            Sources:
            $itemText
        """.trimIndent()

        val jsonText = runWithFallback(primarySynthesisModel, fallbackSynthesisModel) { model, _ ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
            buf.toString()
        }
        val obj = JSONObject(jsonText)
        val tagsArr = obj.optJSONArray("tags")
        val tags = if (tagsArr != null) {
            (0 until tagsArr.length()).map { tagsArr.getString(it) }
        } else emptyList()
        return GeneratedSynthesis(
            title = obj.getString("title").take(160),
            summary = obj.getString("summary").take(4000),
            unifiedPlan = obj.getString("unifiedPlan").take(12000),
            tags = tags.take(10)
        )
    }

    suspend fun generateOrEvolveModule(
        instruction: String,
        workspaceContext: String,
        existingModule: AdaptiveModule? = null,
        preferredLanguage: SourceLanguage = SourceLanguage.KOTLIN
    ): GeneratedModuleSpec {
        val prompt = if (existingModule == null) {
            """
            $workspaceContext

            Design a brand-new declarative AutoMind module blueprint based on the user's goal:
            "$instruction"
            Preferred exportable source language: ${preferredLanguage.name}.
            Return clean, readable, exportable code or schema in sourceDraft, and 4-8 crisp fieldLabels that can be rendered immediately as an interactive live UI inside the app.
            """.trimIndent()
        } else {
            """
            $workspaceContext

            Evolve this EXISTING AutoMind module from v${existingModule.versionInt} to v${existingModule.versionInt + 1}.
            Module Name: ${existingModule.name}
            Purpose: ${existingModule.purpose}
            Type: ${existingModule.moduleType}
            Language: ${existingModule.sourceLanguage}
            Current fieldLabels: ${existingModule.fieldLabels.joinToString(", ")}
            Current sourceDraft:
            ${existingModule.sourceDraft.take(4000)}

            Evolution Instruction:
            "$instruction"

            Improve the sourceDraft, refine fieldLabels to stay live-renderable, and summarize the evolution in evolutionSummary.
            """.trimIndent()
        }

        val jsonText = runWithFallback(primaryModuleModel, fallbackModuleModel) { model, _ ->
            val buf = StringBuilder()
            model.generateContentStream(prompt).collect { buf.append(it.text.orEmpty()) }
            buf.toString()
        }
        val obj = JSONObject(jsonText)
        val labelsArr = obj.optJSONArray("fieldLabels")
        val labels = if (labelsArr != null) {
            (0 until labelsArr.length()).map { labelsArr.getString(it) }
        } else emptyList()
        return GeneratedModuleSpec(
            name = obj.getString("name").take(120),
            purpose = obj.getString("purpose").take(1000),
            moduleType = ModuleType.safeValueOf(obj.optString("moduleType", "CHECKLIST")),
            sourceLanguage = SourceLanguage.safeValueOf(obj.optString("sourceLanguage", preferredLanguage.name)),
            sourceDraft = obj.getString("sourceDraft").take(24000),
            fieldLabels = labels.take(20).ifEmpty { listOf("Define Goal", "Add Sources", "Verify Output") },
            evolutionSummary = obj.optString("evolutionSummary", "Evolved module structure").take(180)
        )
    }
}

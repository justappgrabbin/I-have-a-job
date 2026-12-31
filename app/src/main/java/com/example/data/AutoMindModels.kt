package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class NodeStatus(val label: String) {
    EXPLORING("Exploring"),
    PROMISING("Promising"),
    VALIDATED("Validated"),
    PRUNED("Pruned");

    companion object {
        fun safeValueOf(raw: String): NodeStatus =
            entries.firstOrNull { it.name == raw.uppercase() } ?: EXPLORING
    }
}

enum class KnowledgeCategory(val label: String) {
    LINK("Links"),
    TRICK("Tricks"),
    SPEC("Specs"),
    SYNTHESIS("Synthesis");

    companion object {
        fun safeValueOf(raw: String): KnowledgeCategory =
            entries.firstOrNull { it.name == raw.uppercase() } ?: LINK
    }
}

enum class ModuleType(val label: String) {
    CHECKLIST("Checklist"),
    FORM("Intake Form"),
    WORKFLOW("Workflow"),
    DASHBOARD("Dashboard"),
    DATA_PIPELINE("Pipeline");

    companion object {
        fun safeValueOf(raw: String): ModuleType =
            entries.firstOrNull { it.name == raw.uppercase() } ?: CHECKLIST
    }
}

enum class SourceLanguage(val label: String, val extension: String) {
    KOTLIN("Kotlin", "kt"),
    PYTHON("Python", "py"),
    JSON_SCHEMA("JSON Schema", "json");

    companion object {
        fun safeValueOf(raw: String): SourceLanguage =
            entries.firstOrNull { it.name == raw.uppercase() } ?: KOTLIN
    }
}

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val role: String = "user",
    val text: String = "",
    val strategyTag: String = "CHAT",
    val modelName: String = "",
    val linkedIds: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TreeNode(
    @DocumentId val id: String = "",
    val parentId: String = "",
    val title: String = "",
    val approach: String = "",
    val codeSnippet: String = "",
    val status: String = NodeStatus.EXPLORING.name,
    val score: Long = 50L,
    val depth: Long = 0L,
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val nodeStatus: NodeStatus get() = NodeStatus.safeValueOf(status)
    val scoreInt: Int get() = score.toInt().coerceIn(0, 100)
    val depthInt: Int get() = depth.toInt().coerceIn(0, 12)
}

@Keep
@IgnoreExtraProperties
data class KnowledgeItem(
    @DocumentId val id: String = "",
    val title: String = "",
    val url: String = "",
    val category: String = KnowledgeCategory.LINK.name,
    val notes: String = "",
    val summary: String = "",
    val tags: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val itemCategory: KnowledgeCategory get() = KnowledgeCategory.safeValueOf(category)
}

@Keep
@IgnoreExtraProperties
data class AdaptiveModule(
    @DocumentId val id: String = "",
    val name: String = "",
    val purpose: String = "",
    val moduleType: String = ModuleType.CHECKLIST.name,
    val version: Long = 1L,
    val sourceLanguage: String = SourceLanguage.KOTLIN.name,
    val sourceDraft: String = "",
    val fieldLabels: List<String> = emptyList(),
    val completedFields: List<String> = emptyList(),
    val fieldEntries: List<String> = emptyList(),
    val evolutionLog: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedType: ModuleType get() = ModuleType.safeValueOf(moduleType)
    val parsedLanguage: SourceLanguage get() = SourceLanguage.safeValueOf(sourceLanguage)
    val versionInt: Int get() = version.toInt().coerceIn(1, 999)

    fun entryValueFor(label: String): String {
        val prefix = "$label::"
        return fieldEntries.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix).orEmpty()
    }
}

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Thinking(val label: String) : AiTaskState
    data class Streaming(val text: String, val strategyTag: String) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

data class WorkspaceBudget(
    val totalDocs: Int,
    val estimatedBytes: Long,
    val maxBytes: Long = 5L * 1024L * 1024L,
    val messageCount: Int,
    val treeNodeCount: Int,
    val knowledgeCount: Int,
    val moduleCount: Int
) {
    val usedFraction: Float get() = (estimatedBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f)
    val usedKb: String get() = String.format("%.1f KB", estimatedBytes / 1024.0)
}

fun calculateWorkspaceBudget(
    messages: List<ChatMessage>,
    nodes: List<TreeNode>,
    knowledge: List<KnowledgeItem>,
    modules: List<AdaptiveModule>
): WorkspaceBudget {
    val bytes =
        messages.sumOf { (it.text.length + it.strategyTag.length + 64).toLong() } +
            nodes.sumOf { (it.title.length + it.approach.length + it.codeSnippet.length + 96).toLong() } +
            knowledge.sumOf { (it.title.length + it.url.length + it.notes.length + it.summary.length + 96).toLong() } +
            modules.sumOf { (it.name.length + it.purpose.length + it.sourceDraft.length + it.fieldLabels.sumOf { s -> s.length } + it.evolutionLog.sumOf { s -> s.length } + 128).toLong() }
    return WorkspaceBudget(
        totalDocs = messages.size + nodes.size + knowledge.size + modules.size,
        estimatedBytes = bytes,
        messageCount = messages.size,
        treeNodeCount = nodes.size,
        knowledgeCount = knowledge.size,
        moduleCount = modules.size
    )
}

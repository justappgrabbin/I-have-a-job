package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AdaptiveModule
import com.example.data.AiTaskState
import com.example.data.AutoMindAiService
import com.example.data.AutoMindRepository
import com.example.data.ChatMessage
import com.example.data.DataUiState
import com.example.data.KnowledgeCategory
import com.example.data.KnowledgeItem
import com.example.data.ModuleType
import com.example.data.NodeStatus
import com.example.data.SourceLanguage
import com.example.data.TreeNode
import com.example.data.WorkspaceBudget
import com.example.data.calculateWorkspaceBudget
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "AutoMindVM"

class AutoMindViewModel(
    private val repository: AutoMindRepository,
    private val aiService: AutoMindAiService = AutoMindAiService()
) : ViewModel() {

    private fun <T> Flow<List<T>>.asDataUiState(label: String): StateFlow<DataUiState<List<T>>> =
        this
            .map<List<T>, DataUiState<List<T>>> { DataUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.e(TAG, "Stream error observing $label", rootError)
                emit(DataUiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DataUiState.Loading
            )

    val messagesState: StateFlow<DataUiState<List<ChatMessage>>> =
        repository.observeMessages().asDataUiState("messages")

    val treeNodesState: StateFlow<DataUiState<List<TreeNode>>> =
        repository.observeTreeNodes().asDataUiState("tree nodes")

    val knowledgeState: StateFlow<DataUiState<List<KnowledgeItem>>> =
        repository.observeKnowledgeItems().asDataUiState("knowledge items")

    val modulesState: StateFlow<DataUiState<List<AdaptiveModule>>> =
        repository.observeModules().asDataUiState("modules")

    val budgetState: StateFlow<WorkspaceBudget> = combine(
        messagesState,
        treeNodesState,
        knowledgeState,
        modulesState
    ) { msgState, treeState, knState, modState ->
        calculateWorkspaceBudget(
            messages = (msgState as? DataUiState.Success)?.data.orEmpty(),
            nodes = (treeState as? DataUiState.Success)?.data.orEmpty(),
            knowledge = (knState as? DataUiState.Success)?.data.orEmpty(),
            modules = (modState as? DataUiState.Success)?.data.orEmpty()
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = WorkspaceBudget(0, 0L, messageCount = 0, treeNodeCount = 0, knowledgeCount = 0, moduleCount = 0)
    )

    private val _aiState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val aiState: StateFlow<AiTaskState> = _aiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private fun currentMessages(): List<ChatMessage> =
        (messagesState.value as? DataUiState.Success)?.data.orEmpty()

    private fun currentNodes(): List<TreeNode> =
        (treeNodesState.value as? DataUiState.Success)?.data.orEmpty()

    private fun currentKnowledge(): List<KnowledgeItem> =
        (knowledgeState.value as? DataUiState.Success)?.data.orEmpty()

    private fun currentModules(): List<AdaptiveModule> =
        (modulesState.value as? DataUiState.Success)?.data.orEmpty()

    private fun emitEvent(message: String) {
        _events.tryEmit(message)
    }

    fun dismissAiError() {
        if (_aiState.value is AiTaskState.Error) {
            _aiState.value = AiTaskState.Idle
        }
    }

    fun loadAutoMindStarterWorkspace() {
        viewModelScope.launch {
            val existingUrls = currentKnowledge().map { it.url }.toSet()
            var added = 0
            if ("https://github.com/zjunlp/AutoMind" !in existingUrls) {
                repository.addKnowledgeItem(
                    title = "AutoMind GitHub Repository (zjunlp)",
                    url = "https://github.com/zjunlp/AutoMind",
                    category = KnowledgeCategory.LINK,
                    notes = "Official reference repository for AutoMind: adaptive knowledgeable agent for automated data science.",
                    summary = "Core codebase featuring curated expert knowledge retrieval, tree-search planning, and adaptive coding strategies.",
                    tags = listOf("automind", "github", "agent")
                ).onSuccess { added++ }
            }
            if ("https://arxiv.org/html/2506.10974v4" !in existingUrls) {
                repository.addKnowledgeItem(
                    title = "AutoMind Paper (arXiv:2506.10974v4)",
                    url = "https://arxiv.org/html/2506.10974v4",
                    category = KnowledgeCategory.SPEC,
                    notes = "Three core innovations: (1) Curated Expert Knowledge Base, (2) Agentic Knowledgeable Tree Search, (3) Self-Adaptive Coding Strategy.",
                    summary = "Demonstrates higher accuracy and lower token usage than rigid LLM pipelines by dynamically branching and scaling code complexity.",
                    tags = listOf("paper", "tree-search", "architecture")
                ).onSuccess { added++ }
            }
            if (currentNodes().isEmpty()) {
                repository.addTreeNode(
                    parentId = "",
                    title = "Unified Adaptive Workspace",
                    approach = "Consolidate every source link into the Vault, branch competing execution plans in Tree Search, and compile goals into live declarative Studio modules.",
                    codeSnippet = """
                        data class WorkspacePlan(
                          val sources: List<KnowledgeItem>,
                          val branches: List<TreeNode>,
                          val modules: List<AdaptiveModule>
                        )
                    """.trimIndent(),
                    status = NodeStatus.PROMISING,
                    score = 86,
                    depth = 0,
                    tags = listOf("root", "unified-hub")
                ).onSuccess { added++ }
            }
            if (currentModules().isEmpty()) {
                repository.addModule(
                    name = "Multi-Link Convergence Pipeline",
                    purpose = "Collect, classify, synthesize, and track execution across multiple external links in one hub.",
                    moduleType = ModuleType.WORKFLOW,
                    sourceLanguage = SourceLanguage.KOTLIN,
                    sourceDraft = """
                        // Declarative pipeline blueprint exported from AutoMind Studio
                        data class LinkIntake(val title: String, val url: String, val tags: List<String>)
                        enum class Stage { INGEST, CLUSTER, SYNTHESIZE, VALIDATE, EXPORT }
                    """.trimIndent(),
                    fieldLabels = listOf(
                        "Ingest source links into Vault",
                        "Tag conflicting approaches",
                        "Run AI Synthesis blueprint",
                        "Expand winning Tree branch",
                        "Evolve & export module draft"
                    ),
                    evolutionNote = "AutoMind starter pipeline ready to evolve"
                ).onSuccess { added++ }
            }
            if (added > 0) {
                emitEvent("Loaded AutoMind starter links, root node, and workflow.")
            } else {
                emitEvent("AutoMind starter sources are already in your workspace.")
            }
        }
    }

    fun sendAgentMessage(prompt: String, strategyTag: String = "CHAT") {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        if (_aiState.value is AiTaskState.Thinking || _aiState.value is AiTaskState.Streaming) return

        viewModelScope.launch {
            _aiState.value = AiTaskState.Thinking("Grounding workspace context…")
            repository.addMessage(role = "user", text = clean, strategyTag = strategyTag)
                .onFailure { err ->
                    _aiState.value = AiTaskState.Error(err.localizedMessage ?: "Could not save message.")
                    return@launch
                }

            try {
                val context = aiService.buildWorkspaceContext(
                    knowledge = currentKnowledge(),
                    treeNodes = currentNodes(),
                    modules = currentModules()
                )
                val (reply, usedModel) = aiService.streamChatReply(
                    historyMessages = currentMessages().filter { it.role != "system" },
                    userPrompt = clean,
                    workspaceContext = context,
                    onChunk = { partial ->
                        _aiState.value = AiTaskState.Streaming(partial, strategyTag)
                    }
                )
                if (reply.isNotBlank()) {
                    repository.addMessage(
                        role = "assistant",
                        text = reply,
                        strategyTag = strategyTag,
                        modelName = usedModel
                    )
                    _aiState.value = AiTaskState.Idle
                } else {
                    _aiState.value = AiTaskState.Error("Agent returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Agent chat timed out", e)
                _aiState.value = AiTaskState.Error("Response timed out. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent chat failed", e)
                _aiState.value = AiTaskState.Error(e.localizedMessage ?: "Agent call failed.")
            }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            val msgs = currentMessages()
            if (msgs.isEmpty()) return@launch
            repository.clearMessages(msgs)
                .onSuccess { emitEvent("Conversation cleared.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Failed to clear conversation.") }
        }
    }

    fun addRootTreeNode(title: String, approach: String, codeSnippet: String, tagsRaw: String) {
        viewModelScope.launch {
            val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            repository.addTreeNode(
                parentId = "",
                title = title,
                approach = approach,
                codeSnippet = codeSnippet,
                status = NodeStatus.EXPLORING,
                score = 65,
                depth = 0,
                tags = tags
            ).onSuccess {
                emitEvent("Added root node to search tree.")
            }.onFailure {
                emitEvent(it.localizedMessage ?: "Could not add node.")
            }
        }
    }

    fun expandTreeNodeWithAi(parent: TreeNode, focus: String = "") {
        if (_aiState.value is AiTaskState.Thinking || _aiState.value is AiTaskState.Streaming) return
        viewModelScope.launch {
            _aiState.value = AiTaskState.Thinking("Searching branches for “${parent.title}”…")
            try {
                val context = aiService.buildWorkspaceContext(
                    knowledge = currentKnowledge(),
                    treeNodes = currentNodes(),
                    modules = currentModules()
                )
                val branches = aiService.expandTreeBranch(parent, context, focus)
                var saved = 0
                branches.forEach { branch ->
                    repository.addTreeNode(
                        parentId = parent.id,
                        title = branch.title,
                        approach = branch.approach,
                        codeSnippet = branch.codeSnippet,
                        status = branch.status,
                        score = branch.score,
                        depth = (parent.depthInt + 1).coerceAtMost(12),
                        tags = branch.tags
                    ).onSuccess { saved++ }
                }
                _aiState.value = AiTaskState.Idle
                emitEvent("Added $saved child branch(es) under ${parent.title}.")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Tree expansion timed out", e)
                _aiState.value = AiTaskState.Error("Tree expansion timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Tree expansion failed", e)
                _aiState.value = AiTaskState.Error(e.localizedMessage ?: "Tree expansion failed.")
            }
        }
    }

    fun updateTreeNodeStatus(node: TreeNode, status: NodeStatus, score: Int) {
        viewModelScope.launch {
            repository.updateTreeNode(node.id, status, score)
                .onFailure { emitEvent(it.localizedMessage ?: "Update failed.") }
        }
    }

    fun deleteTreeNode(node: TreeNode) {
        viewModelScope.launch {
            repository.deleteTreeNode(node.id)
                .onSuccess { emitEvent("Removed node “${node.title}”.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Delete failed.") }
        }
    }

    fun addKnowledgeItem(
        title: String,
        url: String,
        category: KnowledgeCategory,
        notes: String,
        tagsRaw: String
    ) {
        viewModelScope.launch {
            val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            repository.addKnowledgeItem(
                title = title,
                url = url,
                category = category,
                notes = notes,
                tags = tags
            ).onSuccess {
                emitEvent("Saved to unified Vault.")
            }.onFailure {
                emitEvent(it.localizedMessage ?: "Could not save source.")
            }
        }
    }

    fun batchImportLinks(rawUrlsText: String, sharedNotes: String, tagsRaw: String) {
        viewModelScope.launch {
            val urls = rawUrlsText.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            if (urls.isEmpty()) {
                emitEvent("Paste at least one link or line.")
                return@launch
            }
            val tags = tagsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            var saved = 0
            urls.take(15).forEach { line ->
                val cleanUrl = if (line.startsWith("http://") || line.startsWith("https://")) line else ""
                val hostTitle = if (cleanUrl.isNotEmpty()) {
                    cleanUrl.removePrefix("https://").removePrefix("http://").substringBefore("/").ifBlank { cleanUrl }
                } else line.take(80)
                repository.addKnowledgeItem(
                    title = hostTitle.take(160),
                    url = cleanUrl,
                    category = if (cleanUrl.isNotEmpty()) KnowledgeCategory.LINK else KnowledgeCategory.SPEC,
                    notes = if (cleanUrl.isNotEmpty()) sharedNotes else line,
                    tags = tags
                ).onSuccess { saved++ }
            }
            emitEvent("Unified $saved source(s) into your Vault.")
        }
    }

    fun deleteKnowledgeItem(item: KnowledgeItem) {
        viewModelScope.launch {
            repository.deleteKnowledgeItem(item.id)
                .onSuccess { emitEvent("Deleted “${item.title}”.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Delete failed.") }
        }
    }

    fun synthesizeVaultWithAi(goalPrompt: String = "") {
        val items = currentKnowledge()
        if (items.isEmpty()) {
            emitEvent("Add at least one link or note to synthesize.")
            return
        }
        if (_aiState.value is AiTaskState.Thinking || _aiState.value is AiTaskState.Streaming) return
        viewModelScope.launch {
            _aiState.value = AiTaskState.Thinking("Synthesizing ${items.size} Vault source(s)…")
            try {
                val synthesis = aiService.synthesizeKnowledge(items.take(15), goalPrompt)
                repository.addKnowledgeItem(
                    title = synthesis.title,
                    url = "",
                    category = KnowledgeCategory.SYNTHESIS,
                    notes = synthesis.unifiedPlan,
                    summary = synthesis.summary,
                    tags = synthesis.tags
                ).onSuccess {
                    emitEvent("Unified blueprint saved to Vault.")
                }
                _aiState.value = AiTaskState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Synthesis timed out", e)
                _aiState.value = AiTaskState.Error("Synthesis timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Synthesis failed", e)
                _aiState.value = AiTaskState.Error(e.localizedMessage ?: "Synthesis failed.")
            }
        }
    }

    fun generateModuleWithAi(instruction: String, preferredLanguage: SourceLanguage) {
        if (instruction.isBlank()) return
        if (_aiState.value is AiTaskState.Thinking || _aiState.value is AiTaskState.Streaming) return
        viewModelScope.launch {
            _aiState.value = AiTaskState.Thinking("Synthesizing live declarative module…")
            try {
                val context = aiService.buildWorkspaceContext(
                    knowledge = currentKnowledge(),
                    treeNodes = currentNodes(),
                    modules = currentModules()
                )
                val spec = aiService.generateOrEvolveModule(
                    instruction = instruction,
                    workspaceContext = context,
                    existingModule = null,
                    preferredLanguage = preferredLanguage
                )
                repository.addModule(
                    name = spec.name,
                    purpose = spec.purpose,
                    moduleType = spec.moduleType,
                    sourceLanguage = spec.sourceLanguage,
                    sourceDraft = spec.sourceDraft,
                    fieldLabels = spec.fieldLabels,
                    evolutionNote = spec.evolutionSummary
                ).onSuccess {
                    emitEvent("Created module “${spec.name}” v1.")
                }
                _aiState.value = AiTaskState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Module generation timed out", e)
                _aiState.value = AiTaskState.Error("Module generation timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Module generation failed", e)
                _aiState.value = AiTaskState.Error(e.localizedMessage ?: "Module generation failed.")
            }
        }
    }

    fun evolveModuleWithAi(module: AdaptiveModule, instruction: String) {
        if (instruction.isBlank()) return
        if (_aiState.value is AiTaskState.Thinking || _aiState.value is AiTaskState.Streaming) return
        viewModelScope.launch {
            _aiState.value = AiTaskState.Thinking("Evolving “${module.name}” to v${module.versionInt + 1}…")
            try {
                val context = aiService.buildWorkspaceContext(
                    knowledge = currentKnowledge(),
                    treeNodes = currentNodes(),
                    modules = currentModules()
                )
                val spec = aiService.generateOrEvolveModule(
                    instruction = instruction,
                    workspaceContext = context,
                    existingModule = module,
                    preferredLanguage = module.parsedLanguage
                )
                repository.evolveModule(
                    moduleId = module.id,
                    newVersion = module.versionInt + 1,
                    name = spec.name,
                    purpose = spec.purpose,
                    moduleType = spec.moduleType,
                    sourceLanguage = spec.sourceLanguage,
                    sourceDraft = spec.sourceDraft,
                    fieldLabels = spec.fieldLabels,
                    previousLog = module.evolutionLog,
                    evolutionSummary = spec.evolutionSummary
                ).onSuccess {
                    emitEvent("Evolved “${spec.name}” to v${module.versionInt + 1}.")
                }
                _aiState.value = AiTaskState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Module evolution timed out", e)
                _aiState.value = AiTaskState.Error("Evolution timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Module evolution failed", e)
                _aiState.value = AiTaskState.Error(e.localizedMessage ?: "Module evolution failed.")
            }
        }
    }

    fun toggleModuleFieldCompletion(module: AdaptiveModule, label: String) {
        viewModelScope.launch {
            val updated = if (label in module.completedFields) {
                module.completedFields - label
            } else {
                module.completedFields + label
            }
            repository.updateModuleState(module.id, updated, module.fieldEntries)
                .onFailure { emitEvent(it.localizedMessage ?: "Could not update module state.") }
        }
    }

    fun saveModuleFieldEntry(module: AdaptiveModule, label: String, value: String) {
        viewModelScope.launch {
            val prefix = "$label::"
            val cleaned = module.fieldEntries.filterNot { it.startsWith(prefix) }
            val updated = if (value.isBlank()) cleaned else cleaned + "$prefix${value.trim().take(180)}"
            repository.updateModuleState(module.id, module.completedFields, updated)
                .onSuccess { emitEvent("Saved “$label”.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Could not save field.") }
        }
    }

    fun deleteModule(module: AdaptiveModule) {
        viewModelScope.launch {
            repository.deleteModule(module.id)
                .onSuccess { emitEvent("Deleted “${module.name}”.") }
                .onFailure { emitEvent(it.localizedMessage ?: "Delete failed.") }
        }
    }
}

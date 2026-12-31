package com.example.data

import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AutoMindRepository(
    private val db: FirebaseFirestore
) {
    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Please sign in with Google to access your workspace.")

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    private inline fun <reified T> observeSubcollection(
        collectionName: String,
        orderField: String = "createdAt",
        direction: Query.Direction = Query.Direction.ASCENDING
    ): Flow<List<T>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/$collectionName"
        emitAll(
            userRoot(uid).collection(collectionName)
                .orderBy(orderField, direction)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        T::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(): Flow<List<ChatMessage>> =
        observeSubcollection("messages", "createdAt", Query.Direction.ASCENDING)

    fun observeTreeNodes(): Flow<List<TreeNode>> =
        observeSubcollection("treeNodes", "createdAt", Query.Direction.ASCENDING)

    fun observeKnowledgeItems(): Flow<List<KnowledgeItem>> =
        observeSubcollection("knowledgeItems", "updatedAt", Query.Direction.DESCENDING)

    fun observeModules(): Flow<List<AdaptiveModule>> =
        observeSubcollection("modules", "updatedAt", Query.Direction.DESCENDING)

    suspend fun addMessage(
        role: String,
        text: String,
        strategyTag: String = "CHAT",
        modelName: String = "",
        linkedIds: List<String> = emptyList()
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/messages"
        return try {
            val uid = requireUserId()
            val safeText = text.trim().take(16000)
            require(safeText.isNotEmpty()) { "Message text cannot be empty." }
            val safeRole = if (role in listOf("user", "assistant", "system")) role else "user"
            val docRef = userRoot(uid).collection("messages").document()
            docPath = docRef.path
            val payload = mapOf(
                "role" to safeRole,
                "text" to safeText,
                "strategyTag" to strategyTag.take(80),
                "modelName" to modelName.take(80),
                "linkedIds" to linkedIds.take(12),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearMessages(messages: List<ChatMessage>): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/messages"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            messages.filter { it.id.isNotBlank() }.forEach { msg ->
                val ref = userRoot(uid).collection("messages").document(msg.id)
                docPath = ref.path
                batch.delete(ref)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addTreeNode(
        parentId: String,
        title: String,
        approach: String,
        codeSnippet: String,
        status: NodeStatus,
        score: Int,
        depth: Int,
        tags: List<String> = emptyList()
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/treeNodes"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().take(140)
            require(safeTitle.isNotEmpty()) { "Node title cannot be empty." }
            val docRef = userRoot(uid).collection("treeNodes").document()
            docPath = docRef.path
            val payload = mapOf(
                "parentId" to parentId.trim().take(128),
                "title" to safeTitle,
                "approach" to approach.trim().take(4000),
                "codeSnippet" to codeSnippet.trim().take(8000),
                "status" to status.name,
                "score" to score.coerceIn(0, 100),
                "depth" to depth.coerceIn(0, 12),
                "tags" to tags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(8),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateTreeNode(
        nodeId: String,
        status: NodeStatus,
        score: Int,
        title: String? = null,
        approach: String? = null,
        codeSnippet: String? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/treeNodes/$nodeId"
        return try {
            val uid = requireUserId()
            require(nodeId.isNotBlank()) { "Node ID is required." }
            val docRef = userRoot(uid).collection("treeNodes").document(nodeId)
            docPath = docRef.path
            val updates = buildMap<String, Any> {
                put("status", status.name)
                put("score", score.coerceIn(0, 100))
                if (title != null && title.isNotBlank()) put("title", title.trim().take(140))
                if (approach != null) put("approach", approach.trim().take(4000))
                if (codeSnippet != null) put("codeSnippet", codeSnippet.trim().take(8000))
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTreeNode(nodeId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/treeNodes/$nodeId"
        return try {
            val uid = requireUserId()
            require(nodeId.isNotBlank()) { "Node ID is required." }
            val docRef = userRoot(uid).collection("treeNodes").document(nodeId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addKnowledgeItem(
        title: String,
        url: String,
        category: KnowledgeCategory,
        notes: String,
        summary: String = "",
        tags: List<String> = emptyList()
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/knowledgeItems"
        return try {
            val uid = requireUserId()
            val safeTitle = title.trim().take(160)
            require(safeTitle.isNotEmpty()) { "Source title cannot be empty." }
            val docRef = userRoot(uid).collection("knowledgeItems").document()
            docPath = docRef.path
            val payload = mapOf(
                "title" to safeTitle,
                "url" to url.trim().take(1000),
                "category" to category.name,
                "notes" to notes.trim().take(12000),
                "summary" to summary.trim().take(4000),
                "tags" to tags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(10),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateKnowledgeItem(
        itemId: String,
        title: String,
        url: String,
        category: KnowledgeCategory,
        notes: String,
        summary: String,
        tags: List<String>
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/knowledgeItems/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank()) { "Item ID is required." }
            val docRef = userRoot(uid).collection("knowledgeItems").document(itemId)
            docPath = docRef.path
            val updates = mapOf(
                "title" to title.trim().take(160).ifEmpty { "Untitled Source" },
                "url" to url.trim().take(1000),
                "category" to category.name,
                "notes" to notes.trim().take(12000),
                "summary" to summary.trim().take(4000),
                "tags" to tags.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(10),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteKnowledgeItem(itemId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/knowledgeItems/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank()) { "Item ID is required." }
            val docRef = userRoot(uid).collection("knowledgeItems").document(itemId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addModule(
        name: String,
        purpose: String,
        moduleType: ModuleType,
        sourceLanguage: SourceLanguage,
        sourceDraft: String,
        fieldLabels: List<String>,
        evolutionNote: String = "Initial declarative blueprint created"
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/modules"
        return try {
            val uid = requireUserId()
            val safeName = name.trim().take(120)
            require(safeName.isNotEmpty()) { "Module name cannot be empty." }
            val docRef = userRoot(uid).collection("modules").document()
            docPath = docRef.path
            val payload = mapOf(
                "name" to safeName,
                "purpose" to purpose.trim().take(1000),
                "moduleType" to moduleType.name,
                "version" to 1,
                "sourceLanguage" to sourceLanguage.name,
                "sourceDraft" to sourceDraft.trim().take(24000),
                "fieldLabels" to fieldLabels.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(20),
                "completedFields" to emptyList<String>(),
                "fieldEntries" to emptyList<String>(),
                "evolutionLog" to listOf("v1: ${evolutionNote.take(180)}"),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun evolveModule(
        moduleId: String,
        newVersion: Int,
        name: String,
        purpose: String,
        moduleType: ModuleType,
        sourceLanguage: SourceLanguage,
        sourceDraft: String,
        fieldLabels: List<String>,
        previousLog: List<String>,
        evolutionSummary: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/modules/$moduleId"
        return try {
            val uid = requireUserId()
            require(moduleId.isNotBlank()) { "Module ID is required." }
            val docRef = userRoot(uid).collection("modules").document(moduleId)
            docPath = docRef.path
            val updatedLog = (previousLog + "v$newVersion: ${evolutionSummary.take(180)}").takeLast(20)
            val updates = mapOf(
                "name" to name.trim().take(120).ifEmpty { "Adaptive Module" },
                "purpose" to purpose.trim().take(1000),
                "moduleType" to moduleType.name,
                "version" to newVersion.coerceIn(1, 999),
                "sourceLanguage" to sourceLanguage.name,
                "sourceDraft" to sourceDraft.trim().take(24000),
                "fieldLabels" to fieldLabels.map { it.trim().take(80) }.filter { it.isNotEmpty() }.take(20),
                "evolutionLog" to updatedLog,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateModuleState(
        moduleId: String,
        completedFields: List<String>,
        fieldEntries: List<String>
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/modules/$moduleId"
        return try {
            val uid = requireUserId()
            require(moduleId.isNotBlank()) { "Module ID is required." }
            val docRef = userRoot(uid).collection("modules").document(moduleId)
            docPath = docRef.path
            val updates = mapOf(
                "completedFields" to completedFields.take(20),
                "fieldEntries" to fieldEntries.take(25),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteModule(moduleId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/modules/$moduleId"
        return try {
            val uid = requireUserId()
            require(moduleId.isNotBlank()) { "Module ID is required." }
            val docRef = userRoot(uid).collection("modules").document(moduleId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}

package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AiTaskState
import com.example.data.DataUiState
import com.example.data.NodeStatus
import com.example.data.TreeNode
import com.example.ui.theme.StatusExploring
import com.example.ui.theme.StatusPromising
import com.example.ui.theme.StatusPruned
import com.example.ui.theme.StatusValidated

private data class FlattenedNode(val node: TreeNode, val visualDepth: Int)

private fun flattenTree(nodes: List<TreeNode>): List<FlattenedNode> {
    val ids = nodes.map { it.id }.toSet()
    val byParent = nodes.groupBy { if (it.parentId in ids) it.parentId else "" }
    val result = mutableListOf<FlattenedNode>()
    val visited = mutableSetOf<String>()
    fun dfs(parentId: String, depth: Int) {
        val children = byParent[parentId].orEmpty().sortedByDescending { it.scoreInt }
        for (child in children) {
            if (child.id in visited) continue
            visited.add(child.id)
            result.add(FlattenedNode(child, depth.coerceAtMost(4)))
            dfs(child.id, depth + 1)
        }
    }
    dfs("", 0)
    return result
}

private fun statusColor(status: NodeStatus): Color = when (status) {
    NodeStatus.EXPLORING -> StatusExploring
    NodeStatus.PROMISING -> StatusPromising
    NodeStatus.VALIDATED -> StatusValidated
    NodeStatus.PRUNED -> StatusPruned
}

@Composable
fun TreeScreen(
    treeNodesState: DataUiState<List<TreeNode>>,
    aiState: AiTaskState,
    onAddRootNode: (String, String, String, String) -> Unit,
    onExpandWithAi: (TreeNode, String) -> Unit,
    onUpdateStatusScore: (TreeNode, NodeStatus, Int) -> Unit,
    onDeleteNode: (TreeNode) -> Unit,
    onLoadStarter: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var expandTarget by remember { mutableStateOf<TreeNode?>(null) }
    var editTarget by remember { mutableStateOf<TreeNode?>(null) }

    val isBusy = aiState is AiTaskState.Thinking || aiState is AiTaskState.Streaming

    Box(modifier = modifier.fillMaxSize()) {
        when (treeNodesState) {
            is DataUiState.Loading -> {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
            is DataUiState.Error -> {
                Text(
                    text = treeNodesState.message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                )
            }
            is DataUiState.Success -> {
                val ordered = remember(treeNodesState.data) { flattenTree(treeNodesState.data) }
                Column(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = aiState is AiTaskState.Thinking) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = (aiState as? AiTaskState.Thinking)?.label.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    if (ordered.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(22.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AccountTree,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(44.dp)
                                    )
                                    Text(
                                        text = "Knowledgeable Tree Search",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Start with one root objective, then let AutoMind branch competing strategies, score tradeoffs, and keep only winning paths.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = onLoadStarter,
                                        modifier = Modifier.testTag("tree_load_starter_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.RocketLaunch,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Load AutoMind Starter")
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(ordered, key = { it.node.id.ifBlank { it.node.title } }) { entry ->
                                TreeNodeCard(
                                    node = entry.node,
                                    visualDepth = entry.visualDepth,
                                    isBusy = isBusy,
                                    onExpandClick = { expandTarget = entry.node },
                                    onEditClick = { editTarget = entry.node },
                                    onDeleteClick = { onDeleteNode(entry.node) }
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
            text = { Text("Root Goal") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_root_node_fab")
        )
    }

    if (showAddDialog) {
        AddTreeNodeDialog(
            onDismiss = { showAddDialog = false },
            onCreate = { title, approach, snippet, tags ->
                onAddRootNode(title, approach, snippet, tags)
                showAddDialog = false
            }
        )
    }

    expandTarget?.let { target ->
        ExpandNodeDialog(
            node = target,
            onDismiss = { expandTarget = null },
            onExpand = { focus ->
                onExpandWithAi(target, focus)
                expandTarget = null
            }
        )
    }

    editTarget?.let { target ->
        EditNodeStatusDialog(
            node = target,
            onDismiss = { editTarget = null },
            onSave = { status, score ->
                onUpdateStatusScore(target, status, score)
                editTarget = null
            }
        )
    }
}

@Composable
private fun TreeNodeCard(
    node: TreeNode,
    visualDepth: Int,
    isBusy: Boolean,
    onExpandClick: () -> Unit,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(visualDepth == 0) }
    val accent = statusColor(node.nodeStatus)

    Row(modifier = Modifier.fillMaxWidth()) {
        if (visualDepth > 0) {
            Box(
                modifier = Modifier
                    .width((visualDepth * 14).dp)
                    .padding(end = 6.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(52.dp)
                        .background(accent.copy(alpha = 0.55f))
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (node.nodeStatus == NodeStatus.VALIDATED) accent.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.weight(1f)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = accent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        onClick = onEditClick
                    ) {
                        Text(
                            text = "d${node.depthInt} · ${node.nodeStatus.label}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${node.scoreInt}/100",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.testTag("tree_toggle_${node.id}")
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "Collapse details" else "Expand details",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Text(
                    text = node.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                LinearProgressIndicator(
                    progress = { node.scoreInt / 100f },
                    color = accent,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                )

                AnimatedVisibility(visible = expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (node.approach.isNotBlank()) {
                            Text(
                                text = node.approach,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (node.codeSnippet.isNotBlank()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = node.codeSnippet,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = onExpandClick,
                                    enabled = !isBusy,
                                    modifier = Modifier.testTag("tree_expand_ai_${node.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("AI Expand")
                                }
                                TextButton(onClick = onEditClick) {
                                    Text("Score")
                                }
                            }
                            IconButton(
                                onClick = onDeleteClick,
                                modifier = Modifier.testTag("tree_delete_${node.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete node",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddTreeNodeDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var approach by remember { mutableStateOf("") }
    var snippet by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Root Objective") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Objective Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = approach,
                    onValueChange = { approach = it },
                    label = { Text("Initial Plan / Hypothesis") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = snippet,
                    onValueChange = { snippet = it },
                    label = { Text("Optional Code / Schema Sketch") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tags,
                    onValueChange = { tags = it },
                    label = { Text("Tags (comma-separated)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(title, approach, snippet, tags) },
                enabled = title.isNotBlank()
            ) {
                Text("Add Root")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun ExpandNodeDialog(
    node: TreeNode,
    onDismiss: () -> Unit,
    onExpand: (String) -> Unit
) {
    var focus by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI Branch Expansion") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Generate 2–3 competing child branches under “${node.title}” grounded in your Vault links.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = focus,
                    onValueChange = { focus = it },
                    label = { Text("Optional focus or constraint") },
                    placeholder = { Text("e.g. lowest latency, single unified pipeline") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onExpand(focus) }) {
                Text("Expand")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EditNodeStatusDialog(
    node: TreeNode,
    onDismiss: () -> Unit,
    onSave: (NodeStatus, Int) -> Unit
) {
    var status by remember { mutableStateOf(node.nodeStatus) }
    var score by remember { mutableFloatStateOf(node.scoreInt.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Evaluate Node") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NodeStatus.entries.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowItems.forEach { candidate ->
                                FilterChip(
                                    selected = status == candidate,
                                    onClick = { status = candidate },
                                    label = { Text(candidate.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = statusColor(candidate).copy(alpha = 0.22f),
                                        selectedLabelColor = statusColor(candidate)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "Heuristic Score: ${score.toInt()}/100",
                    style = MaterialTheme.typography.labelMedium
                )
                Slider(
                    value = score,
                    onValueChange = { score = it },
                    valueRange = 0f..100f
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSave(status, score.toInt()) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

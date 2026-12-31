package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AutoMindRepository
import com.example.firebase.configureAppCheck
import com.example.ui.AutoMindViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.AgentScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.TreeScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.AutoMindTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private data class NavTab(
    val index: Int,
    val labelRes: Int,
    val iconOutlined: ImageVector,
    val iconFilled: ImageVector,
    val testTag: String
)

private val AutoMindTabs = listOf(
    NavTab(0, R.string.nav_agent, Icons.Outlined.AutoAwesome, Icons.Filled.AutoAwesome, "tab_agent"),
    NavTab(1, R.string.nav_tree, Icons.Outlined.AccountTree, Icons.Filled.AccountTree, "tab_tree"),
    NavTab(2, R.string.nav_vault, Icons.Outlined.Hub, Icons.Filled.Hub, "tab_vault"),
    NavTab(3, R.string.nav_studio, Icons.Outlined.ViewModule, Icons.Filled.ViewModule, "tab_studio")
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must execute BEFORE setContent, ViewModels, or any Firebase operation.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        setContent {
            AutoMindTheme(darkTheme = true) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AutoMindWorkspaceShell(
                userId = user.uid,
                userEmail = user.email.orEmpty()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoMindWorkspaceShell(
    userId: String,
    userEmail: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: AutoMindViewModel = viewModel(
        key = userId,
        factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance(
                    context.applicationContext.getString(R.string.firestore_database_id)
                )
                AutoMindViewModel(AutoMindRepository(db))
            }
        }
    )

    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val treeState by viewModel.treeNodesState.collectAsStateWithLifecycle()
    val knowledgeState by viewModel.knowledgeState.collectAsStateWithLifecycle()
    val modulesState by viewModel.modulesState.collectAsStateWithLifecycle()
    val budget by viewModel.budgetState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when (selectedTab) {
                                    0 -> "Adaptive Control Loop"
                                    1 -> "Knowledgeable Tree Search"
                                    2 -> "Unified Link & Trick Vault"
                                    else -> "Declarative Module Studio"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { signOutUser(credentialManager, scope) },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = if (userEmail.isNotBlank()) "Sign out $userEmail" else stringResource(R.string.sign_out),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        tonalElevation = 0.dp
                    ) {
                        AutoMindTabs.forEach { tab ->
                            val isSelected = selectedTab == tab.index
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { selectedTab = tab.index },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) tab.iconFilled else tab.iconOutlined,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.weight(1f))
                        AutoMindTabs.forEach { tab ->
                            val isSelected = selectedTab == tab.index
                            NavigationRailItem(
                                selected = isSelected,
                                onClick = { selectedTab = tab.index },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) tab.iconFilled else tab.iconOutlined,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        0 -> AgentScreen(
                            messagesState = messagesState,
                            aiState = aiState,
                            budget = budget,
                            onSendPrompt = viewModel::sendAgentMessage,
                            onLoadStarter = viewModel::loadAutoMindStarterWorkspace,
                            onQuickSynthesize = { viewModel.synthesizeVaultWithAi() },
                            onClearChat = viewModel::clearChatHistory,
                            onDismissError = viewModel::dismissAiError,
                            onNavigateTab = { selectedTab = it }
                        )
                        1 -> TreeScreen(
                            treeNodesState = treeState,
                            aiState = aiState,
                            onAddRootNode = viewModel::addRootTreeNode,
                            onExpandWithAi = viewModel::expandTreeNodeWithAi,
                            onUpdateStatusScore = viewModel::updateTreeNodeStatus,
                            onDeleteNode = viewModel::deleteTreeNode,
                            onLoadStarter = viewModel::loadAutoMindStarterWorkspace
                        )
                        2 -> VaultScreen(
                            knowledgeState = knowledgeState,
                            aiState = aiState,
                            onAddSource = viewModel::addKnowledgeItem,
                            onBatchImport = viewModel::batchImportLinks,
                            onSynthesizeAll = viewModel::synthesizeVaultWithAi,
                            onDeleteItem = viewModel::deleteKnowledgeItem,
                            onLoadStarter = viewModel::loadAutoMindStarterWorkspace
                        )
                        3 -> StudioScreen(
                            modulesState = modulesState,
                            budget = budget,
                            aiState = aiState,
                            onGenerateModule = viewModel::generateModuleWithAi,
                            onEvolveModule = viewModel::evolveModuleWithAi,
                            onToggleField = viewModel::toggleModuleFieldCompletion,
                            onSaveEntry = viewModel::saveModuleFieldEntry,
                            onDeleteModule = viewModel::deleteModule,
                            onLoadStarter = viewModel::loadAutoMindStarterWorkspace
                        )
                    }
                }
            }
        }
    }
}

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ai.RexAiEngine
import com.example.data.firebase.RexFirestoreRepository
import com.example.data.firebase.signOutUser
import com.example.data.parsers.ApkAnalyzerEngine
import com.example.data.parsers.GitHubAndZipAnalyzer
import com.example.data.parsers.WebsiteAnalyzer
import com.example.data.prefs.SettingsStore
import com.example.security.configureAppCheck
import com.example.security.isFirebaseInitialized
import com.example.ui.components.RexGlassCard
import com.example.ui.components.StatusAndErrorBanner
import com.example.ui.screens.AdminAndSettingsScreen
import com.example.ui.screens.AnalyzerWorkspaceScreen
import com.example.ui.screens.ArchitectChatScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CodeWorkspaceScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.theme.RexAiTheme
import com.example.ui.theme.RexElectricBlue
import com.example.viewmodel.RexMainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class RexDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD("Command", Icons.Filled.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    ANALYZER("Analyzer", Icons.Filled.Science, Icons.Outlined.Science, "nav_analyzer"),
    WORKSPACE("Studio", Icons.Filled.Code, Icons.Outlined.Code, "nav_workspace"),
    CHAT("AI Chat", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_chat"),
    ADMIN("Settings", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings, "nav_admin")
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val settingsStore = remember(context) { SettingsStore(context.applicationContext) }
            val settings by settingsStore.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.prefs.RexLocalSettings()
            )

            RexAiTheme(darkTheme = settings.darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RexRootNavigation(settingsStore = settingsStore)
                }
            }
        }
    }
}

@Composable
private fun RexRootNavigation(settingsStore: SettingsStore) {
    val context = LocalContext.current
    val firebaseReady = remember(context) { isFirebaseInitialized(context) }

    if (!firebaseReady) {
        var localStudioOpen by rememberSaveable { mutableStateOf(true) }
        if (!localStudioOpen) {
            AuthScreen(
                firebaseConfigured = false,
                onOpenLocalWorkspace = { localStudioOpen = true },
                onAuthSuccess = {}
            )
        } else {
            key("local_workspace") {
                AuthenticatedRexShell(
                    firebaseUser = null,
                    settingsStore = settingsStore,
                    onExitLocalMode = { localStudioOpen = false }
                )
            }
        }
        return
    }

    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(
            firebaseConfigured = true,
            onSavePreferredName = { name -> settingsStore.setPendingDisplayName(name) },
            onAuthSuccess = {}
        )
    } else {
        key(user.uid) {
            AuthenticatedRexShell(
                firebaseUser = user,
                settingsStore = settingsStore
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedRexShell(
    firebaseUser: FirebaseUser?,
    settingsStore: SettingsStore,
    onExitLocalMode: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val sessionKey = firebaseUser?.uid ?: "local_workspace"

    val viewModel: RexMainViewModel = viewModel(
        key = sessionKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                RexMainViewModel(
                    repository = RexFirestoreRepository(app),
                    aiEngine = RexAiEngine(app),
                    apkAnalyzer = ApkAnalyzerEngine(app),
                    websiteAnalyzer = WebsiteAnalyzer(),
                    gitHubAnalyzer = GitHubAndZipAnalyzer(app),
                    settingsStore = settingsStore,
                    currentUserId = sessionKey,
                    currentUserEmail = firebaseUser?.email.orEmpty(),
                    isFirebaseAvailable = { isFirebaseInitialized(app) }
                )
            }
        }
    )

    LaunchedEffect(firebaseUser?.uid) {
        if (firebaseUser != null) {
            viewModel.syncSignedInUser(firebaseUser)
        }
    }

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val platformSettings by viewModel.platformSettings.collectAsStateWithLifecycle()
    val adminUsersState by viewModel.adminUsersState.collectAsStateWithLifecycle()
    val adminProjectsState by viewModel.adminProjectsState.collectAsStateWithLifecycle()
    val adminJobsState by viewModel.adminJobsState.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(RexDestination.DASHBOARD) }

    // Support predictive / back button returning to Dashboard from secondary destinations
    BackHandler(enabled = currentDestination != RexDestination.DASHBOARD) {
        currentDestination = RexDestination.DASHBOARD
    }

    if (userProfile?.status?.equals("blocked", ignoreCase = true) == true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            RexGlassCard(highlightAccent = true, modifier = Modifier.widthIn(max = 480.dp)) {
                Text("Account Suspended", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your REX AI account access has been restricted by an administrator.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { signOutUser(credentialManager, scope) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Sign Out")
                }
            }
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "REX AI",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = RexElectricBlue
                            )
                            Text(
                                text = "  //  ${currentDestination.label}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        RexDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag(dest.testTag)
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
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        RexDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentDestination = dest },
                                icon = {
                                    Icon(
                                        if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .widthIn(max = 960.dp)
                ) {
                    StatusAndErrorBanner(
                        isBusy = workspace.isBusy,
                        progressLabel = workspace.progressLabel,
                        progressPercent = workspace.progressPercent,
                        errorMessage = workspace.errorMessage,
                        statusMessage = workspace.statusMessage,
                        onDismiss = { viewModel.clearBannerMessages() }
                    )

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (currentDestination) {
                            RexDestination.DASHBOARD -> DashboardScreen(
                                userProfile = userProfile,
                                settings = settings,
                                projectsState = projectsState,
                                onSelectInputType = { type ->
                                    viewModel.startNewWorkspace(type)
                                    currentDestination = RexDestination.ANALYZER
                                },
                                onOpenChat = { currentDestination = RexDestination.CHAT },
                                onOpenProject = { project ->
                                    viewModel.openExistingProject(project)
                                    currentDestination = RexDestination.WORKSPACE
                                },
                                onDeleteProject = { viewModel.deleteProject(it) }
                            )

                            RexDestination.ANALYZER -> AnalyzerWorkspaceScreen(
                                workspace = workspace,
                                onSelectInputType = { viewModel.startNewWorkspace(it) },
                                onAnalyzeCombinedApkAndScreenshots = { apkUri, apkUrl, shotUris, notes ->
                                    viewModel.analyzeCombinedApkAndScreenshots(apkUri, apkUrl, shotUris, notes)
                                },
                                onAnalyzeApkUri = { viewModel.analyzeApkUri(it) },
                                onAnalyzeApkUrl = { viewModel.analyzeApkUrl(it) },
                                onAnalyzeScreenshots = { uris, notes -> viewModel.analyzeScreenshots(uris, notes) },
                                onAnalyzeWebsiteUrl = { viewModel.analyzeWebsiteUrl(it) },
                                onAnalyzeRawHtml = { title, html -> viewModel.analyzeRawHtmlSource(title, html) },
                                onAnalyzeGitHubUrl = { url, token -> viewModel.analyzeGitHubUrl(url, token) },
                                onAnalyzeZipUri = { uri, label -> viewModel.analyzeZipArchive(uri, label) },
                                onToggleRecommendation = { viewModel.toggleRecommendationSelection(it) },
                                onApplySelectedRecommendations = { viewModel.applySelectedRecommendations() },
                                onApplyCustomModification = { viewModel.applyCustomModification(it) },
                                onOpenCodeWorkspace = { currentDestination = RexDestination.WORKSPACE }
                            )

                            RexDestination.WORKSPACE -> CodeWorkspaceScreen(
                                workspace = workspace,
                                onSelectFile = { viewModel.selectFile(it) },
                                onUpdateSearch = { viewModel.updateFileSearch(it) },
                                onSaveManualEdit = { path, content -> viewModel.saveManualFileEdit(path, content) },
                                onSwitchVersion = { viewModel.switchVersion(it) },
                                onExportZip = { uri -> viewModel.exportProjectZip(context, uri) }
                            )

                            RexDestination.CHAT -> ArchitectChatScreen(
                                workspace = workspace,
                                isCloudChatReady = viewModel.firebaseConnected ||
                                    (settings.aiEngineMode == com.example.data.prefs.AiEngineMode.CUSTOM_ENDPOINT && settings.customEndpointUrl.isNotBlank()),
                                onSendMessage = { text, deep, grounded ->
                                    viewModel.sendChatMessage(text, deep, grounded)
                                }
                            )

                            RexDestination.ADMIN -> AdminAndSettingsScreen(
                                userProfile = userProfile,
                                userEmail = firebaseUser?.email ?: "Local Studio (On-Device Mode)",
                                isAdmin = viewModel.isOwnerOrAdmin,
                                firebaseConnected = viewModel.firebaseConnected,
                                settings = settings,
                                platformSettings = platformSettings,
                                adminUsersState = adminUsersState,
                                adminProjectsState = adminProjectsState,
                                adminJobsState = adminJobsState,
                                onToggleDarkTheme = { viewModel.setDarkTheme(it) },
                                onSelectAiMode = { viewModel.setAiEngineMode(it) },
                                onSaveServerSettings = { url, model, key, backend ->
                                    viewModel.saveServerSettings(url, model, key, backend)
                                },
                                onToggleUserBlocked = { uid, blocked ->
                                    viewModel.toggleUserBlocked(uid, blocked)
                                },
                                onSavePlatformSettings = { defModel, maxMb, customEn, maint ->
                                    viewModel.savePlatformSettings(defModel, maxMb, customEn, maint)
                                },
                                onSignOut = {
                                    if (firebaseUser != null) {
                                        signOutUser(credentialManager, scope)
                                    } else {
                                        onExitLocalMode()
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

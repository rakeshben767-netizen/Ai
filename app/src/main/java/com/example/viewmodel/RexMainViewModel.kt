package com.example.viewmodel

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.RexAiEngine
import com.example.data.firebase.RexFirestoreRepository
import com.example.data.parsers.ApkAnalyzerEngine
import com.example.data.parsers.DiffAndZipExporter
import com.example.data.parsers.GitHubAndZipAnalyzer
import com.example.data.parsers.StaticReportAndScaffoldBuilder
import com.example.data.parsers.WebsiteAnalyzer
import com.example.data.prefs.AiEngineMode
import com.example.data.prefs.RexLocalSettings
import com.example.data.prefs.SettingsStore
import com.example.domain.model.ApkInspectionReport
import com.example.domain.model.BackendJobEntity
import com.example.domain.model.ChatMessageItem
import com.example.domain.model.GeneratedFile
import com.example.domain.model.GitHubInspectionReport
import com.example.domain.model.JobStatus
import com.example.domain.model.ModificationReport
import com.example.domain.model.PlatformSettingsEntity
import com.example.domain.model.ProjectVersionSnapshot
import com.example.domain.model.RexProjectEntity
import com.example.domain.model.RexUserProfile
import com.example.domain.model.ScreenshotAnalysisReport
import com.example.domain.model.SourceInputType
import com.example.domain.model.WebsiteInspectionReport
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

data class ActiveWorkspaceState(
    val projectId: String? = null,
    val projectName: String = "New REX Analysis",
    val sourceType: SourceInputType = SourceInputType.APK_WITH_SCREENSHOTS,
    val sourceLocation: String = "",
    val jobStatus: JobStatus = JobStatus.QUEUED,
    val progressPercent: Int = 0,
    val progressLabel: String = "Ready for input",
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val apkReport: ApkInspectionReport? = null,
    val websiteReport: WebsiteInspectionReport? = null,
    val gitHubReport: GitHubInspectionReport? = null,
    val screenshotReport: ScreenshotAnalysisReport? = null,
    val uploadedScreenshotUris: List<Uri> = emptyList(),
    val modificationReport: ModificationReport? = null,
    val versions: List<ProjectVersionSnapshot> = emptyList(),
    val activeVersionIndex: Int = 0,
    val selectedFilePath: String? = null,
    val fileSearchQuery: String = "",
    val chatMessages: List<ChatMessageItem> = emptyList(),
    val streamingReply: String? = null,
    val isChatBusy: Boolean = false
) {
    val activeFiles: List<GeneratedFile>
        get() = versions.getOrNull(activeVersionIndex)?.files.orEmpty()

    val selectedFile: GeneratedFile?
        get() = activeFiles.firstOrNull { it.path == selectedFilePath } ?: activeFiles.firstOrNull()
}

class RexMainViewModel(
    private val repository: RexFirestoreRepository,
    private val aiEngine: RexAiEngine,
    private val apkAnalyzer: ApkAnalyzerEngine,
    private val websiteAnalyzer: WebsiteAnalyzer,
    private val gitHubAnalyzer: GitHubAndZipAnalyzer,
    private val settingsStore: SettingsStore,
    private val currentUserId: String,
    private val currentUserEmail: String,
    private val isFirebaseAvailable: () -> Boolean = { false }
) : ViewModel() {

    private companion object {
        const val TAG = "RexMainVM"
        const val STOP_MS = 5000L
    }

    private val _localProjects = MutableStateFlow<List<RexProjectEntity>>(emptyList())
    private val _localWorkspaces = mutableMapOf<String, ActiveWorkspaceState>()

    val firebaseConnected: Boolean
        get() = isFirebaseAvailable()

    private fun isCloudAiReady(cfg: RexLocalSettings): Boolean {
        return isFirebaseAvailable() ||
            (cfg.aiEngineMode == AiEngineMode.CUSTOM_ENDPOINT && cfg.customEndpointUrl.isNotBlank())
    }

    val settings: StateFlow<RexLocalSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), RexLocalSettings())

    val userProfile: StateFlow<RexUserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
            Log.w(TAG, "Profile stream error", fsErr ?: err)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    val projectsState: StateFlow<DataUiState<List<RexProjectEntity>>> = if (isFirebaseAvailable()) {
        repository.observeUserProjects(currentUserId)
            .map<List<RexProjectEntity>, DataUiState<List<RexProjectEntity>>> { DataUiState.Success(it) }
            .catch { err ->
                val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                if (fsErr == null && err is CancellationException) throw err
                val root = fsErr ?: err
                emit(DataUiState.Error(root.message ?: "Failed to load projects"))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DataUiState.Loading)
    } else {
        _localProjects
            .map<List<RexProjectEntity>, DataUiState<List<RexProjectEntity>>> { DataUiState.Success(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DataUiState.Success(emptyList()))
    }

    val jobsState: StateFlow<DataUiState<List<BackendJobEntity>>> = repository.observeUserJobs(currentUserId)
        .map<List<BackendJobEntity>, DataUiState<List<BackendJobEntity>>> { DataUiState.Success(it) }
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
            emit(DataUiState.Error((fsErr ?: err).message ?: "Failed to load jobs"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DataUiState.Loading)

    val isOwnerOrAdmin: Boolean
        get() = currentUserEmail.equals(RexFirestoreRepository.OWNER_EMAIL, ignoreCase = true) ||
            userProfile.value?.role in setOf("owner", "admin")

    // Admin streams (active only when authorized)
    val adminUsersState: StateFlow<DataUiState<List<RexUserProfile>>> =
        if (currentUserEmail.equals(RexFirestoreRepository.OWNER_EMAIL, ignoreCase = true)) {
            repository.observeAllUsersAdmin()
                .map<List<RexUserProfile>, DataUiState<List<RexUserProfile>>> { DataUiState.Success(it) }
                .catch { err ->
                    val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && err is CancellationException) throw err
                    emit(DataUiState.Error((fsErr ?: err).message ?: "Admin access denied"))
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DataUiState.Loading)
        } else {
            MutableStateFlow(DataUiState.Success(emptyList()))
        }

    val adminProjectsState: StateFlow<DataUiState<List<RexProjectEntity>>> =
        if (currentUserEmail.equals(RexFirestoreRepository.OWNER_EMAIL, ignoreCase = true)) {
            repository.observeAllProjectsAdmin()
                .map<List<RexProjectEntity>, DataUiState<List<RexProjectEntity>>> { DataUiState.Success(it) }
                .catch { err ->
                    val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && err is CancellationException) throw err
                    emit(DataUiState.Error((fsErr ?: err).message ?: "Admin access denied"))
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DataUiState.Loading)
        } else {
            MutableStateFlow(DataUiState.Success(emptyList()))
        }

    val adminJobsState: StateFlow<DataUiState<List<BackendJobEntity>>> =
        if (currentUserEmail.equals(RexFirestoreRepository.OWNER_EMAIL, ignoreCase = true)) {
            repository.observeAllJobsAdmin()
                .map<List<BackendJobEntity>, DataUiState<List<BackendJobEntity>>> { DataUiState.Success(it) }
                .catch { err ->
                    val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && err is CancellationException) throw err
                    emit(DataUiState.Error((fsErr ?: err).message ?: "Admin access denied"))
                }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), DataUiState.Loading)
        } else {
            MutableStateFlow(DataUiState.Success(emptyList()))
        }

    val platformSettings: StateFlow<PlatformSettingsEntity> = repository.observePlatformSettings()
        .catch { err ->
            val fsErr = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && err is CancellationException) throw err
            emit(PlatformSettingsEntity())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), PlatformSettingsEntity())

    private val _workspace = MutableStateFlow(ActiveWorkspaceState())
    val workspace: StateFlow<ActiveWorkspaceState> = _workspace.asStateFlow()

    fun syncSignedInUser(user: FirebaseUser) {
        viewModelScope.launch {
            val preferredName = settingsStore.consumePendingDisplayName()
            repository.ensureUserProfile(user, preferredName)
        }
    }

    fun clearBannerMessages() {
        _workspace.update { it.copy(errorMessage = null, statusMessage = null) }
    }

    fun startNewWorkspace(type: SourceInputType) {
        _workspace.value = ActiveWorkspaceState(
            projectName = "New ${type.displayName}",
            sourceType = type,
            progressLabel = "Provide ${type.displayName} input to begin"
        )
    }

    fun openExistingProject(project: RexProjectEntity) {
        _localWorkspaces[project.id]?.let { savedLocal ->
            _workspace.value = savedLocal
            return
        }
        val type = SourceInputType.entries.firstOrNull { it.name == project.sourceType } ?: SourceInputType.APK_FILE
        _workspace.value = ActiveWorkspaceState(
            projectId = project.id,
            projectName = project.name,
            sourceType = type,
            sourceLocation = project.sourceLocation,
            jobStatus = JobStatus.fromRaw(project.status),
            progressPercent = 100,
            progressLabel = "Loaded saved project",
            statusMessage = project.summary,
            versions = if (project.verifiedEvidenceText.isNotBlank()) {
                listOf(
                    ProjectVersionSnapshot(
                        versionNumber = project.activeVersion.toInt().coerceAtLeast(1),
                        label = "Saved Evidence & Plan",
                        summary = project.summary,
                        files = listOf(
                            GeneratedFile(
                                path = "ANALYSIS_EVIDENCE.md",
                                language = "markdown",
                                content = buildString {
                                    appendLine("# ${project.name}")
                                    appendLine()
                                    appendLine("## Verified Evidence")
                                    appendLine(project.verifiedEvidenceText)
                                    appendLine()
                                    appendLine("## AI Analysis & Recommendations")
                                    appendLine(project.aiInferredText)
                                }
                            )
                        )
                    )
                )
            } else emptyList(),
            selectedFilePath = "ANALYSIS_EVIDENCE.md"
        )
    }

    // --- Analyzers ---

    fun analyzeCombinedApkAndScreenshots(
        apkUri: Uri?,
        apkUrl: String?,
        screenshotUris: List<Uri>,
        notes: String
    ) {
        if (apkUri == null && apkUrl.isNullOrBlank() && screenshotUris.isEmpty()) {
            _workspace.update { it.copy(errorMessage = "Attach an APK file/URL and/or UI screenshots first.") }
            return
        }
        if (apkUri == null && apkUrl.isNullOrBlank() && screenshotUris.isNotEmpty()) {
            analyzeScreenshots(screenshotUris, notes)
            return
        }
        viewModelScope.launch {
            val sourceDesc = apkUri?.lastPathSegment ?: apkUrl?.trim() ?: "APK"
            beginAnalysis(
                SourceInputType.APK_WITH_SCREENSHOTS,
                sourceDesc,
                "Step 1/3: Decoding APK manifest, DEX classes & architecture layers..."
            )
            _workspace.update { it.copy(uploadedScreenshotUris = screenshotUris) }

            val apkResult = if (apkUri != null) {
                apkAnalyzer.analyzeFromUri(apkUri)
            } else {
                apkAnalyzer.analyzeFromUrl(apkUrl.orEmpty().trim())
            }

            apkResult.fold(
                onSuccess = { apkReport ->
                    var visionReport: ScreenshotAnalysisReport? = null
                    if (screenshotUris.isNotEmpty()) {
                        _workspace.update {
                            it.copy(
                                apkReport = apkReport,
                                progressPercent = 45,
                                progressLabel = "Step 2/3: Inspecting ${screenshotUris.size} UI screenshot(s)..."
                            )
                        }
                        visionReport = aiEngine.analyzeScreenshots(screenshotUris, notes).getOrNull()
                        if (visionReport != null && isFirebaseAvailable()) {
                            repository.recordAiUsage()
                        }
                    }

                    val combinedEvidence = RexAiEngine.buildEvidenceSummary(apkReport, null, null, visionReport)
                    val resolvedName = apkReport.packageName.takeIf { it != "Unknown" } ?: apkReport.fileName
                    _workspace.update {
                        it.copy(
                            projectName = resolvedName,
                            apkReport = apkReport,
                            screenshotReport = visionReport,
                            jobStatus = JobStatus.AI_PROCESSING,
                            progressPercent = 70,
                            progressLabel = "Step 3/3: Fusing APK (${apkReport.dexTotalClasses} classes) + UI into Kotlin/Compose..."
                        )
                    }
                    runAiReportAndInitialCode(
                        projectName = resolvedName,
                        sourceType = SourceInputType.APK_WITH_SCREENSHOTS,
                        sourceLocation = sourceDesc,
                        evidence = combinedEvidence,
                        apkPackage = apkReport.packageName,
                        initialFiles = listOf(
                            GeneratedFile(
                                path = "extracted/AndroidManifest.xml",
                                language = "xml",
                                content = apkReport.manifestXmlPreview.ifBlank { "<!-- Binary manifest decoded -->" }
                            )
                        )
                    )
                },
                onFailure = { err ->
                    failAnalysis("APK inspection failed: ${err.localizedMessage ?: "Invalid APK"}")
                }
            )
        }
    }

    fun analyzeApkUri(uri: Uri) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.APK_FILE, uri.lastPathSegment ?: "Uploaded APK", "Validating APK & decoding binary manifest...")
            apkAnalyzer.analyzeFromUri(uri).fold(
                onSuccess = { report ->
                    completeApkPipeline(report, report.fileName)
                },
                onFailure = { err ->
                    failAnalysis("APK parsing failed: ${err.localizedMessage ?: "Invalid APK"}")
                }
            )
        }
    }

    fun analyzeApkUrl(url: String) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.APK_URL, url, "Downloading authorized APK & inspecting DEX...")
            apkAnalyzer.analyzeFromUrl(url).fold(
                onSuccess = { report ->
                    completeApkPipeline(report, url)
                },
                onFailure = { err ->
                    failAnalysis("APK URL analysis failed: ${err.localizedMessage ?: "Download error"}")
                }
            )
        }
    }

    private suspend fun completeApkPipeline(report: ApkInspectionReport, sourceLoc: String) {
        val evidence = RexAiEngine.buildEvidenceSummary(report, null, null, null)
        _workspace.update {
            it.copy(
                projectName = report.packageName.takeIf { p -> p != "Unknown" } ?: report.fileName,
                apkReport = report,
                jobStatus = JobStatus.AI_PROCESSING,
                progressPercent = 55,
                progressLabel = "APK parsed (${report.dexTotalClasses} classes). Generating reconstruction plan..."
            )
        }
        runAiReportAndInitialCode(
            projectName = report.packageName.takeIf { p -> p != "Unknown" } ?: report.fileName,
            sourceType = _workspace.value.sourceType,
            sourceLocation = sourceLoc,
            evidence = evidence,
            apkPackage = report.packageName,
            initialFiles = listOf(
                GeneratedFile(
                    path = "extracted/AndroidManifest.xml",
                    language = "xml",
                    content = report.manifestXmlPreview.ifBlank { "<!-- Binary manifest decoded -->" }
                )
            )
        )
    }

    fun analyzeScreenshots(uris: List<Uri>, notes: String) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.SCREENSHOTS, "${uris.size} screenshot(s)", "Extracting UI colors, layout hierarchy & screens...")
            _workspace.update { it.copy(uploadedScreenshotUris = uris) }

            aiEngine.analyzeScreenshots(uris, notes).fold(
                onSuccess = { visionReport ->
                    if (isFirebaseAvailable()) {
                        repository.recordAiUsage()
                    }
                    val evidence = RexAiEngine.buildEvidenceSummary(null, null, null, visionReport)
                    _workspace.update {
                        it.copy(
                            screenshotReport = visionReport,
                            jobStatus = JobStatus.AI_PROCESSING,
                            progressPercent = 65,
                            progressLabel = "Extracted ${visionReport.screens.size} screen(s). Generating Kotlin/Compose UI..."
                        )
                    }
                    runAiReportAndInitialCode(
                        projectName = visionReport.screens.firstOrNull()?.screenName ?: "UI Reconstruction",
                        sourceType = SourceInputType.SCREENSHOTS,
                        sourceLocation = "${uris.size} screenshot(s)",
                        evidence = evidence,
                        apkPackage = "",
                        initialFiles = emptyList()
                    )
                },
                onFailure = { err ->
                    failAnalysis("Screenshot UI analysis failed: ${err.localizedMessage ?: "Decode error"}")
                }
            )
        }
    }

    fun analyzeWebsiteUrl(url: String) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.WEBSITE_URL, url, "Fetching public HTML/CSS/JS & detecting frameworks...")
            websiteAnalyzer.analyzeUrl(url).fold(
                onSuccess = { report ->
                    val evidence = RexAiEngine.buildEvidenceSummary(null, report, null, null)
                    _workspace.update {
                        it.copy(
                            projectName = report.title.take(40),
                            websiteReport = report,
                            jobStatus = JobStatus.AI_PROCESSING,
                            progressPercent = 55,
                            progressLabel = "Parsed ${report.frameworksDetected.size} framework cues. Generating reconstruction plan..."
                        )
                    }
                    runAiReportAndInitialCode(
                        projectName = report.title.take(40),
                        sourceType = SourceInputType.WEBSITE_URL,
                        sourceLocation = report.url,
                        evidence = evidence,
                        apkPackage = "",
                        initialFiles = listOf(
                            GeneratedFile(
                                path = "extracted/index.html",
                                language = "html",
                                content = report.htmlExcerpt
                            )
                        )
                    )
                },
                onFailure = { err ->
                    failAnalysis("Website analysis failed: ${err.localizedMessage ?: "Fetch error"}")
                }
            )
        }
    }

    fun analyzeRawHtmlSource(title: String, html: String) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.HTML_SOURCE, title, "Inspecting HTML/CSS/JS source...")
            websiteAnalyzer.analyzeRawHtml(title, html).fold(
                onSuccess = { report ->
                    val evidence = RexAiEngine.buildEvidenceSummary(null, report, null, null)
                    _workspace.update {
                        it.copy(
                            projectName = report.title.take(40),
                            websiteReport = report,
                            jobStatus = JobStatus.AI_PROCESSING,
                            progressPercent = 55,
                            progressLabel = "Analyzing HTML structure..."
                        )
                    }
                    runAiReportAndInitialCode(
                        projectName = report.title.take(40),
                        sourceType = SourceInputType.HTML_SOURCE,
                        sourceLocation = title,
                        evidence = evidence,
                        apkPackage = "",
                        initialFiles = listOf(GeneratedFile("source/index.html", "html", html))
                    )
                },
                onFailure = { err ->
                    failAnalysis(err.localizedMessage ?: "Invalid HTML source")
                }
            )
        }
    }

    fun analyzeGitHubUrl(url: String, token: String) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.GITHUB_URL, url, "Importing GitHub repository tree & build files...")
            gitHubAnalyzer.analyzeGitHubUrl(url, token).fold(
                onSuccess = { bundle ->
                    val evidence = RexAiEngine.buildEvidenceSummary(null, null, bundle.report, null)
                    _workspace.update {
                        it.copy(
                            projectName = bundle.report.sourceLabel,
                            gitHubReport = bundle.report,
                            jobStatus = JobStatus.AI_PROCESSING,
                            progressPercent = 60,
                            progressLabel = "Imported ${bundle.importedFiles.size} source files. Running AI architecture audit..."
                        )
                    }
                    runAiReportAndInitialCode(
                        projectName = bundle.report.sourceLabel,
                        sourceType = SourceInputType.GITHUB_URL,
                        sourceLocation = url,
                        evidence = evidence,
                        apkPackage = "",
                        initialFiles = bundle.importedFiles
                    )
                },
                onFailure = { err ->
                    failAnalysis("GitHub import failed: ${err.localizedMessage ?: "API error"}")
                }
            )
        }
    }

    fun analyzeZipArchive(uri: Uri, label: String) {
        viewModelScope.launch {
            beginAnalysis(SourceInputType.GITHUB_ZIP, label, "Extracting ZIP archive & detecting architecture...")
            gitHubAnalyzer.analyzeZipUri(uri, label).fold(
                onSuccess = { bundle ->
                    val evidence = RexAiEngine.buildEvidenceSummary(null, null, bundle.report, null)
                    _workspace.update {
                        it.copy(
                            projectName = label.removeSuffix(".zip"),
                            gitHubReport = bundle.report,
                            jobStatus = JobStatus.AI_PROCESSING,
                            progressPercent = 60,
                            progressLabel = "Extracted ${bundle.importedFiles.size} files. Generating modification report..."
                        )
                    }
                    runAiReportAndInitialCode(
                        projectName = label.removeSuffix(".zip"),
                        sourceType = SourceInputType.GITHUB_ZIP,
                        sourceLocation = label,
                        evidence = evidence,
                        apkPackage = "",
                        initialFiles = bundle.importedFiles
                    )
                },
                onFailure = { err ->
                    failAnalysis("ZIP analysis failed: ${err.localizedMessage ?: "Invalid ZIP"}")
                }
            )
        }
    }

    private suspend fun runAiReportAndInitialCode(
        projectName: String,
        sourceType: SourceInputType,
        sourceLocation: String,
        evidence: String,
        apkPackage: String,
        initialFiles: List<GeneratedFile>
    ) {
        val currentSettings = settings.value
        if (!isCloudAiReady(currentSettings)) {
            val currentState = _workspace.value
            val bundle = StaticReportAndScaffoldBuilder.buildReportAndFiles(
                projectName = projectName,
                sourceType = sourceType,
                sourceLocation = sourceLocation,
                apkReport = currentState.apkReport,
                websiteReport = currentState.websiteReport,
                gitHubReport = currentState.gitHubReport,
                initialFiles = initialFiles,
                screenshotReport = currentState.screenshotReport
            )
            val v1 = ProjectVersionSnapshot(
                versionNumber = 1,
                label = "v1 — On-Device Reverse Engineering & Scaffold",
                summary = bundle.summary,
                files = bundle.files
            )
            val bannerNotice = bundle.summary
            val localId = currentState.projectId ?: UUID.randomUUID().toString()
            _workspace.update {
                it.copy(
                    projectId = localId,
                    isBusy = false,
                    jobStatus = JobStatus.COMPLETED,
                    progressPercent = 100,
                    progressLabel = "On-device analysis & v1 scaffold ready",
                    statusMessage = bannerNotice,
                    errorMessage = null,
                    modificationReport = bundle.report,
                    versions = listOf(v1),
                    activeVersionIndex = 0,
                    selectedFilePath = bundle.files.firstOrNull()?.path
                )
            }
            saveLocalProjectSnapshot(
                projectId = localId,
                name = projectName,
                sourceType = sourceType,
                sourceLocation = sourceLocation,
                summary = bundle.summary,
                verifiedEvidence = evidence,
                inferredSummary = bundle.report.existingArchitecture,
                activeVersion = 1L,
                fileCount = bundle.files.size.toLong(),
                apkPackage = apkPackage,
                workspaceSnapshot = _workspace.value
            )
            return
        }

        val reportResult = aiEngine.generateModificationReport(evidence, currentSettings)
        reportResult.fold(
            onSuccess = { modReport ->
                repository.recordAiUsage()
                _workspace.update {
                    it.copy(
                        modificationReport = modReport,
                        jobStatus = JobStatus.GENERATING_CODE,
                        progressPercent = 80,
                        progressLabel = "Generating original Kotlin/Compose reconstruction..."
                    )
                }

                val codeResult = aiEngine.generateReconstructedCode(
                    projectName = projectName,
                    evidenceContext = evidence,
                    instructions = "Generate an original clean Kotlin + Jetpack Compose + Material 3 reconstruction implementing the core features and UI structure.",
                    existingFiles = initialFiles,
                    settings = currentSettings
                )

                val (genSummary, generatedFiles) = codeResult.getOrElse {
                    "Analysis completed. Review report to generate custom files." to initialFiles
                }
                if (codeResult.isSuccess) {
                    repository.recordAiUsage()
                }

                val v1 = ProjectVersionSnapshot(
                    versionNumber = 1,
                    label = "v1 — Initial Analysis & Reconstruction",
                    summary = genSummary,
                    files = generatedFiles
                )

                val inferredSummary = buildString {
                    appendLine(modReport.existingArchitecture)
                    appendLine("Recommendations: ${modReport.recommendations.size}")
                }

                val savedId = repository.saveProject(
                    projectId = _workspace.value.projectId,
                    name = projectName,
                    sourceType = sourceType.name,
                    sourceLocation = sourceLocation,
                    status = JobStatus.COMPLETED,
                    summary = genSummary,
                    verifiedEvidenceText = evidence,
                    aiInferredText = inferredSummary,
                    activeVersion = 1L,
                    fileCount = generatedFiles.size.toLong(),
                    apkPackageName = apkPackage
                ).getOrNull()

                if (savedId != null) {
                    repository.logBackendJob(
                        projectId = savedId,
                        projectName = projectName,
                        sourceType = sourceType.name,
                        status = JobStatus.COMPLETED,
                        progress = 100L,
                        logsSummary = "Parsed evidence -> Generated ${modReport.recommendations.size} recommendations -> Created ${generatedFiles.size} files.",
                        outputSummary = genSummary
                    )
                }

                _workspace.update {
                    it.copy(
                        projectId = savedId ?: it.projectId,
                        isBusy = false,
                        jobStatus = JobStatus.COMPLETED,
                        progressPercent = 100,
                        progressLabel = "Analysis & v1 reconstruction ready",
                        statusMessage = genSummary,
                        versions = listOf(v1),
                        activeVersionIndex = 0,
                        selectedFilePath = generatedFiles.firstOrNull()?.path
                    )
                }
            },
            onFailure = { err ->
                val v1 = if (initialFiles.isNotEmpty()) {
                    listOf(
                        ProjectVersionSnapshot(
                            versionNumber = 1,
                            label = "v1 — Extracted Evidence Only",
                            summary = "Static analysis succeeded; AI step failed.",
                            files = initialFiles
                        )
                    )
                } else emptyList()

                _workspace.update {
                    it.copy(
                        isBusy = false,
                        jobStatus = JobStatus.FAILED,
                        progressPercent = 100,
                        progressLabel = "Static extraction finished; AI step failed",
                        errorMessage = err.localizedMessage ?: "AI analysis failed",
                        versions = v1,
                        activeVersionIndex = 0,
                        selectedFilePath = initialFiles.firstOrNull()?.path
                    )
                }
            }
        )
    }

    // --- Modification Modes (Automatic & Custom) ---

    fun toggleRecommendationSelection(recId: String) {
        _workspace.update { state ->
            val current = state.modificationReport ?: return@update state
            val updated = current.recommendations.map { rec ->
                if (rec.id == recId) rec.copy(selected = !rec.selected) else rec
            }
            state.copy(modificationReport = current.copy(recommendations = updated))
        }
    }

    fun applySelectedRecommendations() {
        val selected = _workspace.value.modificationReport?.recommendations?.filter { it.selected }.orEmpty()
        if (selected.isEmpty()) {
            _workspace.update { it.copy(errorMessage = "Select at least one recommendation to apply.") }
            return
        }
        val instructions = buildString {
            appendLine("Implement these selected automatic improvements in a separate modified version:")
            selected.forEachIndexed { idx, rec ->
                appendLine("${idx + 1}. [${rec.category.label}] ${rec.title}: ${rec.whatChanges} (Screen: ${rec.affectedScreen}; Expected: ${rec.expectedResult})")
            }
        }
        applyModificationInstructions(instructions, "Auto-Mod (${selected.size} changes)")
    }

    fun applyCustomModification(instruction: String) {
        if (instruction.isBlank()) {
            _workspace.update { it.copy(errorMessage = "Enter modification instructions first.") }
            return
        }
        applyModificationInstructions(instruction.trim(), "Custom: ${instruction.trim().take(28)}")
    }

    private fun applyModificationInstructions(instructions: String, versionLabel: String) {
        viewModelScope.launch {
            val state = _workspace.value
            val currentFiles = state.activeFiles
            val evidence = RexAiEngine.buildEvidenceSummary(
                state.apkReport, state.websiteReport, state.gitHubReport, state.screenshotReport
            )
            _workspace.update {
                it.copy(
                    isBusy = true,
                    jobStatus = JobStatus.GENERATING_CODE,
                    progressPercent = 40,
                    progressLabel = "Applying modifications in separate version...",
                    errorMessage = null
                )
            }

            if (!isCloudAiReady(settings.value)) {
                val (summary, newFiles) = StaticReportAndScaffoldBuilder.applyStaticModification(
                    projectName = state.projectName,
                    instructions = instructions,
                    existingFiles = currentFiles
                )
                val nextVerNum = (state.versions.maxOfOrNull { it.versionNumber } ?: 0) + 1
                val newSnapshot = ProjectVersionSnapshot(
                    versionNumber = nextVerNum,
                    label = "v$nextVerNum — $versionLabel",
                    summary = summary,
                    files = newFiles
                )
                val updatedVersions = state.versions + newSnapshot
                val localId = state.projectId ?: UUID.randomUUID().toString()
                _workspace.update {
                    it.copy(
                        projectId = localId,
                        isBusy = false,
                        jobStatus = JobStatus.COMPLETED,
                        progressPercent = 100,
                        progressLabel = "Created version v$nextVerNum",
                        statusMessage = summary,
                        errorMessage = null,
                        versions = updatedVersions,
                        activeVersionIndex = updatedVersions.lastIndex,
                        selectedFilePath = newFiles.firstOrNull { f -> f.isModified }?.path ?: newFiles.firstOrNull()?.path
                    )
                }
                if (!isFirebaseAvailable()) {
                    saveLocalProjectSnapshot(
                        projectId = localId,
                        name = state.projectName,
                        sourceType = state.sourceType,
                        sourceLocation = state.sourceLocation,
                        summary = summary,
                        verifiedEvidence = evidence,
                        inferredSummary = summary,
                        activeVersion = nextVerNum.toLong(),
                        fileCount = newFiles.size.toLong(),
                        apkPackage = state.apkReport?.packageName.orEmpty(),
                        workspaceSnapshot = _workspace.value
                    )
                }
                return@launch
            }

            aiEngine.generateReconstructedCode(
                projectName = state.projectName,
                evidenceContext = evidence,
                instructions = instructions,
                existingFiles = currentFiles,
                settings = settings.value
            ).fold(
                onSuccess = { (summary, newFiles) ->
                    repository.recordAiUsage()
                    val nextVerNum = (state.versions.maxOfOrNull { it.versionNumber } ?: 0) + 1
                    val newSnapshot = ProjectVersionSnapshot(
                        versionNumber = nextVerNum,
                        label = "v$nextVerNum — $versionLabel",
                        summary = summary,
                        files = newFiles
                    )
                    val updatedVersions = state.versions + newSnapshot
                    val savedId = repository.saveProject(
                        projectId = state.projectId,
                        name = state.projectName,
                        sourceType = state.sourceType.name,
                        sourceLocation = state.sourceLocation,
                        status = JobStatus.COMPLETED,
                        summary = summary,
                        verifiedEvidenceText = evidence,
                        aiInferredText = summary,
                        activeVersion = nextVerNum.toLong(),
                        fileCount = newFiles.size.toLong(),
                        apkPackageName = state.apkReport?.packageName.orEmpty()
                    ).getOrNull()

                    _workspace.update {
                        it.copy(
                            projectId = savedId ?: it.projectId,
                            isBusy = false,
                            jobStatus = JobStatus.COMPLETED,
                            progressPercent = 100,
                            progressLabel = "Created version v$nextVerNum",
                            statusMessage = summary,
                            versions = updatedVersions,
                            activeVersionIndex = updatedVersions.lastIndex,
                            selectedFilePath = newFiles.firstOrNull { f -> f.isModified }?.path ?: newFiles.firstOrNull()?.path
                        )
                    }
                },
                onFailure = { err ->
                    failAnalysis("Modification failed: ${err.localizedMessage ?: "AI error"}")
                }
            )
        }
    }

    // --- Code Workspace & Export ---

    fun selectFile(path: String) {
        _workspace.update { it.copy(selectedFilePath = path) }
    }

    fun updateFileSearch(query: String) {
        _workspace.update { it.copy(fileSearchQuery = query) }
    }

    fun saveManualFileEdit(path: String, newContent: String) {
        _workspace.update { state ->
            val currentVer = state.versions.getOrNull(state.activeVersionIndex) ?: return@update state
            val updatedFiles = currentVer.files.map { f ->
                if (f.path == path) {
                    f.copy(
                        content = newContent,
                        isModified = true,
                        previousContent = f.previousContent ?: f.content
                    )
                } else f
            }
            val updatedVersions = state.versions.toMutableList()
            updatedVersions[state.activeVersionIndex] = currentVer.copy(files = updatedFiles)
            state.copy(versions = updatedVersions, statusMessage = "Saved edits to $path")
        }
    }

    fun switchVersion(index: Int) {
        _workspace.update { state ->
            if (index !in state.versions.indices) return@update state
            val files = state.versions[index].files
            state.copy(
                activeVersionIndex = index,
                selectedFilePath = files.firstOrNull()?.path
            )
        }
    }

    fun exportProjectZip(context: Context, destinationUri: Uri) {
        viewModelScope.launch {
            val state = _workspace.value
            DiffAndZipExporter.exportProjectZip(
                context = context,
                destinationUri = destinationUri,
                projectName = state.projectName,
                files = state.activeFiles
            ).fold(
                onSuccess = { count ->
                    _workspace.update {
                        it.copy(statusMessage = "Exported Android Studio ZIP with $count files.")
                    }
                },
                onFailure = { err ->
                    _workspace.update {
                        it.copy(errorMessage = "ZIP export failed: ${err.localizedMessage ?: "Write error"}")
                    }
                }
            )
        }
    }

    // --- Multi-turn AI Architect Chat ---

    fun sendChatMessage(
        userText: String,
        useDeepThinking: Boolean,
        useSearchGrounding: Boolean
    ) {
        val trimmed = userText.trim()
        if (trimmed.isEmpty() || _workspace.value.isChatBusy) return

        val userMsg = ChatMessageItem(
            id = UUID.randomUUID().toString(),
            role = "user",
            content = trimmed
        )
        _workspace.update {
            it.copy(
                chatMessages = it.chatMessages + userMsg,
                isChatBusy = true,
                streamingReply = "",
                errorMessage = null
            )
        }

        viewModelScope.launch {
            val state = _workspace.value
            val projectContext = buildString {
                appendLine("Project: ${state.projectName} (${state.sourceType.displayName})")
                appendLine(RexAiEngine.buildEvidenceSummary(state.apkReport, state.websiteReport, state.gitHubReport, state.screenshotReport))
                state.activeFiles.take(4).forEach { f ->
                    appendLine("File ${f.path}:\n${f.content.take(1200)}")
                }
            }

            aiEngine.streamArchitectChat(
                history = state.chatMessages.dropLast(1),
                userPrompt = trimmed,
                projectContext = projectContext,
                useDeepThinking = useDeepThinking,
                useSearchGrounding = useSearchGrounding,
                settings = settings.value,
                onStreamDelta = { accumulated ->
                    _workspace.update { it.copy(streamingReply = accumulated) }
                }
            ).fold(
                onSuccess = { result ->
                    repository.recordAiUsage()
                    val aiMsg = ChatMessageItem(
                        id = UUID.randomUUID().toString(),
                        role = "model",
                        content = result.text,
                        modelUsed = result.modelUsed,
                        usedDeepThinking = useDeepThinking,
                        usedSearchGrounding = useSearchGrounding,
                        groundingSources = result.groundingSources
                    )
                    _workspace.update {
                        it.copy(
                            chatMessages = it.chatMessages + aiMsg,
                            streamingReply = null,
                            isChatBusy = false
                        )
                    }
                },
                onFailure = { err ->
                    _workspace.update {
                        it.copy(
                            streamingReply = null,
                            isChatBusy = false,
                            errorMessage = err.localizedMessage ?: "AI chat failed"
                        )
                    }
                }
            )
        }
    }

    // --- Settings & Admin Actions ---

    fun setDarkTheme(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setDarkTheme(enabled) }
    }

    fun setAiEngineMode(mode: AiEngineMode) {
        viewModelScope.launch { settingsStore.setAiEngineMode(mode) }
    }

    fun saveServerSettings(
        customEndpointUrl: String,
        customModelName: String,
        customApiKey: String,
        backendApiUrl: String
    ) {
        viewModelScope.launch {
            settingsStore.updateServerSettings(customEndpointUrl, customModelName, customApiKey, backendApiUrl)
            _workspace.update { it.copy(statusMessage = "AI & Backend endpoint settings saved.") }
        }
    }

    fun toggleUserBlocked(targetUid: String, blocked: Boolean) {
        viewModelScope.launch {
            repository.setUserBlockedStatus(targetUid, blocked).onFailure { err ->
                _workspace.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to update user status") }
            }
        }
    }

    fun savePlatformSettings(
        defaultModel: String,
        maxUploadMb: Long,
        customEndpointsEnabled: Boolean,
        maintenanceMode: Boolean
    ) {
        viewModelScope.launch {
            repository.updatePlatformSettings(defaultModel, maxUploadMb, customEndpointsEnabled, maintenanceMode)
                .onSuccess {
                    _workspace.update { it.copy(statusMessage = "Platform settings deployed to Firestore.") }
                }
                .onFailure { err ->
                    _workspace.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to save platform settings") }
                }
        }
    }

    fun deleteProject(projectId: String) {
        if (!isFirebaseAvailable()) {
            _localWorkspaces.remove(projectId)
            _localProjects.update { list -> list.filterNot { it.id == projectId } }
            return
        }
        viewModelScope.launch {
            repository.deleteProject(projectId).onFailure { err ->
                _workspace.update { it.copy(errorMessage = err.localizedMessage ?: "Failed to delete project") }
            }
        }
    }

    private fun saveLocalProjectSnapshot(
        projectId: String,
        name: String,
        sourceType: SourceInputType,
        sourceLocation: String,
        summary: String,
        verifiedEvidence: String,
        inferredSummary: String,
        activeVersion: Long,
        fileCount: Long,
        apkPackage: String,
        workspaceSnapshot: ActiveWorkspaceState
    ) {
        _localWorkspaces[projectId] = workspaceSnapshot
        val entity = RexProjectEntity(
            id = projectId,
            ownerId = currentUserId,
            ownerEmail = currentUserEmail,
            name = name.trim().take(80).ifEmpty { "Untitled REX Project" },
            sourceType = sourceType.name,
            sourceLocation = sourceLocation.take(300),
            status = JobStatus.COMPLETED.name,
            summary = summary,
            verifiedEvidenceText = verifiedEvidence,
            aiInferredText = inferredSummary,
            activeVersion = activeVersion,
            fileCount = fileCount,
            apkPackageName = apkPackage
        )
        _localProjects.update { current ->
            listOf(entity) + current.filterNot { it.id == projectId }
        }
    }

    private fun beginAnalysis(type: SourceInputType, sourceLoc: String, label: String) {
        _workspace.value = ActiveWorkspaceState(
            projectName = sourceLoc.take(50),
            sourceType = type,
            sourceLocation = sourceLoc,
            jobStatus = JobStatus.ANALYZING,
            progressPercent = 25,
            progressLabel = label,
            isBusy = true
        )
    }

    private fun failAnalysis(message: String) {
        _workspace.update {
            it.copy(
                isBusy = false,
                jobStatus = JobStatus.FAILED,
                progressLabel = "Analysis failed",
                errorMessage = message
            )
        }
    }
}

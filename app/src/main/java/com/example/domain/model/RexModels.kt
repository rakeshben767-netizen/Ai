package com.example.domain.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SourceInputType(val displayName: String, val badge: String) {
    APK_WITH_SCREENSHOTS("APK + Screenshots", "REX"),
    APK_FILE("APK File", "APK"),
    APK_URL("APK Download URL", "URL"),
    SCREENSHOTS("UI Screenshots", "VISION"),
    GITHUB_URL("GitHub Repository", "GIT"),
    GITHUB_ZIP("GitHub / Studio ZIP", "ZIP"),
    WEBSITE_URL("Website URL", "WEB"),
    HTML_SOURCE("HTML / CSS / JS", "HTML"),
    LOCAL_FILES("Local Source Files", "SRC")
}

enum class JobStatus(val label: String) {
    QUEUED("Queued"),
    UPLOADING("Uploading"),
    ANALYZING("Analyzing"),
    AI_PROCESSING("AI Processing"),
    GENERATING_CODE("Generating Code"),
    BUILDING("Building"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): JobStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUEUED
    }
}

enum class ModCategory(val label: String) {
    FEATURE("Feature"),
    ARCHITECTURE("Architecture"),
    UI_DESIGN("UI & Design"),
    BUG_FIX("Bug Fix"),
    PERFORMANCE("Performance"),
    SECURITY("Security"),
    ENHANCEMENT("Enhancement")
}

data class ApkInspectionReport(
    val fileName: String = "",
    val fileSizeBytes: Long = 0L,
    val sha256: String = "",
    val isValidZipApk: Boolean = false,
    val packageName: String = "Unknown",
    val versionName: String = "Unknown",
    val versionCode: String = "Unknown",
    val minSdk: String = "Unknown",
    val targetSdk: String = "Unknown",
    val permissions: List<String> = emptyList(),
    val activities: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val receivers: List<String> = emptyList(),
    val dexFileCount: Int = 0,
    val dexTotalClasses: Int = 0,
    val dexTotalMethods: Int = 0,
    val dexPackages: List<String> = emptyList(),
    val dexClassSample: List<String> = emptyList(),
    val resourceLayouts: List<String> = emptyList(),
    val resourceImages: List<String> = emptyList(),
    val nativeLibraries: List<String> = emptyList(),
    val detectedDependencies: List<String> = emptyList(),
    val apiEndpointsFound: List<String> = emptyList(),
    val architectureGraph: List<String> = emptyList(),
    val manifestXmlPreview: String = "",
    val totalZipEntries: Int = 0,
    val verificationNotice: String = ""
)

data class WebsiteInspectionReport(
    val url: String = "",
    val title: String = "",
    val htmlByteSize: Int = 0,
    val stylesheets: List<String> = emptyList(),
    val scripts: List<String> = emptyList(),
    val frameworksDetected: List<String> = emptyList(),
    val publicAssets: List<String> = emptyList(),
    val navigationLinks: List<String> = emptyList(),
    val responsiveMetaDetected: Boolean = false,
    val sourceMapsFound: List<String> = emptyList(),
    val publicApiReferences: List<String> = emptyList(),
    val htmlExcerpt: String = ""
)

data class GitHubInspectionReport(
    val sourceLabel: String = "",
    val defaultBranch: String = "main",
    val totalFiles: Int = 0,
    val languages: Map<String, Int> = emptyMap(),
    val dependencies: List<String> = emptyList(),
    val entryPoints: List<String> = emptyList(),
    val buildConfigs: List<String> = emptyList(),
    val detectedIssues: List<String> = emptyList(),
    val folderTreePreview: List<String> = emptyList()
)

data class ScreenVisionItem(
    val screenName: String = "",
    val layoutSummary: String = "",
    val components: List<String> = emptyList(),
    val colorTokens: List<String> = emptyList(),
    val typographyNotes: String = "",
    val navigationHints: String = "",
    val inferredInteractions: List<String> = emptyList()
)

data class ScreenshotAnalysisReport(
    val screenCount: Int = 0,
    val appRelationshipSummary: String = "",
    val screens: List<ScreenVisionItem> = emptyList(),
    val reconstructionPlan: List<String> = emptyList(),
    val evidenceBoundaryNote: String = "Visible UI hierarchy extracted from pixels; interactive business logic is AI-inferred unless backed by APK or source files."
)

data class ModificationRecommendation(
    val id: String = "",
    val category: ModCategory = ModCategory.ENHANCEMENT,
    val title: String = "",
    val whatChanges: String = "",
    val whyChange: String = "",
    val affectedScreen: String = "",
    val affectedFiles: List<String> = emptyList(),
    val expectedResult: String = "",
    val selected: Boolean = true
)

data class ModificationReport(
    val existingFeatures: List<String> = emptyList(),
    val existingArchitecture: String = "",
    val uiDesignAnalysis: String = "",
    val potentialBugs: List<String> = emptyList(),
    val missingFeatures: List<String> = emptyList(),
    val performanceIssues: List<String> = emptyList(),
    val securityIssues: List<String> = emptyList(),
    val recommendations: List<ModificationRecommendation> = emptyList(),
    val reconstructionSteps: List<String> = emptyList()
)

data class GeneratedFile(
    val path: String = "",
    val language: String = "kotlin",
    val content: String = "",
    val isModified: Boolean = false,
    val previousContent: String? = null
)

data class ProjectVersionSnapshot(
    val versionNumber: Int = 1,
    val label: String = "Initial Reconstruction",
    val summary: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    val files: List<GeneratedFile> = emptyList()
)

data class ChatMessageItem(
    val id: String = "",
    val role: String = "user", // "user" or "model"
    val content: String = "",
    val timestampMillis: Long = System.currentTimeMillis(),
    val modelUsed: String = "",
    val usedDeepThinking: Boolean = false,
    val usedSearchGrounding: Boolean = false,
    val groundingSources: List<String> = emptyList()
)

data class DiffLine(
    val type: DiffLineType,
    val oldLineNum: Int?,
    val newLineNum: Int?,
    val text: String
)

enum class DiffLineType {
    CONTEXT, ADDED, REMOVED
}

// --- Firestore Entities (All default values + @Keep + @IgnoreExtraProperties + @DocumentId) ---

@Keep
@IgnoreExtraProperties
data class RexProjectEntity(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ownerEmail: String = "",
    val name: String = "",
    val sourceType: String = SourceInputType.APK_FILE.name,
    val sourceLocation: String = "",
    val status: String = JobStatus.ANALYZING.name,
    val summary: String = "",
    val verifiedEvidenceText: String = "",
    val aiInferredText: String = "",
    val activeVersion: Long = 1L,
    val fileCount: Long = 0L,
    val apkPackageName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RexUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = "user", // "owner", "admin", "user"
    val status: String = "active", // "active", "blocked"
    val aiRequestsCount: Long = 0L,
    val projectsCount: Long = 0L,
    val apkUploadsCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class BackendJobEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val projectName: String = "",
    val sourceType: String = SourceInputType.APK_FILE.name,
    val status: String = JobStatus.QUEUED.name,
    val progress: Long = 0L,
    val logsSummary: String = "",
    val outputSummary: String = "",
    val errorMessage: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PlatformSettingsEntity(
    @DocumentId val id: String = "",
    val defaultModel: String = "gemini-4-hydrogen",
    val maxUploadMb: Long = 50L,
    val customEndpointsEnabled: Boolean = true,
    val maintenanceMode: Boolean = false,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

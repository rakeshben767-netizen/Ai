package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.ApkInspectionReport
import com.example.domain.model.GitHubInspectionReport
import com.example.domain.model.ModificationReport
import com.example.domain.model.ScreenshotAnalysisReport
import com.example.domain.model.SourceInputType
import com.example.domain.model.WebsiteInspectionReport
import com.example.ui.components.EvidenceBadge
import com.example.ui.components.LiveAppPreviewDialog
import com.example.ui.components.RexGlassCard
import com.example.ui.components.RexSectionHeader
import com.example.ui.theme.RexCyanMint
import com.example.ui.theme.RexElectricBlue
import com.example.ui.theme.RexNeonPurple
import com.example.viewmodel.ActiveWorkspaceState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyzerWorkspaceScreen(
    workspace: ActiveWorkspaceState,
    onSelectInputType: (SourceInputType) -> Unit,
    onAnalyzeCombinedApkAndScreenshots: (apkUri: Uri?, apkUrl: String?, screenshotUris: List<Uri>, notes: String) -> Unit,
    onAnalyzeApkUri: (Uri) -> Unit,
    onAnalyzeApkUrl: (String) -> Unit,
    onAnalyzeScreenshots: (List<Uri>, String) -> Unit,
    onAnalyzeWebsiteUrl: (String) -> Unit,
    onAnalyzeRawHtml: (String, String) -> Unit,
    onAnalyzeGitHubUrl: (String, String) -> Unit,
    onAnalyzeZipUri: (Uri, String) -> Unit,
    onToggleRecommendation: (String) -> Unit,
    onApplySelectedRecommendations: () -> Unit,
    onApplyCustomModification: (String) -> Unit,
    onOpenCodeWorkspace: () -> Unit
) {
    var selectedSubTab by remember { mutableIntStateOf(0) }
    var showLivePreview by remember { mutableStateOf(false) }
    val subTabs = listOf("Ingest & Facts", "Modifications", "Before / After")

    if (showLivePreview) {
        LiveAppPreviewDialog(
            workspace = workspace,
            onDismiss = { showLivePreview = false }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = selectedSubTab) {
            subTabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedSubTab == idx,
                    onClick = { selectedSubTab = idx },
                    text = { Text(title, maxLines = 1) },
                    modifier = Modifier.testTag("analyzer_tab_$idx")
                )
            }
        }

        when (selectedSubTab) {
            0 -> IngestAndFactsTab(
                workspace = workspace,
                onSelectInputType = onSelectInputType,
                onAnalyzeCombinedApkAndScreenshots = onAnalyzeCombinedApkAndScreenshots,
                onAnalyzeApkUri = onAnalyzeApkUri,
                onAnalyzeApkUrl = onAnalyzeApkUrl,
                onAnalyzeScreenshots = onAnalyzeScreenshots,
                onAnalyzeWebsiteUrl = onAnalyzeWebsiteUrl,
                onAnalyzeRawHtml = onAnalyzeRawHtml,
                onAnalyzeGitHubUrl = onAnalyzeGitHubUrl,
                onAnalyzeZipUri = onAnalyzeZipUri,
                onGoToMods = { selectedSubTab = 1 },
                onLaunchPreview = { showLivePreview = true }
            )
            1 -> ModificationStudioTab(
                workspace = workspace,
                onToggleRecommendation = onToggleRecommendation,
                onApplySelectedRecommendations = onApplySelectedRecommendations,
                onApplyCustomModification = onApplyCustomModification,
                onOpenCodeWorkspace = onOpenCodeWorkspace
            )
            2 -> BeforeAfterComparisonTab(
                workspace = workspace,
                onOpenCodeWorkspace = onOpenCodeWorkspace,
                onLaunchPreview = { showLivePreview = true }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IngestAndFactsTab(
    workspace: ActiveWorkspaceState,
    onSelectInputType: (SourceInputType) -> Unit,
    onAnalyzeCombinedApkAndScreenshots: (apkUri: Uri?, apkUrl: String?, screenshotUris: List<Uri>, notes: String) -> Unit,
    onAnalyzeApkUri: (Uri) -> Unit,
    onAnalyzeApkUrl: (String) -> Unit,
    onAnalyzeScreenshots: (List<Uri>, String) -> Unit,
    onAnalyzeWebsiteUrl: (String) -> Unit,
    onAnalyzeRawHtml: (String, String) -> Unit,
    onAnalyzeGitHubUrl: (String, String) -> Unit,
    onAnalyzeZipUri: (Uri, String) -> Unit,
    onGoToMods: () -> Unit,
    onLaunchPreview: () -> Unit
) {
    var urlInput by remember(workspace.sourceType) { mutableStateOf("") }
    var extraInput by remember(workspace.sourceType) { mutableStateOf("") }
    var pickedScreenshots by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var combinedApkUri by remember { mutableStateOf<Uri?>(null) }

    val combinedApkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) combinedApkUri = uri
    }

    val apkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onAnalyzeApkUri(uri)
    }
    val zipPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onAnalyzeZipUri(uri, uri.lastPathSegment?.substringAfterLast('/') ?: "project.zip")
    }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        if (uris.isNotEmpty()) pickedScreenshots = uris
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RexGlassCard(highlightAccent = true) {
                RexSectionHeader(
                    title = "Input Source Pipeline",
                    subtitle = "Authorized software only — evidence separated from AI inference",
                    icon = Icons.Filled.Science
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourceInputType.entries.forEach { type ->
                        FilterChip(
                            selected = workspace.sourceType == type,
                            onClick = { onSelectInputType(type) },
                            label = { Text(type.displayName) },
                            modifier = Modifier.testTag("source_chip_${type.name}")
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))

                when (workspace.sourceType) {
                    SourceInputType.APK_WITH_SCREENSHOTS -> {
                        Text(
                            text = "Upload an APK for binary/DEX system analysis AND attach UI screenshots so REX AI maps both internal logic and visual layout into a working Material 3 app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { combinedApkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) },
                            enabled = !workspace.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_combined_apk_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                combinedApkUri?.lastPathSegment?.substringAfterLast('/')?.let { "APK Ready: $it" }
                                    ?: "1. Select Target APK File"
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Or APK URL (optional if file selected)") },
                            placeholder = { Text("https://example.com/app-debug.apk") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            enabled = !workspace.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_combined_screenshots_button")
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (pickedScreenshots.isEmpty()) "2. Attach App UI Screenshots (up to 5)"
                                else "2. Screenshots Attached (${pickedScreenshots.size}/5)"
                            )
                        }
                        if (pickedScreenshots.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pickedScreenshots.forEach { uri ->
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Attached app screenshot",
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = extraInput,
                            onValueChange = { extraInput = it },
                            label = { Text("Screen names / notes (optional)") },
                            placeholder = { Text("e.g. Home, Player, Settings") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                onAnalyzeCombinedApkAndScreenshots(
                                    combinedApkUri,
                                    urlInput.takeIf { it.isNotBlank() },
                                    pickedScreenshots,
                                    extraInput
                                )
                            },
                            enabled = !workspace.isBusy && (combinedApkUri != null || urlInput.isNotBlank() || pickedScreenshots.isNotEmpty()),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("run_combined_rex_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Run Deep APK + UI Reverse Engineering")
                        }
                    }

                    SourceInputType.APK_FILE -> {
                        Text(
                            text = "Select an authorized .apk file. REX AI validates ZIP integrity, decodes binary AndroidManifest.xml, inspects classes*.dex, and catalogs resources & native libraries.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*")) },
                            enabled = !workspace.isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pick_apk_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Select Authorized APK File")
                        }
                    }

                    SourceInputType.APK_URL -> {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Authorized APK Download URL") },
                            placeholder = { Text("https://example.com/releases/app-debug.apk") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("apk_url_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onAnalyzeApkUrl(urlInput) },
                            enabled = !workspace.isBusy && urlInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_apk_url_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Download & Inspect APK")
                        }
                    }

                    SourceInputType.SCREENSHOTS -> {
                        Text(
                            text = "Pick up to 5 UI screenshots via Android Photo Picker. Gemini 4 Neon extracts screens, components, colors, typography & relationships.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("pick_screenshots_button")
                            ) {
                                Icon(Icons.Filled.Image, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Pick Screenshots (${pickedScreenshots.size})")
                            }
                            Button(
                                onClick = { onAnalyzeScreenshots(pickedScreenshots, extraInput) },
                                enabled = !workspace.isBusy && pickedScreenshots.isNotEmpty(),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("run_vision_button")
                            ) {
                                Text("Analyze Vision")
                            }
                        }
                        if (pickedScreenshots.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pickedScreenshots.forEach { uri ->
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Selected UI screenshot",
                                        modifier = Modifier
                                            .size(84.dp)
                                            .clip(RoundedCornerShape(10.dp)),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = extraInput,
                            onValueChange = { extraInput = it },
                            label = { Text("Context notes (optional)") },
                            placeholder = { Text("e.g. FinTech onboarding and wallet dashboard") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    SourceInputType.GITHUB_URL -> {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("GitHub Repository URL") },
                            placeholder = { Text("https://github.com/owner/repository") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("github_url_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = extraInput,
                            onValueChange = { extraInput = it },
                            label = { Text("GitHub PAT (optional, for authorized private repos)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onAnalyzeGitHubUrl(urlInput, extraInput) },
                            enabled = !workspace.isBusy && urlInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_github_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Import & Analyze Repository")
                        }
                    }

                    SourceInputType.GITHUB_ZIP, SourceInputType.LOCAL_FILES -> {
                        Text(
                            text = "Upload a GitHub source ZIP or Android Studio project ZIP archive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { zipPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*")) },
                            enabled = !workspace.isBusy,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pick_zip_button")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Select Project ZIP Archive")
                        }
                    }

                    SourceInputType.WEBSITE_URL -> {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Public Website URL") },
                            placeholder = { Text("https://example.com") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("website_url_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onAnalyzeWebsiteUrl(urlInput) },
                            enabled = !workspace.isBusy && urlInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_website_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Inspect Public Website")
                        }
                    }

                    SourceInputType.HTML_SOURCE -> {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = { urlInput = it },
                            label = { Text("Page / Component Name") },
                            placeholder = { Text("LandingPage.html") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = extraInput,
                            onValueChange = { extraInput = it },
                            label = { Text("HTML / CSS / JS Source") },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth().testTag("raw_html_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = { onAnalyzeRawHtml(urlInput.ifBlank { "web_source.html" }, extraInput) },
                            enabled = !workspace.isBusy && extraInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_html_button")
                        ) {
                            Text("Analyze Web Source")
                        }
                    }
                }
            }
        }

        workspace.apkReport?.let { apk ->
            item { ApkEvidenceSection(apk, onGoToMods) }
        }

        workspace.screenshotReport?.let { shots ->
            item { ScreenshotEvidenceSection(shots, onGoToMods) }
        }

        workspace.websiteReport?.let { web ->
            item { WebsiteEvidenceSection(web, onGoToMods) }
        }

        workspace.gitHubReport?.let { git ->
            item { GitHubEvidenceSection(git, onGoToMods) }
        }
    }
}

@Composable
private fun ApkEvidenceSection(apk: ApkInspectionReport, onGoToMods: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RexGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("APK Binary Inspection", style = MaterialTheme.typography.titleLarge)
                EvidenceBadge(isVerifiedFact = true)
            }
            Spacer(Modifier.height(8.dp))
            Text("Package: ${apk.packageName}", style = MaterialTheme.typography.titleSmall, color = RexElectricBlue)
            Text(
                "Version: ${apk.versionName} (${apk.versionCode}) • minSdk ${apk.minSdk} / targetSdk ${apk.targetSdk}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Size: ${apk.fileSizeBytes / 1024} KB • SHA-256: ${apk.sha256.take(20)}...",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "DEX Analysis: ${apk.dexFileCount} DEX files • ${apk.dexTotalClasses} classes • ${apk.dexTotalMethods} methods",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(apk.verificationNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        RexGlassCard {
            Text("Manifest Components & Permissions", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text("Permissions (${apk.permissions.size}): ${apk.permissions.take(12).joinToString(", ").ifEmpty { "None" }}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Text("Activities (${apk.activities.size}): ${apk.activities.take(10).joinToString(", ").ifEmpty { "None" }}", style = MaterialTheme.typography.bodySmall)
            if (apk.services.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Services (${apk.services.size}): ${apk.services.take(6).joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
            }
            if (apk.receivers.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Receivers (${apk.receivers.size}): ${apk.receivers.take(6).joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
            }
        }

        RexGlassCard {
            Text("Libraries, Native Libs & Endpoints", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text("Detected SDKs: ${apk.detectedDependencies.joinToString(", ").ifEmpty { "Standard Android SDK" }}", style = MaterialTheme.typography.bodySmall)
            if (apk.nativeLibraries.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Native .so: ${apk.nativeLibraries.take(10).joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
            }
            if (apk.apiEndpointsFound.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("URLs in DEX strings: ${apk.apiEndpointsFound.take(8).joinToString("\n")}", style = MaterialTheme.typography.labelSmall, color = RexElectricBlue)
            }
            if (apk.dexClassSample.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("Sample Classes: ${apk.dexClassSample.take(10).joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (apk.architectureGraph.isNotEmpty()) {
            RexGlassCard {
                Text("Recovered System Architecture (REA Map)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                apk.architectureGraph.forEach { layer ->
                    Text("• $layer", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (apk.manifestXmlPreview.isNotBlank()) {
            RexGlassCard {
                Text("Decoded AndroidManifest.xml Preview", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = apk.manifestXmlPreview.take(2400),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Button(onClick = onGoToMods, modifier = Modifier.fillMaxWidth()) {
                    Text("View Modification & Reconstruction Plan")
                }
            }
        }
    }
}

@Composable
private fun ScreenshotEvidenceSection(shots: ScreenshotAnalysisReport, onGoToMods: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RexGlassCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vision UI Extraction (${shots.screenCount} screens)", style = MaterialTheme.typography.titleLarge)
                EvidenceBadge(isVerifiedFact = false)
            }
            Spacer(Modifier.height(8.dp))
            Text(shots.appRelationshipSummary, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Text(shots.evidenceBoundaryNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        shots.screens.forEach { screen ->
            RexGlassCard {
                Text(screen.screenName, style = MaterialTheme.typography.titleMedium, color = RexElectricBlue)
                Spacer(Modifier.height(4.dp))
                Text(screen.layoutSummary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Text("Components: ${screen.components.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
                if (screen.colorTokens.isNotEmpty()) {
                    Text("Color Palette: ${screen.colorTokens.joinToString(" • ")}", style = MaterialTheme.typography.labelSmall, color = RexNeonPurple)
                }
                if (screen.inferredInteractions.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Inferred Interactions: ${screen.inferredInteractions.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Button(onClick = onGoToMods, modifier = Modifier.fillMaxWidth()) {
            Text("Inspect Reconstruction Plan & Code")
        }
    }
}

@Composable
private fun WebsiteEvidenceSection(web: WebsiteInspectionReport, onGoToMods: () -> Unit) {
    RexGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Website Inspection", style = MaterialTheme.typography.titleLarge)
            EvidenceBadge(isVerifiedFact = true)
        }
        Spacer(Modifier.height(8.dp))
        Text("Title: ${web.title} (${web.htmlByteSize} bytes)", style = MaterialTheme.typography.titleSmall, color = RexElectricBlue)
        Text("Frameworks: ${web.frameworksDetected.joinToString(", ").ifEmpty { "Vanilla HTML/CSS/JS" }}", style = MaterialTheme.typography.bodySmall)
        Text("Responsive Meta: ${web.responsiveMetaDetected} • Stylesheets: ${web.stylesheets.size} • Scripts: ${web.scripts.size}", style = MaterialTheme.typography.bodySmall)
        if (web.sourceMapsFound.isNotEmpty()) {
            Text("Source Maps: ${web.sourceMapsFound.joinToString(", ")}", style = MaterialTheme.typography.labelSmall)
        }
        if (web.publicApiReferences.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("Public Endpoints: ${web.publicApiReferences.take(8).joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = RexCyanMint)
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = onGoToMods, modifier = Modifier.fillMaxWidth()) {
            Text("View Reconstruction & Modifications")
        }
    }
}

@Composable
private fun GitHubEvidenceSection(git: GitHubInspectionReport, onGoToMods: () -> Unit) {
    RexGlassCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Repository & Archive Audit", style = MaterialTheme.typography.titleLarge)
            EvidenceBadge(isVerifiedFact = true)
        }
        Spacer(Modifier.height(8.dp))
        Text("Source: ${git.sourceLabel} (${git.defaultBranch}) • ${git.totalFiles} files", style = MaterialTheme.typography.titleSmall, color = RexElectricBlue)
        Text("Languages: ${git.languages.entries.joinToString { "${it.key} (${it.value})" }}", style = MaterialTheme.typography.bodySmall)
        Text("Dependencies: ${git.dependencies.joinToString(", ").ifEmpty { "None detected" }}", style = MaterialTheme.typography.bodySmall)
        Text("Entry Points: ${git.entryPoints.joinToString(", ").ifEmpty { "Not identified" }}", style = MaterialTheme.typography.bodySmall)
        if (git.detectedIssues.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("Static Notices:\n${git.detectedIssues.joinToString("\n")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(10.dp))
        Button(onClick = onGoToMods, modifier = Modifier.fillMaxWidth()) {
            Text("View AI Audit & Modification Plan")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModificationStudioTab(
    workspace: ActiveWorkspaceState,
    onToggleRecommendation: (String) -> Unit,
    onApplySelectedRecommendations: () -> Unit,
    onApplyCustomModification: (String) -> Unit,
    onOpenCodeWorkspace: () -> Unit
) {
    var customInstruction by remember { mutableStateOf("") }
    val report: ModificationReport? = workspace.modificationReport

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (report == null) {
            item {
                RexGlassCard {
                    Text("No Analysis Report Yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Analyze an APK, screenshot, website, or repository on the Ingest tab to generate an automatic architecture audit and modification plan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item {
                RexGlassCard(highlightAccent = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Mode 2: Custom AI Modification", style = MaterialTheme.typography.titleMedium)
                        EvidenceBadge(isVerifiedFact = false)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customInstruction,
                        onValueChange = { customInstruction = it },
                        label = { Text("Describe changes to implement in a new version") },
                        placeholder = { Text("e.g. Rebuild login screen with Material 3 dark mode and add history tab") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth().testTag("custom_mod_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Add Dark Mode", "Rebuild Login UI", "Add Search & History", "Harden Security", "Improve Animations").forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = { customInstruction = preset },
                                label = { Text(preset) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { onApplyCustomModification(customInstruction) },
                            enabled = !workspace.isBusy && customInstruction.isNotBlank(),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("apply_custom_mod_button")
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Implement Custom")
                        }
                        OutlinedButton(
                            onClick = onOpenCodeWorkspace,
                            enabled = workspace.activeFiles.isNotEmpty(),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Code (${workspace.activeFiles.size})")
                        }
                    }
                }
            }

            item {
                RexGlassCard {
                    Text("Architecture, UI, Bugs & Security Audit", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("Architecture: ${report.existingArchitecture}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text("UI & Design: ${report.uiDesignAnalysis}", style = MaterialTheme.typography.bodySmall)
                    if (report.potentialBugs.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Potential Bugs: ${report.potentialBugs.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (report.securityIssues.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Security Issues: ${report.securityIssues.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (report.performanceIssues.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Performance: ${report.performanceIssues.joinToString("; ")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                RexSectionHeader(
                    title = "Mode 1: Automatic Recommendations",
                    subtitle = "Select items to apply into a new project version",
                    trailing = {
                        Button(
                            onClick = onApplySelectedRecommendations,
                            enabled = !workspace.isBusy && report.recommendations.any { it.selected },
                            modifier = Modifier.testTag("apply_auto_mods_button")
                        ) {
                            Text("Apply Selected")
                        }
                    }
                )
            }

            items(report.recommendations, key = { it.id }) { rec ->
                RexGlassCard {
                    Row(verticalAlignment = Alignment.Top) {
                        Checkbox(
                            checked = rec.selected,
                            onCheckedChange = { onToggleRecommendation(rec.id) }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "${rec.category.label} • ${rec.affectedScreen}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(rec.title, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(4.dp))
                            Text("What: ${rec.whatChanges}", style = MaterialTheme.typography.bodySmall)
                            Text("Why: ${rec.whyChange}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (rec.affectedFiles.isNotEmpty()) {
                                Text("Files: ${rec.affectedFiles.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = RexElectricBlue)
                            }
                            Text("Result: ${rec.expectedResult}", style = MaterialTheme.typography.bodySmall, color = RexCyanMint)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BeforeAfterComparisonTab(
    workspace: ActiveWorkspaceState,
    onOpenCodeWorkspace: () -> Unit,
    onLaunchPreview: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RexGlassCard(highlightAccent = true) {
                RexSectionHeader(
                    title = "Before & After Comparison",
                    subtitle = "Original supplied evidence vs reconstructed project output",
                    icon = Icons.Filled.Compare
                )
                Spacer(Modifier.height(10.dp))

                if (workspace.uploadedScreenshotUris.isNotEmpty()) {
                    Text("Original Uploaded Screenshots", style = MaterialTheme.typography.titleSmall, color = RexElectricBlue)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        workspace.uploadedScreenshotUris.forEach { uri ->
                            AsyncImage(
                                model = uri,
                                contentDescription = "Original app screenshot",
                                modifier = Modifier
                                    .width(140.dp)
                                    .height(240.dp)
                                    .clip(RoundedCornerShape(14.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("BEFORE (Input)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(6.dp))
                            Text("Source: ${workspace.sourceType.displayName}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = workspace.apkReport?.let {
                                    "Pkg: ${it.packageName}\nClasses: ${it.dexTotalClasses}\nLayouts: ${it.resourceLayouts.size}"
                                } ?: workspace.websiteReport?.let {
                                    "Web: ${it.title}\nScripts: ${it.scripts.size}\nCSS: ${it.stylesheets.size}"
                                } ?: workspace.gitHubReport?.let {
                                    "Repo: ${it.sourceLabel}\nFiles: ${it.totalFiles}\nIssues: ${it.detectedIssues.size}"
                                } ?: workspace.screenshotReport?.let {
                                    "Screens: ${it.screenCount}\nComponents: ${it.screens.sumOf { s -> s.components.size }}"
                                } ?: "Awaiting source input",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, RexCyanMint.copy(alpha = 0.5f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("AFTER (REX v${workspace.versions.getOrNull(workspace.activeVersionIndex)?.versionNumber ?: 1})", style = MaterialTheme.typography.labelMedium, color = RexCyanMint)
                            Spacer(Modifier.height(6.dp))
                            val modifiedCount = workspace.activeFiles.count { it.isModified }
                            Text("Generated Files: ${workspace.activeFiles.size}", style = MaterialTheme.typography.bodySmall)
                            Text("Modified Files: $modifiedCount", style = MaterialTheme.typography.bodySmall)
                            Text("Status: ${workspace.jobStatus.label}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                val verSummary = workspace.versions.getOrNull(workspace.activeVersionIndex)?.summary
                if (!verSummary.isNullOrBlank()) {
                    Text("Modification Summary", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(verSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                }

                Button(
                    onClick = onLaunchPreview,
                    enabled = workspace.activeFiles.isNotEmpty() || workspace.apkReport != null || workspace.screenshotReport != null,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("launch_live_preview_button")
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Launch Interactive App Preview")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenCodeWorkspace,
                    enabled = workspace.activeFiles.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Inspect Generated Files, Diffs & Export ZIP")
                }
            }
        }
    }
}

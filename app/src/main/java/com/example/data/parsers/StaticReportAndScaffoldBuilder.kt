package com.example.data.parsers

import com.example.domain.model.ApkInspectionReport
import com.example.domain.model.GeneratedFile
import com.example.domain.model.GitHubInspectionReport
import com.example.domain.model.ModCategory
import com.example.domain.model.ModificationRecommendation
import com.example.domain.model.ModificationReport
import com.example.domain.model.ScreenshotAnalysisReport
import com.example.domain.model.SourceInputType
import com.example.domain.model.WebsiteInspectionReport
import java.util.UUID

data class StaticAnalysisBundle(
    val report: ModificationReport,
    val summary: String,
    val files: List<GeneratedFile>
)

object StaticReportAndScaffoldBuilder {

    private val kotlinKeywords = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun",
        "if", "in", "interface", "is", "null", "object", "package", "return",
        "super", "this", "throw", "true", "try", "typealias", "typeof", "val",
        "var", "when", "while"
    )

    fun buildReportAndFiles(
        projectName: String,
        sourceType: SourceInputType,
        sourceLocation: String,
        apkReport: ApkInspectionReport?,
        websiteReport: WebsiteInspectionReport?,
        gitHubReport: GitHubInspectionReport?,
        initialFiles: List<GeneratedFile>,
        screenshotReport: ScreenshotAnalysisReport? = null
    ): StaticAnalysisBundle {
        return when {
            apkReport != null -> buildForApk(projectName, apkReport, screenshotReport, initialFiles)
            screenshotReport != null -> buildForScreenshots(projectName, sourceLocation, screenshotReport, initialFiles)
            websiteReport != null -> buildForWebsite(projectName, sourceLocation, websiteReport, initialFiles)
            gitHubReport != null -> buildForRepository(projectName, sourceLocation, gitHubReport, initialFiles)
            else -> buildGeneric(projectName, sourceType, sourceLocation, initialFiles)
        }
    }

    private fun buildForApk(
        projectName: String,
        apk: ApkInspectionReport,
        screenshots: ScreenshotAnalysisReport?,
        initialFiles: List<GeneratedFile>
    ): StaticAnalysisBundle {
        val safePkg = sanitizePackageName(apk.packageName.takeIf { it.isNotBlank() && it != "Unknown" } ?: projectName)
        val pkgPath = safePkg.replace('.', '/')

        val sensitivePerms = apk.permissions.filter { perm ->
            perm.contains("CAMERA") ||
                perm.contains("RECORD_AUDIO") ||
                perm.contains("LOCATION") ||
                perm.contains("CONTACTS") ||
                perm.contains("READ_EXTERNAL_STORAGE") ||
                perm.contains("WRITE_EXTERNAL_STORAGE") ||
                perm.contains("REQUEST_INSTALL_PACKAGES") ||
                perm.contains("SYSTEM_ALERT_WINDOW")
        }
        val cleartextUrls = apk.apiEndpointsFound.filter { it.startsWith("http://", ignoreCase = true) }
        val minSdkNum = apk.minSdk.toIntOrNull()
        val targetSdkNum = apk.targetSdk.toIntOrNull()
        val hasCompose = apk.detectedDependencies.any { it.contains("Compose", ignoreCase = true) }

        val existingFeatures = buildList {
            add("Package ${apk.packageName} v${apk.versionName} (${apk.versionCode})")
            if (apk.activities.isNotEmpty()) {
                add("${apk.activities.size} Activity screen(s): ${apk.activities.take(6).joinToString(", ") { it.substringAfterLast('.') }}")
            }
            if (apk.architectureGraph.isNotEmpty()) {
                addAll(apk.architectureGraph)
            }
            if (apk.services.isNotEmpty()) {
                add("${apk.services.size} background Service(s): ${apk.services.take(4).joinToString(", ")}")
            }
            if (apk.detectedDependencies.isNotEmpty()) {
                add("Detected SDKs: ${apk.detectedDependencies.joinToString(", ")}")
            }
            if (apk.apiEndpointsFound.isNotEmpty()) {
                add("${apk.apiEndpointsFound.size} API/URL endpoint(s) recovered from DEX")
            }
            if (screenshots != null) {
                add("UI Vision fused ${screenshots.screenCount} screenshot(s): ${screenshots.screens.joinToString(", ") { it.screenName }}")
            }
        }

        val potentialBugs = buildList {
            if (minSdkNum != null && minSdkNum < 24) {
                add("Low minSdk ($minSdkNum) increases legacy compatibility branches and TLS/keystore edge cases.")
            }
            if (apk.dexTotalMethods > 65000 && apk.dexFileCount <= 1) {
                add("High method count (${apk.dexTotalMethods}) inside a single DEX file risks dex allocation limits.")
            }
            if (apk.activities.isEmpty()) {
                add("No Activity declarations decoded from AndroidManifest.xml.")
            }
        }

        val securityIssues = buildList {
            if (cleartextUrls.isNotEmpty()) {
                add("${cleartextUrls.size} cleartext http:// endpoint(s) detected in DEX strings (vulnerable to MITM unless restricted).")
            }
            if (sensitivePerms.isNotEmpty()) {
                add("Sensitive permissions declared: ${sensitivePerms.joinToString(", ") { it.substringAfterLast('.') }}.")
            }
            if (apk.services.size + apk.receivers.size > 4) {
                add("${apk.services.size} services and ${apk.receivers.size} receivers — verify android:exported attributes.")
            }
        }

        val performanceIssues = buildList {
            if (apk.nativeLibraries.size > 6) {
                add("${apk.nativeLibraries.size} native .so binaries packaged — review ABI splits to reduce APK size.")
            }
            if (apk.resourceImages.size > 35) {
                add("${apk.resourceImages.size} bitmap/drawable resources sampled — prefer VectorDrawables and WebP.")
            }
            if (apk.dexTotalClasses > 5000) {
                add("Large bytecode surface (${apk.dexTotalClasses} classes, ${apk.dexFileCount} DEX files) — ensure R8 shrinking is enabled.")
            }
        }

        val recommendations = buildList {
            if (cleartextUrls.isNotEmpty()) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.SECURITY,
                        title = "Enforce HTTPS & Network Security Config",
                        whatChanges = "Add res/xml/network_security_config.xml with cleartextTrafficPermitted=\"false\" and migrate ${cleartextUrls.size} http:// URL(s) to https://.",
                        whyChange = "Cleartext HTTP traffic exposes requests on untrusted networks and triggers Play policy warnings.",
                        affectedScreen = "Network Layer",
                        affectedFiles = listOf("app/src/main/AndroidManifest.xml", "app/src/main/res/xml/network_security_config.xml"),
                        expectedResult = "All network calls restricted to encrypted TLS connections.",
                        selected = true
                    )
                )
            }
            if (sensitivePerms.isNotEmpty()) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.SECURITY,
                        title = "Scope Runtime Permissions to Least Privilege",
                        whatChanges = "Gate ${sensitivePerms.joinToString(", ") { it.substringAfterLast('.') }} behind explicit Compose runtime permission launchers or Photo Picker.",
                        whyChange = "Improves user privacy and complies with modern Android runtime permission requirements.",
                        affectedScreen = "MainActivity",
                        affectedFiles = listOf("app/src/main/AndroidManifest.xml", "app/src/main/java/$pkgPath/MainActivity.kt"),
                        expectedResult = "Permissions requested only when the user invokes the corresponding action.",
                        selected = true
                    )
                )
            }
            add(
                ModificationRecommendation(
                    id = UUID.randomUUID().toString(),
                    category = ModCategory.UI_DESIGN,
                    title = if (screenshots != null) "Reconstruct UI with Extracted Screenshot Palette & Multi-Screen Nav" else if (hasCompose) "Modernize Material 3 Theme & Navigation" else "Reconstruct Legacy Views into Jetpack Compose",
                    whatChanges = "Build an interactive Material 3 bottom-navigation Compose app matching detected Activities and screenshot visual tokens.",
                    whyChange = "Delivers a working, responsive native UI closely aligned with the original app structure.",
                    affectedScreen = apk.activities.firstOrNull()?.substringAfterLast('.') ?: "MainScreen",
                    affectedFiles = listOf(
                        "app/src/main/java/$pkgPath/MainActivity.kt",
                        "app/src/main/java/$pkgPath/ui/theme/Theme.kt",
                        "app/src/main/java/$pkgPath/ui/InspectionOverviewScreen.kt"
                    ),
                    expectedResult = "Interactive multi-tab Jetpack Compose app ready to preview and export.",
                    selected = true
                )
            )
            if (targetSdkNum == null || targetSdkNum < 34 || (minSdkNum != null && minSdkNum < 26)) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.ARCHITECTURE,
                        title = "Target Android SDK 35 & Edge-to-Edge",
                        whatChanges = "Configure compileSdk 35, targetSdk 35, and minSdk 26 in app/build.gradle.kts with enableEdgeToEdge().",
                        whyChange = "Required for Google Play target API compliance and modern inset handling.",
                        affectedScreen = "Build Configuration",
                        affectedFiles = listOf("app/build.gradle.kts", "app/src/main/java/$pkgPath/MainActivity.kt"),
                        expectedResult = "Gradle configuration aligned with current Android platform targets.",
                        selected = false
                    )
                )
            }
        }

        val uiSummary = buildString {
            append("Decoded ${apk.resourceLayouts.size} XML layout(s) and ${apk.resourceImages.size} image asset(s). ")
            append(if (hasCompose) "Jetpack Compose symbols detected in DEX. " else "View-based / stripped UI symbols detected. ")
            if (screenshots != null) {
                append("Fused ${screenshots.screenCount} UI screenshot(s): ${screenshots.appRelationshipSummary}")
            }
        }

        val report = ModificationReport(
            existingFeatures = existingFeatures,
            existingArchitecture = "Android APK (${apk.packageName}) • minSdk ${apk.minSdk} / targetSdk ${apk.targetSdk} • " +
                "${apk.dexFileCount} DEX (${apk.dexTotalClasses} classes, ${apk.dexTotalMethods} methods) • " +
                "${apk.nativeLibraries.size} native libs.",
            uiDesignAnalysis = uiSummary,
            potentialBugs = potentialBugs,
            missingFeatures = listOf(
                "Interactive Compose navigation shell across detected screens",
                "Explicit network security configuration"
            ),
            performanceIssues = performanceIssues,
            securityIssues = securityIssues,
            recommendations = recommendations,
            reconstructionSteps = listOf(
                "Review recovered DEX architecture layers & decoded AndroidManifest.xml.",
                "Test the interactive reconstructed UI in Live Preview (Before / After tab).",
                "Export the complete Android Studio + GitHub Actions ZIP to compile the rebuilt APK."
            )
        )

        val generatedFiles = buildApkScaffoldFiles(apk, screenshots, safePkg, pkgPath, cleartextUrls, report, initialFiles)
        val combinedLabel = if (screenshots != null) "APK + ${screenshots.screenCount} screenshot(s)" else "APK"
        val summary = "Reverse engineered $combinedLabel for ${apk.packageName} (${apk.dexTotalClasses} classes, ${generatedFiles.size} files)."
        return StaticAnalysisBundle(report = report, summary = summary, files = generatedFiles)
    }

    private fun buildForScreenshots(
        projectName: String,
        sourceLocation: String,
        shots: ScreenshotAnalysisReport,
        initialFiles: List<GeneratedFile>
    ): StaticAnalysisBundle {
        val safePkg = sanitizePackageName(projectName.ifBlank { "rex_vision_app" })
        val pkgPath = safePkg.replace('.', '/')
        val palette = extractThemePalette(shots)

        val recommendations = listOf(
            ModificationRecommendation(
                id = UUID.randomUUID().toString(),
                category = ModCategory.UI_DESIGN,
                title = "Build Material 3 Theme from Extracted Pixel Tokens",
                whatChanges = "Configure primary ${palette.primaryHex}, background ${palette.backgroundHex}, and surface ${palette.surfaceHex} in Theme.kt.",
                whyChange = "Matches the uploaded UI screenshots accurately.",
                affectedScreen = "All Screens",
                affectedFiles = listOf("app/src/main/java/$pkgPath/ui/theme/Theme.kt"),
                expectedResult = "Consistent palette across dark/light screens.",
                selected = true
            ),
            ModificationRecommendation(
                id = UUID.randomUUID().toString(),
                category = ModCategory.FEATURE,
                title = "Wire ${shots.screenCount}-Screen Compose Navigation",
                whatChanges = "Create interactive NavigationBar tabs for ${shots.screens.joinToString(", ") { it.screenName }}.",
                whyChange = "Lets you switch screens immediately in Live Preview and Android Studio.",
                affectedScreen = "MainActivity",
                affectedFiles = listOf("app/src/main/java/$pkgPath/MainActivity.kt"),
                expectedResult = "Interactive multi-screen prototype.",
                selected = true
            )
        )

        val report = ModificationReport(
            existingFeatures = shots.screens.map { "${it.screenName}: ${it.components.joinToString(", ")}" },
            existingArchitecture = "UI Vision Reconstruction (${shots.screenCount} screen(s) from $sourceLocation)",
            uiDesignAnalysis = shots.appRelationshipSummary,
            potentialBugs = emptyList(),
            missingFeatures = listOf("Attach target APK to bind real DEX endpoints & manifest permissions"),
            performanceIssues = emptyList(),
            securityIssues = emptyList(),
            recommendations = recommendations,
            reconstructionSteps = shots.reconstructionPlan.ifEmpty {
                listOf("Launch Live App Preview to test the multi-screen layout.", "Export Android Studio ZIP.")
            }
        )

        val syntheticApk = ApkInspectionReport(
            fileName = sourceLocation,
            packageName = safePkg,
            versionName = "1.0.0",
            versionCode = "1",
            minSdk = "26",
            targetSdk = "35",
            activities = shots.screens.map { "$safePkg.${sanitizeClassName(it.screenName)}Activity" }
        )
        val files = buildApkScaffoldFiles(syntheticApk, shots, safePkg, pkgPath, emptyList(), report, initialFiles)
        return StaticAnalysisBundle(
            report = report,
            summary = "Extracted ${shots.screenCount} UI screen(s) & generated ${files.size} Compose files.",
            files = files
        )
    }

    private fun buildApkScaffoldFiles(
        apk: ApkInspectionReport,
        screenshots: ScreenshotAnalysisReport?,
        safePkg: String,
        pkgPath: String,
        cleartextUrls: List<String>,
        report: ModificationReport,
        initialFiles: List<GeneratedFile>
    ): List<GeneratedFile> {
        val palette = extractThemePalette(screenshots)
        val cleanPermissions = apk.permissions.take(15).joinToString("\n") { perm ->
            "    <uses-permission android:name=\"$perm\" />"
        }
        val appLabel = escapeXml(apk.packageName.substringAfterLast('.').ifBlank { "ReconstructedApp" })
        val manifestContent = buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("""<manifest xmlns:android="http://schemas.android.com/apk/res/android">""")
            if (cleanPermissions.isNotBlank()) {
                appendLine(cleanPermissions)
            }
            appendLine("""    <application""")
            appendLine("""        android:allowBackup="false"""")
            if (cleartextUrls.isNotEmpty()) {
                appendLine("""        android:networkSecurityConfig="@xml/network_security_config"""")
            }
            appendLine("""        android:label="$appLabel"""")
            appendLine("""        android:supportsRtl="true">""")
            appendLine("""        <activity""")
            appendLine("""            android:name=".MainActivity"""")
            appendLine("""            android:exported="true">""")
            appendLine("""            <intent-filter>""")
            appendLine("""                <action android:name="android.intent.action.MAIN" />""")
            appendLine("""                <category android:name="android.intent.category.LAUNCHER" />""")
            appendLine("""            </intent-filter>""")
            appendLine("""        </activity>""")
            appendLine("""    </application>""")
            appendLine("""</manifest>""")
        }

        val gradleContent = """
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "$safePkg"
    compileSdk = 35

    defaultConfig {
        applicationId = "$safePkg"
        minSdk = ${(apk.minSdk.toIntOrNull() ?: 26).coerceAtLeast(24)}
        targetSdk = 35
        versionCode = ${apk.versionCode.toIntOrNull() ?: 1}
        versionName = "${apk.versionName.takeIf { it != "Unknown" } ?: "1.0.0"}"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.02.00"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
}
""".trimIndent()

        val themeContent = """
package $safePkg.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Extracted palette from UI screenshots & design tokens
private val DarkColors = darkColorScheme(
    primary = Color(${palette.primaryLongHex}),
    secondary = Color(${palette.secondaryLongHex}),
    background = Color(${palette.backgroundLongHex}),
    surface = Color(${palette.surfaceLongHex})
)

private val LightColors = lightColorScheme(
    primary = Color(${palette.primaryLongHex}),
    secondary = Color(${palette.secondaryLongHex})
)

@Composable
fun ReconstructedAppTheme(
    darkTheme: Boolean = ${palette.preferDark},
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
""".trimIndent()

        val screenTitles = buildList {
            screenshots?.screens?.forEach { add(it.screenName) }
            apk.activities.forEach { act ->
                val short = act.substringAfterLast('.').removeSuffix("Activity").ifBlank { "Main" }
                if (none { it.equals(short, ignoreCase = true) }) add(short)
            }
            if (isEmpty()) {
                add("Home")
                add("Explore")
                add("Settings")
            }
        }.take(5)

        val screenLiterals = screenTitles.joinToString(", ") { "\"${escapeKotlin(it)}\"" }
        val endpointsLiteral = apk.apiEndpointsFound.take(8).joinToString(", ") { "\"${escapeKotlin(it)}\"" }
        val layersLiteral = apk.architectureGraph.take(6).joinToString(", ") { "\"${escapeKotlin(it)}\"" }

        val screenContent = """
package $safePkg.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun InspectionOverviewScreen(
    activeTabTitle: String,
    modifier: Modifier = Modifier
) {
    var search by remember { mutableStateOf("") }
    var actionCount by remember { mutableStateOf(0) }
    val endpoints = remember { listOf($endpointsLiteral) }
    val architectureLayers = remember { listOf($layersLiteral) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "${escapeKotlin(appLabel)} • ${'$'}activeTabTitle",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Package ${escapeKotlin(apk.packageName)} v${escapeKotlin(apk.versionName)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { actionCount++ }) {
                        Text("Trigger ${'$'}activeTabTitle Action (${'$'}actionCount)")
                    }
                }
            }
        }
        item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Filter modules or endpoints") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        items(architectureLayers.filter { search.isBlank() || it.contains(search, true) }) { layer ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(text = layer, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (endpoints.isNotEmpty()) {
            items(endpoints.filter { search.isBlank() || it.contains(search, true) }) { url ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("Recovered Endpoint", style = MaterialTheme.typography.labelSmall)
                        Text(text = url, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
""".trimIndent()

        val mainActivityContent = """
package $safePkg

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import $safePkg.ui.InspectionOverviewScreen
import $safePkg.ui.theme.ReconstructedAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ReconstructedAppTheme {
                AppShell()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppShell() {
    val tabs = remember { listOf($screenLiterals) }
    var selectedTab by remember { mutableIntStateOf(0) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(title = { Text("${escapeKotlin(appLabel)}") })
        },
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { idx, label ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(Icons.Filled.Apps, contentDescription = label) },
                        label = { Text(label.take(12), maxLines = 1) }
                    )
                }
            }
        }
    ) { innerPadding ->
        InspectionOverviewScreen(
            activeTabTitle = tabs.getOrElse(selectedTab) { "Home" },
            modifier = Modifier.padding(innerPadding)
        )
    }
}
""".trimIndent()

        val reportMd = buildMarkdownReport(
            title = apk.packageName,
            subtitle = "APK + UI On-Device Inspection (${apk.fileName})",
            report = report
        )

        val result = mutableListOf(
            GeneratedFile("TECHNICAL_REPORT.md", "markdown", reportMd),
            GeneratedFile("app/build.gradle.kts", "kotlin", gradleContent),
            GeneratedFile("app/src/main/AndroidManifest.xml", "xml", manifestContent),
            GeneratedFile("app/src/main/java/$pkgPath/MainActivity.kt", "kotlin", mainActivityContent),
            GeneratedFile("app/src/main/java/$pkgPath/ui/theme/Theme.kt", "kotlin", themeContent),
            GeneratedFile("app/src/main/java/$pkgPath/ui/InspectionOverviewScreen.kt", "kotlin", screenContent)
        )
        if (cleartextUrls.isNotEmpty()) {
            result.add(
                GeneratedFile(
                    path = "app/src/main/res/xml/network_security_config.xml",
                    language = "xml",
                    content = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <network-security-config>
                            <base-config cleartextTrafficPermitted="false" />
                        </network-security-config>
                    """.trimIndent()
                )
            )
        }
        return result + initialFiles.filter { existing -> result.none { it.path == existing.path } }
    }

    private fun buildForWebsite(
        projectName: String,
        sourceLocation: String,
        web: WebsiteInspectionReport,
        initialFiles: List<GeneratedFile>
    ): StaticAnalysisBundle {
        val cleartextApis = web.publicApiReferences.filter { it.startsWith("http://", ignoreCase = true) }
        val recommendations = buildList {
            if (!web.responsiveMetaDetected) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.UI_DESIGN,
                        title = "Add Responsive Viewport Meta Tag",
                        whatChanges = "Insert <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\"> into index.html.",
                        whyChange = "Without a viewport meta tag, mobile browsers render desktop layouts zoomed out.",
                        affectedScreen = "index.html",
                        affectedFiles = listOf("web/index.html"),
                        expectedResult = "Mobile-responsive rendering across handheld and tablet viewports.",
                        selected = true
                    )
                )
            }
            if (web.sourceMapsFound.isNotEmpty()) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.SECURITY,
                        title = "Restrict Public Source Maps in Production",
                        whatChanges = "Exclude ${web.sourceMapsFound.size} .map reference(s) from public production bundles.",
                        whyChange = "Exposed source maps reveal unminified internal code paths.",
                        affectedScreen = "Build Pipeline",
                        affectedFiles = listOf("TECHNICAL_REPORT.md"),
                        expectedResult = "Reduced client bundle leakage.",
                        selected = true
                    )
                )
            }
            if (cleartextApis.isNotEmpty()) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.SECURITY,
                        title = "Upgrade HTTP API References to HTTPS",
                        whatChanges = "Switch ${cleartextApis.size} cleartext endpoint(s) to HTTPS.",
                        whyChange = "Prevents mixed-content blocking in modern browsers.",
                        affectedScreen = "Network Layer",
                        affectedFiles = listOf("web/index.html"),
                        expectedResult = "Zero mixed-content browser warnings.",
                        selected = true
                    )
                )
            }
            add(
                ModificationRecommendation(
                    id = UUID.randomUUID().toString(),
                    category = ModCategory.ENHANCEMENT,
                    title = "Generate Native Android Companion Scaffold",
                    whatChanges = "Wrap detected navigation routes (${web.navigationLinks.size}) into Jetpack Compose Material 3 cards.",
                    whyChange = "Allows rapid native Android prototyping from parsed web metadata.",
                    affectedScreen = "MainActivity",
                    affectedFiles = listOf("app/src/main/java/com/rexgenerated/web/MainActivity.kt"),
                    expectedResult = "Starter Compose screen reflecting site title & routes.",
                    selected = true
                )
            )
        }

        val report = ModificationReport(
            existingFeatures = listOf(
                "Title: ${web.title} (${web.htmlByteSize} bytes)",
                "Frameworks: ${web.frameworksDetected.ifEmpty { listOf("HTML/CSS/JS") }.joinToString(", ")}",
                "Stylesheets: ${web.stylesheets.size}, Scripts: ${web.scripts.size}, Links: ${web.navigationLinks.size}"
            ),
            existingArchitecture = "Web Frontend ($sourceLocation) using ${web.frameworksDetected.ifEmpty { listOf("Standard DOM") }.joinToString(", ")}.",
            uiDesignAnalysis = "Responsive viewport meta detected: ${web.responsiveMetaDetected}. ${web.publicAssets.size} public asset(s) referenced.",
            potentialBugs = if (!web.responsiveMetaDetected) listOf("Missing responsive viewport meta tag in document head.") else emptyList(),
            missingFeatures = listOf("Native mobile navigation scaffold"),
            performanceIssues = if (web.scripts.size > 12) listOf("${web.scripts.size} external script tags may delay First Contentful Paint.") else emptyList(),
            securityIssues = buildList {
                if (web.sourceMapsFound.isNotEmpty()) add("Public source maps discovered: ${web.sourceMapsFound.joinToString(", ")}")
                if (cleartextApis.isNotEmpty()) add("Cleartext http:// API references: ${cleartextApis.joinToString(", ")}")
            },
            recommendations = recommendations,
            reconstructionSteps = listOf(
                "Inspect extracted/index.html and public API references.",
                "Apply selected responsive/security improvements.",
                "Export the generated starter project."
            )
        )

        val reportMd = buildMarkdownReport(
            title = web.title.ifBlank { projectName },
            subtitle = "Website On-Device Inspection ($sourceLocation)",
            report = report
        )
        val composeCompanion = """
package com.rexgenerated.web

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    Column(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${escapeKotlin(web.title.ifBlank { projectName })}", style = MaterialTheme.typography.headlineSmall)
                        Text("Source: ${escapeKotlin(sourceLocation)}", style = MaterialTheme.typography.bodySmall)
                        Text("Detected stack: ${escapeKotlin(web.frameworksDetected.ifEmpty { listOf("HTML/CSS/JS") }.joinToString(", "))}")
                    }
                }
            }
        }
    }
}
""".trimIndent()

        val generated = listOf(
            GeneratedFile("TECHNICAL_REPORT.md", "markdown", reportMd),
            GeneratedFile("app/src/main/java/com/rexgenerated/web/MainActivity.kt", "kotlin", composeCompanion)
        ) + initialFiles
        return StaticAnalysisBundle(
            report = report,
            summary = "On-device HTML/web analysis completed for ${web.title.ifBlank { projectName }} (${generated.size} files).",
            files = generated
        )
    }

    private fun buildForRepository(
        projectName: String,
        sourceLocation: String,
        git: GitHubInspectionReport,
        initialFiles: List<GeneratedFile>
    ): StaticAnalysisBundle {
        val recommendations = buildList {
            if (git.detectedIssues.isNotEmpty()) {
                add(
                    ModificationRecommendation(
                        id = UUID.randomUUID().toString(),
                        category = ModCategory.SECURITY,
                        title = "Resolve Repository Static Warnings",
                        whatChanges = "Address ${git.detectedIssues.size} static warning(s): ${git.detectedIssues.take(3).joinToString("; ")}.",
                        whyChange = "Eliminates hardcoded config or packaging issues before release builds.",
                        affectedScreen = "Repository Root",
                        affectedFiles = git.buildConfigs.ifEmpty { listOf("TECHNICAL_REPORT.md") },
                        expectedResult = "Clean static audit across repository files.",
                        selected = true
                    )
                )
            }
            add(
                ModificationRecommendation(
                    id = UUID.randomUUID().toString(),
                    category = ModCategory.ARCHITECTURE,
                    title = "Document Build Entry Points & Dependencies",
                    whatChanges = "Generate structured TECHNICAL_REPORT.md mapping ${git.entryPoints.size} entry point(s) and ${git.dependencies.size} dependency cue(s).",
                    whyChange = "Speeds up onboarding and refactoring across modules.",
                    affectedScreen = "Architecture",
                    affectedFiles = listOf("TECHNICAL_REPORT.md"),
                    expectedResult = "Clear dependency & module map.",
                    selected = true
                )
            )
        }

        val report = ModificationReport(
            existingFeatures = listOf(
                "Source: ${git.sourceLabel} (branch ${git.defaultBranch}, ${git.totalFiles} files)",
                "Languages: ${git.languages.entries.joinToString { "${it.key}: ${it.value}" }}",
                "Entry points: ${git.entryPoints.ifEmpty { listOf("None indexed") }.joinToString(", ")}"
            ),
            existingArchitecture = "Repository $projectName (${git.totalFiles} files) • Build configs: ${git.buildConfigs.ifEmpty { listOf("None") }.joinToString(", ")}.",
            uiDesignAnalysis = "Imported ${initialFiles.size} text source file(s) for inspection and diffing.",
            potentialBugs = emptyList(),
            missingFeatures = emptyList(),
            performanceIssues = emptyList(),
            securityIssues = git.detectedIssues,
            recommendations = recommendations,
            reconstructionSteps = listOf(
                "Inspect imported source files in Studio tab.",
                "Review TECHNICAL_REPORT.md and apply improvements or export ZIP."
            )
        )

        val reportMd = buildMarkdownReport(
            title = projectName,
            subtitle = "Repository / Archive Audit ($sourceLocation)",
            report = report
        )
        val files = listOf(GeneratedFile("TECHNICAL_REPORT.md", "markdown", reportMd)) + initialFiles
        return StaticAnalysisBundle(
            report = report,
            summary = "On-device repository audit completed for $projectName (${files.size} files).",
            files = files
        )
    }

    private fun buildGeneric(
        projectName: String,
        sourceType: SourceInputType,
        sourceLocation: String,
        initialFiles: List<GeneratedFile>
    ): StaticAnalysisBundle {
        val report = ModificationReport(
            existingFeatures = listOf("Source: ${sourceType.displayName} ($sourceLocation)"),
            existingArchitecture = "On-device inspection for $projectName (${initialFiles.size} file(s)).",
            uiDesignAnalysis = "Prepared extracted source files for manual editing and export.",
            recommendations = listOf(
                ModificationRecommendation(
                    id = UUID.randomUUID().toString(),
                    category = ModCategory.ENHANCEMENT,
                    title = "Add Architecture Summary",
                    whatChanges = "Annotate TECHNICAL_REPORT.md with source overview.",
                    whyChange = "Keeps version snapshots documented.",
                    affectedScreen = "Documentation",
                    affectedFiles = listOf("TECHNICAL_REPORT.md"),
                    expectedResult = "Documented workspace snapshot.",
                    selected = true
                )
            ),
            reconstructionSteps = listOf("Inspect files in Studio tab and export ZIP.")
        )
        val files = listOf(
            GeneratedFile("TECHNICAL_REPORT.md", "markdown", buildMarkdownReport(projectName, sourceLocation, report))
        ) + initialFiles
        return StaticAnalysisBundle(
            report = report,
            summary = "On-device inspection completed for $projectName (${files.size} files).",
            files = files
        )
    }

    fun applyStaticModification(
        projectName: String,
        instructions: String,
        existingFiles: List<GeneratedFile>
    ): Pair<String, List<GeneratedFile>> {
        val lower = instructions.lowercase()
        val updated = existingFiles.map { file ->
            when {
                file.path == "TECHNICAL_REPORT.md" -> {
                    val addition = buildString {
                        append(file.content.trimEnd())
                        appendLine()
                        appendLine()
                        appendLine("## Applied Modification")
                        appendLine("- Instruction: ${instructions.trim()}")
                    }
                    file.copy(
                        content = addition,
                        isModified = true,
                        previousContent = file.content
                    )
                }

                file.path.endsWith("Theme.kt") && (lower.contains("dark") || lower.contains("theme") || lower.contains("ui")) -> {
                    val newContent = file.content.replace(
                        "darkTheme: Boolean = false",
                        "darkTheme: Boolean = true"
                    ).let {
                        if (it == file.content) {
                            "$it\n// Applied theme update: ${instructions.trim().take(80)}"
                        } else it
                    }
                    file.copy(
                        content = newContent,
                        isModified = newContent != file.content,
                        previousContent = file.content
                    )
                }

                file.path.endsWith("AndroidManifest.xml") && (lower.contains("https") || lower.contains("security") || lower.contains("harden") || lower.contains("cleartext")) -> {
                    var newContent = file.content
                    if (!newContent.contains("networkSecurityConfig")) {
                        newContent = newContent.replace(
                            "android:allowBackup=\"false\"",
                            "android:allowBackup=\"false\"\n        android:networkSecurityConfig=\"@xml/network_security_config\""
                        )
                    }
                    if (!newContent.contains("usesCleartextTraffic")) {
                        newContent = newContent.replace(
                            "android:allowBackup=\"false\"",
                            "android:allowBackup=\"false\"\n        android:usesCleartextTraffic=\"false\""
                        )
                    }
                    file.copy(
                        content = newContent,
                        isModified = newContent != file.content,
                        previousContent = file.content
                    )
                }

                file.path.endsWith("MainActivity.kt") -> {
                    val marker = "// REX Modification applied: ${instructions.trim().lineSequence().firstOrNull().orEmpty().take(90)}"
                    val newContent = if (!file.content.contains(marker)) {
                        "${file.content.trimEnd()}\n\n$marker\n"
                    } else file.content
                    file.copy(
                        content = newContent,
                        isModified = newContent != file.content,
                        previousContent = file.content
                    )
                }

                else -> file.copy(isModified = false, previousContent = file.content)
            }
        }.toMutableList()

        if ((lower.contains("https") || lower.contains("security") || lower.contains("harden")) &&
            updated.none { it.path == "app/src/main/res/xml/network_security_config.xml" }
        ) {
            updated.add(
                GeneratedFile(
                    path = "app/src/main/res/xml/network_security_config.xml",
                    language = "xml",
                    content = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <network-security-config>
                            <base-config cleartextTrafficPermitted="false" />
                        </network-security-config>
                    """.trimIndent(),
                    isModified = true,
                    previousContent = null
                )
            )
        }

        val modCount = updated.count { it.isModified }
        val summary = "Applied on-device modification to $projectName ($modCount file(s) updated)."
        return summary to updated
    }

    private data class ExtractedPalette(
        val backgroundHex: String,
        val primaryHex: String,
        val surfaceHex: String,
        val backgroundLongHex: String,
        val primaryLongHex: String,
        val secondaryLongHex: String,
        val surfaceLongHex: String,
        val preferDark: Boolean
    )

    private fun extractThemePalette(screenshots: ScreenshotAnalysisReport?): ExtractedPalette {
        val tokens = screenshots?.screens
            ?.flatMap { it.colorTokens }
            ?.mapNotNull { normalizeHex(it) }
            .orEmpty()
        val bg = tokens.getOrNull(0) ?: "#070B14"
        val primary = tokens.getOrNull(1) ?: "#38BDF8"
        val surface = tokens.getOrNull(2) ?: "#0F172A"
        val secondary = tokens.getOrNull(3) ?: "#A855F7"
        val preferDark = screenshots?.screens?.any {
            it.typographyNotes.contains("Dark", ignoreCase = true)
        } ?: true
        return ExtractedPalette(
            backgroundHex = bg,
            primaryHex = primary,
            surfaceHex = surface,
            backgroundLongHex = "0xFF${bg.removePrefix("#")}",
            primaryLongHex = "0xFF${primary.removePrefix("#")}",
            secondaryLongHex = "0xFF${secondary.removePrefix("#")}",
            surfaceLongHex = "0xFF${surface.removePrefix("#")}",
            preferDark = preferDark
        )
    }

    private fun normalizeHex(raw: String): String? {
        val cleaned = raw.trim().removePrefix("#").uppercase()
        return when (cleaned.length) {
            6 if cleaned.all { it in '0'..'9' || it in 'A'..'F' } -> "#$cleaned"
            8 if cleaned.all { it in '0'..'9' || it in 'A'..'F' } -> "#${cleaned.takeLast(6)}"
            else -> null
        }
    }

    private fun buildMarkdownReport(
        title: String,
        subtitle: String,
        report: ModificationReport
    ): String = buildString {
        appendLine("# REX AI Technical Reverse Engineering Report — $title")
        appendLine("_${subtitle}_")
        appendLine()
        appendLine("## Architecture")
        appendLine(report.existingArchitecture)
        appendLine()
        appendLine("## UI & Design Analysis")
        appendLine(report.uiDesignAnalysis)
        appendLine()
        if (report.existingFeatures.isNotEmpty()) {
            appendLine("## Observed Facts & Components")
            report.existingFeatures.forEach { appendLine("- $it") }
            appendLine()
        }
        if (report.securityIssues.isNotEmpty()) {
            appendLine("## Security Findings")
            report.securityIssues.forEach { appendLine("- $it") }
            appendLine()
        }
        if (report.potentialBugs.isNotEmpty()) {
            appendLine("## Potential Bugs & Compatibility")
            report.potentialBugs.forEach { appendLine("- $it") }
            appendLine()
        }
        if (report.performanceIssues.isNotEmpty()) {
            appendLine("## Performance Notes")
            report.performanceIssues.forEach { appendLine("- $it") }
            appendLine()
        }
        if (report.recommendations.isNotEmpty()) {
            appendLine("## Actionable Recommendations")
            report.recommendations.forEachIndexed { i, rec ->
                appendLine("${i + 1}. **[${rec.category.label}] ${rec.title}**")
                appendLine("   - Change: ${rec.whatChanges}")
                appendLine("   - Why: ${rec.whyChange}")
            }
        }
    }

    internal fun sanitizePackageName(raw: String): String {
        val parts = raw.lowercase()
            .split('.', '-', ' ', '_', '/', ':')
            .map { part ->
                val cleaned = part.filter { it in 'a'..'z' || it in '0'..'9' }
                when {
                    cleaned.isEmpty() -> ""
                    cleaned.first().isDigit() -> "app$cleaned"
                    cleaned in kotlinKeywords -> "${cleaned}app"
                    else -> cleaned
                }
            }
            .filter { it.isNotEmpty() }
        return when {
            parts.size >= 2 -> parts.take(4).joinToString(".")
            parts.size == 1 -> "com.rexgenerated.${parts.first()}"
            else -> "com.rexgenerated.app"
        }
    }

    private fun sanitizeClassName(raw: String): String {
        val cleaned = raw.filter { it.isLetterOrDigit() }
        return cleaned.replaceFirstChar { it.uppercase() }.ifBlank { "Main" }
    }

    private fun escapeKotlin(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")

    private fun escapeXml(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}

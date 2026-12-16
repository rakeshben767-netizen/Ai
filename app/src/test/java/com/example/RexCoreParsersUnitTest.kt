package com.example

import com.example.data.parsers.DiffAndZipExporter
import com.example.data.parsers.StaticReportAndScaffoldBuilder
import com.example.data.parsers.WebsiteAnalyzer
import com.example.domain.model.ApkInspectionReport
import com.example.domain.model.DiffLineType
import com.example.domain.model.GeneratedFile
import com.example.domain.model.ModCategory
import com.example.domain.model.ScreenVisionItem
import com.example.domain.model.ScreenshotAnalysisReport
import com.example.domain.model.SourceInputType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RexCoreParsersUnitTest {

    @Test
    fun `computeLineDiff detects added and removed lines accurately`() {
        val oldText = "package com.example\nval a = 1\nval b = 2"
        val newText = "package com.example\nval a = 42\nval b = 2\nval c = 3"
        val diff = DiffAndZipExporter.computeLineDiff(oldText, newText)

        assertTrue(diff.any { it.type == DiffLineType.REMOVED && it.text == "val a = 1" })
        assertTrue(diff.any { it.type == DiffLineType.ADDED && it.text == "val a = 42" })
        assertTrue(diff.any { it.type == DiffLineType.ADDED && it.text == "val c = 3" })
        assertTrue(diff.any { it.type == DiffLineType.CONTEXT && it.text == "package com.example" })
    }

    @Test
    fun `website raw html analyzer extracts title frameworks and api references`() = runBlocking {
        val html = """
            <!doctype html>
            <html>
              <head>
                <title>Cyber Lab</title>
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <link rel="stylesheet" href="/assets/tailwind.css">
                <script src="/assets/app.js"></script>
              </head>
              <body>
                <div id="root">React App</div>
                <a href="/docs">Docs</a>
                <script>fetch("https://api.example.com/api/v1/projects");</script>
              </body>
            </html>
        """.trimIndent()

        val report = WebsiteAnalyzer().analyzeRawHtml("Cyber Lab", html).getOrThrow()
        assertEquals("Cyber Lab", report.title)
        assertTrue(report.responsiveMetaDetected)
        assertTrue(report.frameworksDetected.contains("React"))
        assertTrue(report.frameworksDetected.contains("Tailwind CSS"))
        assertTrue(report.publicApiReferences.any { it.contains("api.example.com/api/v1/projects") })
        assertTrue(report.navigationLinks.any { it.contains("/docs") })
    }

    @Test
    fun `static report and scaffold builder produces apk audit recommendations and kotlin files`() {
        val apk = ApkInspectionReport(
            fileName = "demo-sample.apk",
            fileSizeBytes = 204800L,
            sha256 = "0123456789abcdef0123456789abcdef",
            isValidZipApk = true,
            packageName = "com.demo.class",
            versionName = "1.2.0",
            versionCode = "12",
            minSdk = "21",
            targetSdk = "33",
            permissions = listOf("android.permission.INTERNET", "android.permission.CAMERA"),
            activities = listOf("com.demo.MainActivity", "com.demo.SettingsActivity"),
            dexFileCount = 1,
            dexTotalClasses = 420,
            dexTotalMethods = 3100,
            detectedDependencies = listOf("OkHttp", "Retrofit"),
            apiEndpointsFound = listOf("http://legacy.demo.internal/v1/feed"),
            architectureGraph = listOf("UI Layer: MainActivity, SettingsActivity", "Network Layer: OkHttp -> 1 endpoint(s)"),
            manifestXmlPreview = "<manifest package=\"com.demo.class\"/>"
        )
        val shots = ScreenshotAnalysisReport(
            screenCount = 1,
            appRelationshipSummary = "Dark dashboard layout",
            screens = listOf(
                ScreenVisionItem(
                    screenName = "FeedHome",
                    layoutSummary = "1080x2400 Portrait Dark surface",
                    components = listOf("TopAppBar", "Card List"),
                    colorTokens = listOf("#112233", "#FF5500", "#1E293B"),
                    typographyNotes = "Dark surface contrast"
                )
            )
        )

        val bundle = StaticReportAndScaffoldBuilder.buildReportAndFiles(
            projectName = apk.packageName,
            sourceType = SourceInputType.APK_WITH_SCREENSHOTS,
            sourceLocation = apk.fileName,
            apkReport = apk,
            websiteReport = null,
            gitHubReport = null,
            initialFiles = listOf(GeneratedFile("extracted/AndroidManifest.xml", "xml", apk.manifestXmlPreview)),
            screenshotReport = shots
        )

        assertTrue(bundle.report.securityIssues.any { it.contains("http://", ignoreCase = true) })
        assertTrue(bundle.report.securityIssues.any { it.contains("CAMERA") })
        assertTrue(bundle.report.recommendations.any { it.category == ModCategory.SECURITY })
        assertTrue(bundle.files.any { it.path == "TECHNICAL_REPORT.md" })
        val themeFile = bundle.files.first { it.path.endsWith("Theme.kt") }
        assertTrue(themeFile.content.contains("0xFFFF5500"))
        assertTrue(themeFile.content.contains("0xFF112233"))
        val mainActivity = bundle.files.first { it.path.endsWith("MainActivity.kt") }
        assertTrue(mainActivity.content.contains("FeedHome"))
        assertTrue(bundle.files.any { it.path == "app/src/main/res/xml/network_security_config.xml" })
        assertTrue(bundle.files.any { it.path == "extracted/AndroidManifest.xml" })
        assertEquals("com.demo.classapp", StaticReportAndScaffoldBuilder.sanitizePackageName("com.demo.class"))

        val (_, modifiedFiles) = StaticReportAndScaffoldBuilder.applyStaticModification(
            projectName = apk.packageName,
            instructions = "Harden security and enforce HTTPS",
            existingFiles = bundle.files
        )
        assertTrue(modifiedFiles.any { it.path == "app/src/main/AndroidManifest.xml" && it.isModified })
    }
}

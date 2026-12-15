package com.example.data.parsers

import android.content.Context
import android.net.Uri
import com.example.domain.model.DiffLine
import com.example.domain.model.DiffLineType
import com.example.domain.model.GeneratedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object DiffAndZipExporter {

    /**
     * Computes a real LCS line-by-line diff between oldText and newText.
     */
    fun computeLineDiff(oldText: String, newText: String): List<DiffLine> {
        val oldLines = if (oldText.isEmpty()) emptyList() else oldText.lines()
        val newLines = if (newText.isEmpty()) emptyList() else newText.lines()

        // Guard memory on very large files by capping LCS matrix at 350 lines per side
        if (oldLines.size > 350 || newLines.size > 350) {
            val result = mutableListOf<DiffLine>()
            oldLines.forEachIndexed { idx, line ->
                if (idx >= newLines.size || newLines[idx] != line) {
                    result.add(DiffLine(DiffLineType.REMOVED, idx + 1, null, line))
                } else {
                    result.add(DiffLine(DiffLineType.CONTEXT, idx + 1, idx + 1, line))
                }
            }
            if (newLines.size > oldLines.size) {
                for (i in oldLines.size until newLines.size) {
                    result.add(DiffLine(DiffLineType.ADDED, null, i + 1, newLines[i]))
                }
            }
            return result
        }

        val m = oldLines.size
        val n = newLines.size
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in m - 1 downTo 0) {
            for (j in n - 1 downTo 0) {
                dp[i][j] = if (oldLines[i] == newLines[j]) {
                    dp[i + 1][j + 1] + 1
                } else {
                    maxOf(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < m && j < n) {
            when {
                oldLines[i] == newLines[j] -> {
                    out.add(DiffLine(DiffLineType.CONTEXT, i + 1, j + 1, oldLines[i]))
                    i++
                    j++
                }
                dp[i + 1][j] >= dp[i][j + 1] -> {
                    out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, oldLines[i]))
                    i++
                }
                else -> {
                    out.add(DiffLine(DiffLineType.ADDED, null, j + 1, newLines[j]))
                    j++
                }
            }
        }
        while (i < m) {
            out.add(DiffLine(DiffLineType.REMOVED, i + 1, null, oldLines[i]))
            i++
        }
        while (j < n) {
            out.add(DiffLine(DiffLineType.ADDED, null, j + 1, newLines[j]))
            j++
        }
        return out
    }

    /**
     * Packages generated files (ensuring Gradle Kotlin DSL wrapper files are included
     * when exporting an Android Studio project) into a real ZIP archive at destinationUri.
     */
    suspend fun exportProjectZip(
        context: Context,
        destinationUri: Uri,
        projectName: String,
        files: List<GeneratedFile>
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            val safeName = projectName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "RexGeneratedApp" }
            val allFiles = ensureGradleProjectScaffold(safeName, files)
            val seenPaths = hashSetOf<String>()

            context.contentResolver.openOutputStream(destinationUri)?.use { outStream ->
                ZipOutputStream(outStream).use { zos ->
                    allFiles.forEach { file ->
                        val entryPath = file.path.trimStart('/')
                        if (entryPath.isNotBlank() && seenPaths.add(entryPath)) {
                            zos.putNextEntry(ZipEntry("$safeName/$entryPath"))
                            zos.write(file.content.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                        }
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open output stream for ZIP export."))

            Result.success(seenPaths.size)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun ensureGradleProjectScaffold(
        projectName: String,
        files: List<GeneratedFile>
    ): List<GeneratedFile> {
        val hasSettings = files.any { it.path.endsWith("settings.gradle.kts") }
        val hasAppBuild = files.any { it.path.endsWith("app/build.gradle.kts") }
        val result = files.toMutableList()
        if (!hasSettings) {
            result.add(
                GeneratedFile(
                    path = "settings.gradle.kts",
                    language = "kotlin",
                    content = """
                        pluginManagement {
                            repositories {
                                google()
                                mavenCentral()
                                gradlePluginPortal()
                            }
                        }
                        dependencyResolutionManagement {
                            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                            repositories {
                                google()
                                mavenCentral()
                            }
                        }
                        rootProject.name = "$projectName"
                        include(":app")
                    """.trimIndent()
                )
            )
        }
        if (!hasAppBuild) {
            result.add(
                GeneratedFile(
                    path = "build.gradle.kts",
                    language = "kotlin",
                    content = """
                        plugins {
                            id("com.android.application") version "8.7.3" apply false
                            id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                            id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
                        }
                    """.trimIndent()
                )
            )
            result.add(
                GeneratedFile(
                    path = "app/build.gradle.kts",
                    language = "kotlin",
                    content = """
                        plugins {
                            id("com.android.application")
                            id("org.jetbrains.kotlin.android")
                            id("org.jetbrains.kotlin.plugin.compose")
                        }
                        android {
                            namespace = "com.rexgenerated.app"
                            compileSdk = 35
                            defaultConfig {
                                applicationId = "com.rexgenerated.app"
                                minSdk = 24
                                targetSdk = 35
                                versionCode = 1
                                versionName = "1.0"
                            }
                            buildFeatures { compose = true }
                            compileOptions {
                                sourceCompatibility = JavaVersion.VERSION_11
                                targetCompatibility = JavaVersion.VERSION_11
                            }
                            kotlinOptions { jvmTarget = "11" }
                        }
                        dependencies {
                            implementation(platform("androidx.compose:compose-bom:2024.10.00"))
                            implementation("androidx.activity:activity-compose:1.9.3")
                            implementation("androidx.compose.material3:material3")
                            implementation("androidx.compose.ui:ui")
                            implementation("androidx.compose.ui:ui-tooling-preview")
                        }
                    """.trimIndent()
                )
            )
        }
        return result
    }
}

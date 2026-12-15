package com.example.data.parsers

import android.content.Context
import android.net.Uri
import com.example.domain.model.GeneratedFile
import com.example.domain.model.GitHubInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class RepoAnalysisBundle(
    val report: GitHubInspectionReport,
    val importedFiles: List<GeneratedFile>
)

class GitHubAndZipAnalyzer(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val textExtensions = setOf(
        "kt", "java", "xml", "kts", "gradle", "json", "md", "py", "js", "ts", "tsx", "jsx",
        "html", "css", "yml", "yaml", "toml", "properties", "txt", "sql", "rules"
    )

    suspend fun analyzeGitHubUrl(rawUrl: String, authToken: String = ""): Result<RepoAnalysisBundle> =
        withContext(Dispatchers.IO) {
            try {
                val parsed = parseGitHubOwnerRepo(rawUrl)
                    ?: return@withContext Result.failure(
                        IllegalArgumentException("Enter a valid GitHub URL like https://github.com/owner/repo")
                    )
                val (owner, repo) = parsed

                val metaReqBuilder = Request.Builder()
                    .url("https://api.github.com/repos/$owner/$repo")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "REX-AI-RepoAnalyzer/1.0")
                if (authToken.isNotBlank()) {
                    metaReqBuilder.header("Authorization", "Bearer ${authToken.trim()}")
                }

                val defaultBranch = client.newCall(metaReqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("GitHub API error HTTP ${resp.code}. Verify repository visibility or access token.")
                        )
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    json.optString("default_branch", "main")
                }

                val treeReqBuilder = Request.Builder()
                    .url("https://api.github.com/repos/$owner/$repo/git/trees/$defaultBranch?recursive=1")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "REX-AI-RepoAnalyzer/1.0")
                if (authToken.isNotBlank()) {
                    treeReqBuilder.header("Authorization", "Bearer ${authToken.trim()}")
                }

                val paths = mutableListOf<String>()
                client.newCall(treeReqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(
                            IllegalStateException("Failed to fetch repository tree (HTTP ${resp.code}).")
                        )
                    }
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val tree = json.optJSONArray("tree")
                    if (tree != null) {
                        for (i in 0 until tree.length()) {
                            val item = tree.getJSONObject(i)
                            if (item.optString("type") == "blob") {
                                paths.add(item.optString("path"))
                            }
                        }
                    }
                }

                // Prioritize fetching key architecture, manifest, build, and entry-point files (up to 16 files)
                val priorityPaths = prioritizePaths(paths).take(16)
                val importedFiles = mutableListOf<GeneratedFile>()
                for (path in priorityPaths) {
                    val rawFileUrl = "https://raw.githubusercontent.com/$owner/$repo/$defaultBranch/$path"
                    val fileReq = Request.Builder().url(rawFileUrl).apply {
                        if (authToken.isNotBlank()) header("Authorization", "Bearer ${authToken.trim()}")
                    }.build()
                    runCatching {
                        client.newCall(fileReq).execute().use { fResp ->
                            if (fResp.isSuccessful) {
                                val body = fResp.body?.string().orEmpty()
                                if (body.length <= 80_000) {
                                    importedFiles.add(
                                        GeneratedFile(
                                            path = path,
                                            language = inferLanguage(path),
                                            content = body
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                val report = buildRepoReport(
                    sourceLabel = "$owner/$repo",
                    branch = defaultBranch,
                    allPaths = paths,
                    files = importedFiles
                )
                Result.success(RepoAnalysisBundle(report, importedFiles))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun analyzeZipUri(uri: Uri, label: String = "uploaded_project.zip"): Result<RepoAnalysisBundle> =
        withContext(Dispatchers.IO) {
            try {
                val paths = mutableListOf<String>()
                val importedFiles = mutableListOf<GeneratedFile>()
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    ZipInputStream(stream).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                val cleanPath = entry.name
                                paths.add(cleanPath)
                                val ext = cleanPath.substringAfterLast('.', "").lowercase()
                                if (ext in textExtensions && importedFiles.size < 45) {
                                    val contentBytes = readUpTo(zis, 120_000)
                                    importedFiles.add(
                                        GeneratedFile(
                                            path = cleanPath,
                                            language = inferLanguage(cleanPath),
                                            content = contentBytes.toString(Charsets.UTF_8)
                                        )
                                    )
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Unable to open ZIP archive."))

                if (paths.isEmpty()) {
                    return@withContext Result.failure(IllegalArgumentException("ZIP archive contains no readable files."))
                }

                val report = buildRepoReport(
                    sourceLabel = label,
                    branch = "archive",
                    allPaths = paths,
                    files = importedFiles
                )
                Result.success(RepoAnalysisBundle(report, importedFiles))
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun buildRepoReport(
        sourceLabel: String,
        branch: String,
        allPaths: List<String>,
        files: List<GeneratedFile>
    ): GitHubInspectionReport {
        val languages = mutableMapOf<String, Int>()
        allPaths.forEach { p ->
            val lang = inferLanguage(p)
            if (lang != "other") {
                languages[lang] = (languages[lang] ?: 0) + 1
            }
        }

        val buildConfigs = allPaths.filter { p ->
            val f = p.substringAfterLast('/')
            f in setOf("build.gradle.kts", "build.gradle", "settings.gradle.kts", "package.json", "requirements.txt", "pyproject.toml", "Cargo.toml", "pom.xml", "Dockerfile")
        }.take(20)

        val entryPoints = allPaths.filter { p ->
            val f = p.substringAfterLast('/')
            f in setOf("MainActivity.kt", "MainActivity.java", "App.tsx", "App.jsx", "index.html", "main.py", "app.py", "server.ts", "AndroidManifest.xml")
        }.take(15)

        val dependencies = linkedSetOf<String>()
        val issues = mutableListOf<String>()
        files.forEach { file ->
            val c = file.content
            if (file.path.endsWith("build.gradle.kts") || file.path.endsWith("build.gradle") || file.path.endsWith("libs.versions.toml")) {
                if ("compose" in c) dependencies.add("Jetpack Compose")
                if ("firebase" in c) dependencies.add("Firebase SDK")
                if ("retrofit" in c) dependencies.add("Retrofit")
                if ("ktor" in c) dependencies.add("Ktor")
                if ("room" in c) dependencies.add("Room")
                if ("hilt" in c) dependencies.add("Hilt DI")
            }
            if (file.path.endsWith("package.json")) {
                Regex("\"([^\"]+)\"\\s*:\\s*\"[~^\\d]").findAll(c).take(15).forEach {
                    dependencies.add(it.groupValues[1])
                }
            }
            if (file.path.endsWith("requirements.txt")) {
                c.lines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.take(15).forEach {
                    dependencies.add(it.substringBefore("==").substringBefore(">="))
                }
            }
            if ("TODO" in c || "FIXME" in c) {
                issues.add("${file.path}: Contains TODO/FIXME markers")
            }
            if ("http://" in c && !file.path.endsWith(".md")) {
                issues.add("${file.path}: Uses insecure http:// literal")
            }
        }

        return GitHubInspectionReport(
            sourceLabel = sourceLabel,
            defaultBranch = branch,
            totalFiles = allPaths.size,
            languages = languages,
            dependencies = dependencies.toList(),
            entryPoints = entryPoints,
            buildConfigs = buildConfigs,
            detectedIssues = issues.take(15),
            folderTreePreview = allPaths.take(80)
        )
    }

    private fun prioritizePaths(paths: List<String>): List<String> {
        val important = setOf("README.md", "build.gradle.kts", "settings.gradle.kts", "AndroidManifest.xml", "MainActivity.kt", "package.json", "requirements.txt", "main.py", "App.tsx", "index.html")
        return paths.sortedWith(
            compareByDescending<String> { p -> p.substringAfterLast('/') in important }
                .thenByDescending { p -> inferLanguage(p) in setOf("kotlin", "python", "typescript", "javascript", "xml") }
                .thenBy { it.length }
        ).filter { p -> p.substringAfterLast('.', "").lowercase() in textExtensions }
    }

    private fun parseGitHubOwnerRepo(url: String): Pair<String, String>? {
        val cleaned = url.trim().removeSuffix("/").removeSuffix(".git")
        val regex = Regex("(?:https?://)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)")
        val match = regex.find(cleaned) ?: return null
        return match.groupValues[1] to match.groupValues[2]
    }

    private fun readUpTo(zis: ZipInputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val r = zis.read(buf)
            if (r <= 0) break
            val take = (maxBytes - total).coerceAtMost(r)
            if (take > 0) {
                out.write(buf, 0, take)
                total += take
            }
            if (total >= maxBytes) break
        }
        return out.toByteArray()
    }

    private fun inferLanguage(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "kt", "kts" -> "kotlin"
        "java" -> "java"
        "xml" -> "xml"
        "py" -> "python"
        "js", "jsx" -> "javascript"
        "ts", "tsx" -> "typescript"
        "html" -> "html"
        "css" -> "css"
        "json" -> "json"
        "md" -> "markdown"
        "yml", "yaml" -> "yaml"
        else -> "other"
    }
}

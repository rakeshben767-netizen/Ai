package com.example.data.parsers

import com.example.domain.model.WebsiteInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class WebsiteAnalyzer {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun analyzeUrl(rawUrl: String): Result<WebsiteInspectionReport> = withContext(Dispatchers.IO) {
        try {
            val normalized = if (rawUrl.trim().startsWith("http://") || rawUrl.trim().startsWith("https://")) {
                rawUrl.trim()
            } else {
                "https://${rawUrl.trim()}"
            }
            val request = Request.Builder()
                .url(normalized)
                .header("User-Agent", "REX-AI-WebInspector/1.0")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Website returned HTTP ${response.code}")
                    )
                }
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Website returned empty HTML body."))
                }
                Result.success(parseHtml(normalized, html))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun analyzeRawHtml(sourceName: String, html: String): Result<WebsiteInspectionReport> {
        return if (html.isBlank()) {
            Result.failure(IllegalArgumentException("HTML/CSS/JS source cannot be empty."))
        } else {
            Result.success(parseHtml(sourceName, html))
        }
    }

    private fun parseHtml(origin: String, html: String): WebsiteInspectionReport {
        val title = Regex("<title[^>]*>([^<]+)</title>", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim() ?: "Untitled Page"

        val stylesheets = Regex("<link[^>]+rel=[\"']stylesheet[\"'][^>]+href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.groupValues[1] }.distinct().take(25).toList()

        val scripts = Regex("<script[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.groupValues[1] }.distinct().take(30).toList()

        val assets = Regex("(?:src|href)=[\"']([^\"']+\\.(?:png|jpg|jpeg|webp|svg|ico|woff2?))[\"']", RegexOption.IGNORE_CASE)
            .findAll(html).map { it.groupValues[1] }.distinct().take(30).toList()

        val navLinks = Regex("<a[^>]+href=[\"']([^\"'#][^\"']*)[\"'][^>]*>([^<]{1,40})</a>", RegexOption.IGNORE_CASE)
            .findAll(html)
            .map { "${it.groupValues[2].trim()} -> ${it.groupValues[1].trim()}" }
            .filter { it.isNotBlank() }
            .distinct()
            .take(25)
            .toList()

        val responsiveMeta = html.contains("name=\"viewport\"", ignoreCase = true) ||
            html.contains("name='viewport'", ignoreCase = true)

        val frameworks = linkedSetOf<String>()
        val lower = html.lowercase()
        if ("__next" in lower || "_next/static" in lower) frameworks.add("Next.js / React")
        if ("data-reactroot" in lower || "react" in lower) frameworks.add("React")
        if ("data-v-" in lower || "vue" in lower) frameworks.add("Vue.js")
        if ("ng-version" in lower || "angular" in lower) frameworks.add("Angular")
        if ("svelte" in lower) frameworks.add("Svelte")
        if ("tailwindcss" in lower || "tailwind" in lower) frameworks.add("Tailwind CSS")
        if ("bootstrap" in lower) frameworks.add("Bootstrap")
        if ("vite" in lower) frameworks.add("Vite")

        val sourceMaps = Regex("[a-zA-Z0-9._/-]+\\.map").findAll(html).map { it.value }.distinct().take(15).toList()
        val apiRefs = Regex("(?:https?://[^\"'\\s]+|/api/[a-zA-Z0-9._/-]+)")
            .findAll(html).map { it.value }.distinct().take(25).toList()

        return WebsiteInspectionReport(
            url = origin,
            title = title,
            htmlByteSize = html.toByteArray().size,
            stylesheets = stylesheets,
            scripts = scripts,
            frameworksDetected = frameworks.toList(),
            publicAssets = assets,
            navigationLinks = navLinks,
            responsiveMetaDetected = responsiveMeta,
            sourceMapsFound = sourceMaps,
            publicApiReferences = apiRefs,
            htmlExcerpt = html.take(12_000)
        )
    }
}

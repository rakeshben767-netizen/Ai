package com.example.data.parsers

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.model.ApkInspectionReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

class ApkAnalyzerEngine(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    companion object {
        const val MAX_APK_BYTES = 50L * 1024L * 1024L // 50 MB in-app safety cap
        private const val MAX_DEX_BYTES = 24 * 1024 * 1024
    }

    suspend fun analyzeFromUri(uri: Uri): Result<ApkInspectionReport> = withContext(Dispatchers.IO) {
        try {
            val fileName = resolveFileName(uri)
            val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedBytes(stream, MAX_APK_BYTES)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to open selected APK file."))

            Result.success(inspectApkBytes(fileName, bytes))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun analyzeFromUrl(url: String): Result<ApkInspectionReport> = withContext(Dispatchers.IO) {
        try {
            val trimmed = url.trim()
            require(trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
                "APK URL must start with https:// or http://"
            }
            val request = Request.Builder()
                .url(trimmed)
                .header("User-Agent", "REX-AI-Inspector/1.0")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Download failed with HTTP ${response.code}")
                    )
                }
                val contentLength = response.body?.contentLength() ?: -1L
                if (contentLength > MAX_APK_BYTES) {
                    return@withContext Result.failure(
                        IllegalStateException("APK exceeds 50 MB in-app analysis limit (${contentLength / (1024 * 1024)} MB). Use the server worker for larger binaries.")
                    )
                }
                val bodyStream = response.body?.byteStream()
                    ?: return@withContext Result.failure(IllegalStateException("Empty response body from URL"))
                val bytes = readBoundedBytes(bodyStream, MAX_APK_BYTES)
                val fileName = trimmed.substringAfterLast('/').substringBefore('?').ifBlank { "remote_app.apk" }
                Result.success(inspectApkBytes(fileName, bytes))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun inspectApkBytes(fileName: String, bytes: ByteArray): ApkInspectionReport {
        val sha256 = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

        val isZipHeader = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        if (!isZipHeader) {
            throw IllegalArgumentException("Selected file is not a valid APK/ZIP archive.")
        }

        var manifestInfo = DecodedManifestInfo(
            xmlText = "",
            packageName = "Unknown",
            versionName = "Unknown",
            versionCode = "Unknown",
            minSdk = "Unknown",
            targetSdk = "Unknown",
            permissions = emptyList(),
            activities = emptyList(),
            services = emptyList(),
            receivers = emptyList()
        )
        var hasManifest = false
        var dexCount = 0
        var totalClasses = 0
        var totalMethods = 0
        val dexPackages = linkedSetOf<String>()
        val dexClasses = linkedSetOf<String>()
        val dependencies = linkedSetOf<String>()
        val endpoints = linkedSetOf<String>()
        val architectureFlows = linkedSetOf<String>()
        val layouts = mutableListOf<String>()
        val images = mutableListOf<String>()
        val nativeLibs = mutableListOf<String>()
        var totalEntries = 0

        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                totalEntries++
                val name = entry.name
                when {
                    name == "AndroidManifest.xml" -> {
                        hasManifest = true
                        val manifestBytes = readEntryBytes(zis, 2 * 1024 * 1024)
                        manifestInfo = BinaryXmlParser.parse(manifestBytes)
                    }
                    name.startsWith("classes") && name.endsWith(".dex") -> {
                        dexCount++
                        val dexBytes = readEntryBytes(zis, MAX_DEX_BYTES)
                        val dexSummary = DexInspector.inspect(dexBytes)
                        if (dexSummary.isValidDex) {
                            totalClasses += dexSummary.classCount
                            totalMethods += dexSummary.methodCount
                            dexPackages.addAll(dexSummary.packages)
                            dexClasses.addAll(dexSummary.classSample)
                            dependencies.addAll(dexSummary.inferredDependencies)
                            endpoints.addAll(dexSummary.apiEndpoints)
                            architectureFlows.addAll(dexSummary.architectureFlows)
                        }
                    }
                    name.startsWith("res/layout/") && layouts.size < 60 -> {
                        layouts.add(name)
                    }
                    (name.startsWith("res/drawable") || name.startsWith("res/mipmap")) && images.size < 60 -> {
                        images.add(name)
                    }
                    name.startsWith("lib/") && name.endsWith(".so") && nativeLibs.size < 40 -> {
                        nativeLibs.add(name.removePrefix("lib/"))
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        if (!hasManifest) {
            throw IllegalArgumentException("Archive is missing AndroidManifest.xml and is not a valid Android APK.")
        }

        return ApkInspectionReport(
            fileName = fileName,
            fileSizeBytes = bytes.size.toLong(),
            sha256 = sha256,
            isValidZipApk = true,
            packageName = manifestInfo.packageName,
            versionName = manifestInfo.versionName,
            versionCode = manifestInfo.versionCode,
            minSdk = manifestInfo.minSdk,
            targetSdk = manifestInfo.targetSdk,
            permissions = manifestInfo.permissions,
            activities = manifestInfo.activities,
            services = manifestInfo.services,
            receivers = manifestInfo.receivers,
            dexFileCount = dexCount,
            dexTotalClasses = totalClasses,
            dexTotalMethods = totalMethods,
            dexPackages = dexPackages.take(60),
            dexClassSample = dexClasses.take(80),
            resourceLayouts = layouts,
            resourceImages = images,
            nativeLibraries = nativeLibs,
            detectedDependencies = dependencies.toList(),
            apiEndpointsFound = endpoints.toList(),
            architectureGraph = architectureFlows.toList(),
            manifestXmlPreview = manifestInfo.xmlText,
            totalZipEntries = totalEntries,
            verificationNotice = "Manifest, DEX classes, resources, and native libraries were parsed directly from the supplied APK binary. Private backend source code, original signing keys, and stripped server logic cannot be recovered."
        )
    }

    private fun readEntryBytes(stream: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            if (total + read > maxBytes) {
                out.write(buf, 0, maxBytes - total)
                break
            }
            out.write(buf, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16384)
        var total = 0L
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalStateException("File exceeds ${maxBytes / (1024 * 1024)} MB safety limit.")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun resolveFileName(uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "uploaded.apk"
    }
}

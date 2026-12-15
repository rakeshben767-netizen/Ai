package com.example.data.parsers

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class DexSummary(
    val isValidDex: Boolean,
    val stringCount: Int,
    val typeCount: Int,
    val methodCount: Int,
    val classCount: Int,
    val packages: List<String>,
    val classSample: List<String>,
    val inferredDependencies: List<String>,
    val apiEndpoints: List<String>
)

/**
 * Inspects Dalvik Executable (classes*.dex) headers, string tables, type tables,
 * and class descriptors directly on-device.
 */
object DexInspector {

    private val ENDPOINT_REGEX = Regex("https?://[a-zA-Z0-9._-]+(?::\\d+)?(?:/[a-zA-Z0-9._~:/?#\\[\\]@!$&'()*+,;=%-]*)?")

    fun inspect(bytes: ByteArray): DexSummary {
        if (bytes.size < 112) {
            return DexSummary(false, 0, 0, 0, 0, emptyList(), emptyList(), emptyList(), emptyList())
        }
        val magic = String(bytes, 0, 4, StandardCharsets.US_ASCII)
        if (magic != "dex\n") {
            return DexSummary(false, 0, 0, 0, 0, emptyList(), emptyList(), emptyList(), emptyList())
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val stringIdsSize = buf.getInt(56).coerceIn(0, 200_000)
        val stringIdsOff = buf.getInt(60)
        val typeIdsSize = buf.getInt(64).coerceIn(0, 100_000)
        val typeIdsOff = buf.getInt(68)
        val methodIdsSize = buf.getInt(88).coerceAtLeast(0)
        val classDefsSize = buf.getInt(96).coerceAtLeast(0)

        val maxStringsToRead = stringIdsSize.coerceAtMost(25_000)
        val stringTable = ArrayList<String>(maxStringsToRead)
        val endpoints = linkedSetOf<String>()

        if (stringIdsOff > 0 && stringIdsOff + maxStringsToRead * 4 <= bytes.size) {
            for (i in 0 until maxStringsToRead) {
                val dataOff = buf.getInt(stringIdsOff + i * 4)
                val s = readMutf8String(bytes, dataOff)
                stringTable.add(s)
                if (s.startsWith("http://") || s.startsWith("https://")) {
                    ENDPOINT_REGEX.find(s)?.value?.let { url ->
                        if (!url.contains("schemas.android.com") && !url.contains("www.w3.org")) {
                            endpoints.add(url.take(120))
                        }
                    }
                }
            }
        }

        val classSample = linkedSetOf<String>()
        val packages = linkedSetOf<String>()
        val dependencies = linkedSetOf<String>()

        val maxTypes = typeIdsSize.coerceAtMost(15_000)
        if (typeIdsOff > 0 && typeIdsOff + maxTypes * 4 <= bytes.size) {
            for (i in 0 until maxTypes) {
                val strIdx = buf.getInt(typeIdsOff + i * 4)
                val desc = stringTable.getOrNull(strIdx) ?: continue
                if (desc.startsWith("L") && desc.endsWith(";")) {
                    val fqcn = desc.substring(1, desc.length - 1).replace('/', '.')
                    if (!fqcn.startsWith("java.") && !fqcn.startsWith("android.") && !fqcn.startsWith("dalvik.")) {
                        if (classSample.size < 80) classSample.add(fqcn)
                        val pkg = fqcn.substringBeforeLast('.', "")
                        if (pkg.isNotBlank() && packages.size < 60) {
                            packages.add(pkg)
                        }
                    }
                    detectDependency(fqcn)?.let { dependencies.add(it) }
                }
            }
        }

        return DexSummary(
            isValidDex = true,
            stringCount = stringIdsSize,
            typeCount = typeIdsSize,
            methodCount = methodIdsSize,
            classCount = classDefsSize,
            packages = packages.toList(),
            classSample = classSample.toList(),
            inferredDependencies = dependencies.toList(),
            apiEndpoints = endpoints.take(25)
        )
    }

    private fun readMutf8String(bytes: ByteArray, offset: Int): String {
        if (offset < 0 || offset >= bytes.size) return ""
        var p = offset
        // Skip ULEB128 char count
        var shift = 0
        while (p < bytes.size && shift < 28) {
            val b = bytes[p++].toInt() and 0xFF
            if ((b and 0x80) == 0) break
            shift += 7
        }
        val start = p
        while (p < bytes.size && bytes[p].toInt() != 0 && (p - start) < 512) {
            p++
        }
        return if (p > start) String(bytes, start, p - start, StandardCharsets.UTF_8) else ""
    }

    private fun detectDependency(fqcn: String): String? = when {
        fqcn.startsWith("androidx.compose.") -> "Jetpack Compose"
        fqcn.startsWith("androidx.navigation.") -> "AndroidX Navigation"
        fqcn.startsWith("androidx.room.") -> "Room Database"
        fqcn.startsWith("androidx.work.") -> "WorkManager"
        fqcn.startsWith("com.google.firebase.") -> "Firebase SDK"
        fqcn.startsWith("retrofit2.") -> "Retrofit"
        fqcn.startsWith("okhttp3.") -> "OkHttp"
        fqcn.startsWith("io.ktor.") -> "Ktor Client"
        fqcn.startsWith("coil.") -> "Coil Image Loader"
        fqcn.startsWith("com.bumptech.glide.") -> "Glide"
        fqcn.startsWith("dagger.hilt.") -> "Dagger Hilt"
        fqcn.startsWith("kotlinx.coroutines.") -> "Kotlin Coroutines"
        fqcn.startsWith("kotlinx.serialization.") -> "Kotlinx Serialization"
        fqcn.startsWith("com.squareup.moshi.") -> "Moshi JSON"
        fqcn.startsWith("com.google.gson.") -> "Gson"
        else -> null
    }
}

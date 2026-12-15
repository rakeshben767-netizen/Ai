package com.example.data.parsers

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class DecodedManifestInfo(
    val xmlText: String,
    val packageName: String,
    val versionName: String,
    val versionCode: String,
    val minSdk: String,
    val targetSdk: String,
    val permissions: List<String>,
    val activities: List<String>,
    val services: List<String>,
    val receivers: List<String>
)

/**
 * Decodes Android Binary XML (AXML) from AndroidManifest.xml inside APKs,
 * and falls back gracefully if the input is already plain-text XML.
 */
object BinaryXmlParser {

    private const val CHUNK_XML = 0x0003
    private const val CHUNK_STRING_POOL = 0x0001
    private const val CHUNK_XML_START_ELEMENT = 0x0102
    private const val CHUNK_XML_END_ELEMENT = 0x0103
    private const val FLAG_UTF8 = 1 shl 8

    fun parse(bytes: ByteArray): DecodedManifestInfo {
        val trimmed = bytes.take(64).toByteArray().toString(StandardCharsets.UTF_8).trimStart()
        if (trimmed.startsWith("<?xml") || trimmed.startsWith("<manifest")) {
            val xml = bytes.toString(StandardCharsets.UTF_8)
            return parsePlainXml(xml)
        }

        if (bytes.size < 16) {
            return DecodedManifestInfo(
                xmlText = "<!-- Empty or truncated AndroidManifest.xml (${bytes.size} bytes) -->",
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
        }

        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val rootType = buf.getShort(0).toInt() and 0xFFFF
        if (rootType != CHUNK_XML) {
            return DecodedManifestInfo(
                xmlText = "<!-- Non-standard binary XML header (0x${rootType.toString(16)}) -->",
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
        }

        val rootHeaderSize = buf.getShort(2).toInt() and 0xFFFF
        var pos = rootHeaderSize
        var strings: List<String> = emptyList()

        val xmlBuilder = StringBuilder("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        var indent = 0
        var packageName = "Unknown"
        var versionName = "Unknown"
        var versionCode = "Unknown"
        var minSdk = "Unknown"
        var targetSdk = "Unknown"
        val permissions = linkedSetOf<String>()
        val activities = linkedSetOf<String>()
        val services = linkedSetOf<String>()
        val receivers = linkedSetOf<String>()

        while (pos + 8 <= bytes.size) {
            val chunkType = buf.getShort(pos).toInt() and 0xFFFF
            val headerSize = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize <= 0 || pos + chunkSize > bytes.size) break

            when (chunkType) {
                CHUNK_STRING_POOL -> {
                    strings = parseStringPool(bytes, pos, buf)
                }

                CHUNK_XML_START_ELEMENT -> {
                    if (pos + 36 <= bytes.size) {
                        val nameIdx = buf.getInt(pos + 20)
                        val attrStart = buf.getShort(pos + 24).toInt() and 0xFFFF
                        val attrSize = buf.getShort(pos + 26).toInt() and 0xFFFF
                        val attrCount = buf.getShort(pos + 28).toInt() and 0xFFFF
                        val tagName = strings.getOrNull(nameIdx).orEmpty().ifEmpty { "tag" }

                        val attrsOffset = pos + 16 + attrStart
                        val attrs = mutableListOf<Pair<String, String>>()
                        for (i in 0 until attrCount) {
                            val aOff = attrsOffset + i * attrSize
                            if (aOff + 20 > bytes.size) break
                            val aNameIdx = buf.getInt(aOff + 4)
                            val aRawValIdx = buf.getInt(aOff + 8)
                            val aDataType = buf.get(aOff + 15).toInt() and 0xFF
                            val aData = buf.getInt(aOff + 16)
                            val attrName = strings.getOrNull(aNameIdx).orEmpty()
                            val attrValue = when {
                                aRawValIdx >= 0 && aRawValIdx < strings.size -> strings[aRawValIdx]
                                aDataType == 0x03 && aData >= 0 && aData < strings.size -> strings[aData]
                                aDataType == 0x10 -> aData.toString()
                                aDataType == 0x11 -> "0x${aData.toString(16)}"
                                aDataType == 0x12 -> (aData != 0).toString()
                                aDataType == 0x01 -> "@res/0x${aData.toString(16)}"
                                else -> "0x${aData.toString(16)}"
                            }
                            if (attrName.isNotEmpty()) {
                                attrs.add(attrName to attrValue)
                            }
                        }

                        when (tagName) {
                            "manifest" -> {
                                attrs.forEach { (k, v) ->
                                    when (k) {
                                        "package" -> packageName = v
                                        "versionName" -> versionName = v
                                        "versionCode" -> versionCode = v
                                    }
                                }
                            }
                            "uses-sdk" -> {
                                attrs.forEach { (k, v) ->
                                    when (k) {
                                        "minSdkVersion" -> minSdk = v
                                        "targetSdkVersion" -> targetSdk = v
                                    }
                                }
                            }
                            "uses-permission", "uses-permission-sdk-23" -> {
                                attrs.firstOrNull { it.first == "name" }?.second?.let { permissions.add(it) }
                            }
                            "activity", "activity-alias" -> {
                                attrs.firstOrNull { it.first == "name" }?.second?.let { activities.add(it) }
                            }
                            "service" -> {
                                attrs.firstOrNull { it.first == "name" }?.second?.let { services.add(it) }
                            }
                            "receiver" -> {
                                attrs.firstOrNull { it.first == "name" }?.second?.let { receivers.add(it) }
                            }
                        }

                        val prefix = "  ".repeat(indent.coerceAtMost(8))
                        xmlBuilder.append("$prefix<$tagName")
                        attrs.take(8).forEach { (k, v) ->
                            xmlBuilder.append(" $k=\"$v\"")
                        }
                        xmlBuilder.append(">\n")
                        indent++
                    }
                }

                CHUNK_XML_END_ELEMENT -> {
                    if (pos + 24 <= bytes.size) {
                        val nameIdx = buf.getInt(pos + 20)
                        val tagName = strings.getOrNull(nameIdx).orEmpty().ifEmpty { "tag" }
                        indent = (indent - 1).coerceAtLeast(0)
                        val prefix = "  ".repeat(indent.coerceAtMost(8))
                        xmlBuilder.append("$prefix</$tagName>\n")
                    }
                }
            }

            if (headerSize <= 0) break
            pos += chunkSize
        }

        return DecodedManifestInfo(
            xmlText = xmlBuilder.toString().take(24_000),
            packageName = packageName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            permissions = permissions.toList(),
            activities = activities.toList(),
            services = services.toList(),
            receivers = receivers.toList()
        )
    }

    private fun parseStringPool(bytes: ByteArray, chunkStart: Int, buf: ByteBuffer): List<String> {
        if (chunkStart + 28 > bytes.size) return emptyList()
        val stringCount = buf.getInt(chunkStart + 8)
        val flags = buf.getInt(chunkStart + 16)
        val stringsStart = buf.getInt(chunkStart + 20)
        val isUtf8 = (flags and FLAG_UTF8) != 0
        val offsetsStart = chunkStart + 28
        val dataStart = chunkStart + stringsStart
        if (stringCount <= 0 || stringCount > 100_000) return emptyList()

        val result = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val offPos = offsetsStart + i * 4
            if (offPos + 4 > bytes.size) break
            val strRelOffset = buf.getInt(offPos)
            var p = dataStart + strRelOffset
            if (p < 0 || p >= bytes.size) {
                result.add("")
                continue
            }

            if (isUtf8) {
                // Skip UTF-16 char length (1 or 2 bytes)
                if ((bytes[p].toInt() and 0x80) != 0) p += 2 else p += 1
                if (p >= bytes.size) {
                    result.add("")
                    continue
                }
                val byteLen = if ((bytes[p].toInt() and 0x80) != 0) {
                    if (p + 1 >= bytes.size) 0 else (((bytes[p].toInt() and 0x7F) shl 8) or (bytes[p + 1].toInt() and 0xFF)).also { p += 2 }
                } else {
                    (bytes[p].toInt() and 0x7F).also { p += 1 }
                }
                val end = (p + byteLen).coerceAtMost(bytes.size)
                result.add(if (end > p) String(bytes, p, end - p, StandardCharsets.UTF_8) else "")
            } else {
                if (p + 2 > bytes.size) {
                    result.add("")
                    continue
                }
                val first = buf.getShort(p).toInt() and 0xFFFF
                val charLen = if ((first and 0x8000) != 0) {
                    if (p + 4 > bytes.size) 0 else (((first and 0x7FFF) shl 16) or (buf.getShort(p + 2).toInt() and 0xFFFF)).also { p += 4 }
                } else {
                    first.also { p += 2 }
                }
                val byteLen = charLen * 2
                val end = (p + byteLen).coerceAtMost(bytes.size)
                result.add(if (end > p) String(bytes, p, end - p, StandardCharsets.UTF_16LE) else "")
            }
        }
        return result
    }

    private fun parsePlainXml(xml: String): DecodedManifestInfo {
        fun attr(pattern: String): String =
            Regex(pattern).find(xml)?.groupValues?.getOrNull(1) ?: "Unknown"

        fun collectTags(tag: String): List<String> =
            Regex("<$tag[^>]*android:name=\"([^\"]+)\"").findAll(xml).map { it.groupValues[1] }.distinct().toList()

        return DecodedManifestInfo(
            xmlText = xml.take(24_000),
            packageName = attr("package=\"([^\"]+)\""),
            versionName = attr("android:versionName=\"([^\"]+)\""),
            versionCode = attr("android:versionCode=\"([^\"]+)\""),
            minSdk = attr("android:minSdkVersion=\"([^\"]+)\""),
            targetSdk = attr("android:targetSdkVersion=\"([^\"]+)\""),
            permissions = collectTags("uses-permission"),
            activities = collectTags("activity"),
            services = collectTags("service"),
            receivers = collectTags("receiver")
        )
    }
}

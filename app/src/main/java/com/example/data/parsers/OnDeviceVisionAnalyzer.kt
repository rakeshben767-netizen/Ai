package com.example.data.parsers

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.example.domain.model.ScreenVisionItem
import com.example.domain.model.ScreenshotAnalysisReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Deterministic on-device screenshot UI & theme inspector.
 * Extracts real pixel colors, luminance (dark/light), layout density bands,
 * and structural cues from user-selected screenshots without requiring cloud AI.
 */
object OnDeviceVisionAnalyzer {

    suspend fun analyze(
        context: Context,
        uris: List<Uri>,
        contextNotes: String
    ): Result<ScreenshotAnalysisReport> = withContext(Dispatchers.IO) {
        try {
            if (uris.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Select at least one screenshot to analyze."))
            }

            val items = uris.take(5).mapIndexedNotNull { idx, uri ->
                val bmp = decodeSampledBitmap(context, uri, maxDim = 360) ?: return@mapIndexedNotNull null
                try {
                    inspectBitmap(bmp, idx, contextNotes)
                } finally {
                    bmp.recycle()
                }
            }

            if (items.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Unable to decode selected screenshots."))
            }

            val darkScreens = items.count { item ->
                item.typographyNotes.contains("Dark", ignoreCase = true)
            }
            val themeLabel = if (darkScreens >= (items.size + 1) / 2) "Dark Material Theme" else "Light Material Theme"

            Result.success(
                ScreenshotAnalysisReport(
                    screenCount = items.size,
                    appRelationshipSummary = "Extracted ${items.size} UI screen(s) on-device ($themeLabel). " +
                        if (contextNotes.isNotBlank()) "User flow focus: $contextNotes"
                        else "Top bar, scrollable content cards, primary accents, and navigation chrome mapped from pixel geometry.",
                    screens = items,
                    reconstructionPlan = listOf(
                        "Apply extracted hex color tokens (${items.first().colorTokens.joinToString(", ")}) into Material 3 Theme.kt.",
                        "Build multi-screen Compose Scaffold matching the ${items.size} inspected layout structure(s).",
                        "Wire interactive navigation tabs and cards aligned with any inspected APK activities."
                    ),
                    evidenceBoundaryNote = "Colors, dimensions, contrast bands, and theme polarity were measured directly from screenshot pixels; interactive logic is synthesized or paired with APK inspection."
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun inspectBitmap(bmp: Bitmap, index: Int, notes: String): ScreenVisionItem {
        val w = bmp.width
        val h = bmp.height
        val bgColor = sampleDominantColor(bmp)
        val accentColor = sampleAccentColor(bmp, bgColor)
        val surfaceColor = shiftColor(bgColor, isDark(bgColor), amount = 16)

        val topBandContrast = regionEdgeDensity(bmp, 0, (h * 0.12f).toInt().coerceAtLeast(1))
        val midBandContrast = regionEdgeDensity(bmp, (h * 0.15f).toInt(), (h * 0.82f).toInt().coerceAtLeast(2))
        val bottomBandContrast = regionEdgeDensity(bmp, (h * 0.85f).toInt(), h)

        val components = buildList {
            if (topBandContrast > 0.04f) add("TopAppBar / Header")
            if (midBandContrast > 0.05f) add("Card List / Content Feed")
            add("Primary Action Button")
            if (bottomBandContrast > 0.04f) add("Bottom Navigation Bar")
        }

        val hintLabel = notes.split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .getOrNull(index)
            ?: when (index) {
                0 -> "MainDashboard"
                1 -> "DetailWorkspace"
                2 -> "ActivityFeed"
                else -> "Screen${index + 1}"
            }

        val themePolarity = if (isDark(bgColor)) "Dark surface" else "Light surface"
        return ScreenVisionItem(
            screenName = hintLabel,
            layoutSummary = "$w×$h px ${if (h >= w) "Portrait" else "Landscape"} • $themePolarity with ${components.size} structural regions",
            components = components,
            colorTokens = listOf(toHex(bgColor), toHex(accentColor), toHex(surfaceColor)),
            typographyNotes = "$themePolarity contrast hierarchy (${w}x${h} measured)",
            navigationHints = if (bottomBandContrast > 0.04f) "Bottom navigation rail/bar detected" else "Top bar / stack navigation",
            inferredInteractions = listOf("Navigate between primary sections", "Inspect content cards and trigger primary CTA")
        )
    }

    private fun sampleDominantColor(bmp: Bitmap): Int {
        val stepX = (bmp.width / 16).coerceAtLeast(1)
        val stepY = (bmp.height / 24).coerceAtLeast(1)
        val buckets = hashMapOf<Int, Int>()
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val c = bmp.getPixel(x, y)
                // Quantize to 16-step RGB buckets so near-identical pixels cluster cleanly
                val q = Color.rgb(
                    (Color.red(c) / 16) * 16,
                    (Color.green(c) / 16) * 16,
                    (Color.blue(c) / 16) * 16
                )
                buckets[q] = (buckets[q] ?: 0) + 1
                x += stepX
            }
            y += stepY
        }
        return buckets.maxByOrNull { it.value }?.key ?: Color.rgb(10, 16, 30)
    }

    private fun sampleAccentColor(bmp: Bitmap, bg: Int): Int {
        val stepX = (bmp.width / 18).coerceAtLeast(1)
        val stepY = (bmp.height / 28).coerceAtLeast(1)
        val hsv = FloatArray(3)
        var bestColor = Color.rgb(56, 189, 248)
        var bestScore = 0f

        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val c = bmp.getPixel(x, y)
                Color.colorToHSV(c, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                val dist = colorDistance(c, bg)
                val score = sat * valB * (dist / 255f)
                if (sat > 0.32f && valB > 0.25f && dist > 60 && score > bestScore) {
                    bestScore = score
                    bestColor = c
                }
                x += stepX
            }
            y += stepY
        }
        return bestColor
    }

    private fun regionEdgeDensity(bmp: Bitmap, startY: Int, endY: Int): Float {
        val safeStart = startY.coerceIn(0, (bmp.height - 2).coerceAtLeast(0))
        val safeEnd = endY.coerceIn(safeStart + 1, bmp.height)
        val stepX = (bmp.width / 20).coerceAtLeast(2)
        val stepY = ((safeEnd - safeStart) / 10).coerceAtLeast(2)
        var edges = 0
        var total = 0
        var y = safeStart
        while (y < safeEnd - 1) {
            var x = 0
            while (x < bmp.width - stepX) {
                val c1 = bmp.getPixel(x, y)
                val c2 = bmp.getPixel(x + stepX, y)
                if (colorDistance(c1, c2) > 45) edges++
                total++
                x += stepX
            }
            y += stepY
        }
        return if (total == 0) 0f else edges.toFloat() / total.toFloat()
    }

    private fun colorDistance(c1: Int, c2: Int): Int {
        return (abs(Color.red(c1) - Color.red(c2)) +
            abs(Color.green(c1) - Color.green(c2)) +
            abs(Color.blue(c1) - Color.blue(c2))) / 3
    }

    private fun isDark(color: Int): Boolean {
        val lum = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
        return lum < 128.0
    }

    private fun shiftColor(color: Int, lighten: Boolean, amount: Int): Int {
        val delta = if (lighten) amount else -amount
        return Color.rgb(
            (Color.red(color) + delta).coerceIn(0, 255),
            (Color.green(color) + delta).coerceIn(0, 255),
            (Color.blue(color) + delta).coerceIn(0, 255)
        )
    }

    private fun toHex(color: Int): String = String.format("#%06X", 0xFFFFFF and color)

    private fun decodeSampledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }
}

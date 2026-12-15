package com.example

import com.example.data.parsers.DiffAndZipExporter
import com.example.data.parsers.WebsiteAnalyzer
import com.example.domain.model.DiffLineType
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
}

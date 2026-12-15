package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.parsers.DiffAndZipExporter
import com.example.domain.model.DiffLineType
import com.example.ui.components.RexGlassCard
import com.example.ui.components.RexSectionHeader
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.RexCyanMint
import com.example.ui.theme.RexElectricBlue
import com.example.ui.theme.RexErrorCoral
import com.example.ui.theme.RexNeonPurple
import com.example.viewmodel.ActiveWorkspaceState

@Composable
fun CodeWorkspaceScreen(
    workspace: ActiveWorkspaceState,
    onSelectFile: (String) -> Unit,
    onUpdateSearch: (String) -> Unit,
    onSaveManualEdit: (String, String) -> Unit,
    onSwitchVersion: (Int) -> Unit,
    onExportZip: (Uri) -> Unit
) {
    val context = LocalContext.current
    var showDiffMode by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }

    val selectedFile = workspace.selectedFile
    var editorText by remember(selectedFile?.path, selectedFile?.content) {
        mutableStateOf(selectedFile?.content.orEmpty())
    }

    val zipExporterLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) onExportZip(uri)
    }

    val filteredFiles = remember(workspace.activeFiles, workspace.fileSearchQuery) {
        workspace.activeFiles.filter { f ->
            workspace.fileSearchQuery.isBlank() ||
                f.path.contains(workspace.fileSearchQuery, ignoreCase = true) ||
                f.content.contains(workspace.fileSearchQuery, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        RexSectionHeader(
            title = "Code & Diff Workspace",
            subtitle = "${workspace.projectName} • ${workspace.activeFiles.size} files",
            icon = Icons.Filled.Code,
            trailing = {
                Button(
                    onClick = {
                        val safe = workspace.projectName.replace(Regex("[^A-Za-z0-9_-]"), "_").ifBlank { "rex_app" }
                        zipExporterLauncher.launch("${safe}_android_project.zip")
                    },
                    enabled = workspace.activeFiles.isNotEmpty(),
                    modifier = Modifier.testTag("export_zip_button")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export ZIP")
                }
            }
        )

        if (workspace.versions.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                workspace.versions.forEachIndexed { idx, ver ->
                    FilterChip(
                        selected = idx == workspace.activeVersionIndex,
                        onClick = { onSwitchVersion(idx) },
                        label = { Text(ver.label) },
                        modifier = Modifier.testTag("version_chip_$idx")
                    )
                }
            }
        }

        OutlinedTextField(
            value = workspace.fileSearchQuery,
            onValueChange = onUpdateSearch,
            placeholder = { Text("Search files or symbols...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("workspace_search_input"),
            shape = RoundedCornerShape(12.dp)
        )

        if (filteredFiles.isEmpty()) {
            RexGlassCard {
                Text("No Files in Workspace", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Analyze an APK, screenshot, website, or GitHub repository first to inspect and export reconstructed files.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            // File Explorer Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filteredFiles.forEach { file ->
                    val isSelected = file.path == selectedFile?.path
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) RexElectricBlue else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .clickable {
                                isEditing = false
                                onSelectFile(file.path)
                            }
                            .testTag("file_tab_${file.path}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = file.path.substringAfterLast('/'),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (file.isModified) {
                                Spacer(Modifier.width(6.dp))
                                Text("MOD", style = MaterialTheme.typography.labelSmall, color = RexCyanMint)
                            }
                        }
                    }
                }
            }

            if (selectedFile != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedFile.path,
                        style = MaterialTheme.typography.labelMedium,
                        color = RexElectricBlue,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = showDiffMode,
                            onClick = {
                                showDiffMode = !showDiffMode
                                isEditing = false
                            },
                            label = { Text("Diff") },
                            leadingIcon = { Icon(Icons.Filled.Difference, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("toggle_diff_button")
                        )
                        if (!showDiffMode) {
                            OutlinedButton(
                                onClick = {
                                    if (isEditing) {
                                        onSaveManualEdit(selectedFile.path, editorText)
                                        isEditing = false
                                    } else {
                                        isEditing = true
                                    }
                                },
                                modifier = Modifier.testTag("edit_save_file_button")
                            ) {
                                Icon(
                                    if (isEditing) Icons.Filled.Save else Icons.Filled.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (isEditing) "Save" else "Edit")
                            }
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF060A13),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                ) {
                    when {
                        showDiffMode -> {
                            val diffLines = remember(selectedFile.previousContent, selectedFile.content) {
                                DiffAndZipExporter.computeLineDiff(
                                    selectedFile.previousContent ?: "",
                                    selectedFile.content
                                )
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(10.dp)
                            ) {
                                itemsIndexed(diffLines) { _, line ->
                                    val bg = when (line.type) {
                                        DiffLineType.ADDED -> RexCyanMint.copy(alpha = 0.16f)
                                        DiffLineType.REMOVED -> RexErrorCoral.copy(alpha = 0.18f)
                                        DiffLineType.CONTEXT -> Color.Transparent
                                    }
                                    val prefix = when (line.type) {
                                        DiffLineType.ADDED -> "+"
                                        DiffLineType.REMOVED -> "-"
                                        DiffLineType.CONTEXT -> " "
                                    }
                                    val fg = when (line.type) {
                                        DiffLineType.ADDED -> Color(0xFF6EE7B7)
                                        DiffLineType.REMOVED -> Color(0xFFFCA5A5)
                                        DiffLineType.CONTEXT -> Color(0xFFCBD5E1)
                                    }
                                    Text(
                                        text = "${line.oldLineNum?.toString()?.padStart(3) ?: "   "} ${line.newLineNum?.toString()?.padStart(3) ?: "   "} $prefix ${line.text}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = fg,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(bg)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        isEditing -> {
                            OutlinedTextField(
                                value = editorText,
                                onValueChange = { editorText = it },
                                textStyle = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = Color(0xFFF1F5F9)
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp)
                                    .testTag("code_editor_textfield")
                            )
                        }

                        else -> {
                            val lines = remember(selectedFile.content) { selectedFile.content.lines() }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                itemsIndexed(lines) { index, line ->
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "${index + 1}".padStart(3),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF64748B),
                                            modifier = Modifier.width(34.dp)
                                        )
                                        Text(
                                            text = highlightCodeLine(line),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val KOTLIN_KEYWORDS = setOf(
    "package", "import", "class", "data", "object", "interface", "fun", "val", "var",
    "return", "if", "else", "when", "for", "while", "private", "override", "suspend",
    "sealed", "enum", "true", "false", "null", "Composable"
)

private fun highlightCodeLine(line: String) = buildAnnotatedString {
    val trimmed = line.trimStart()
    if (trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("<!--")) {
        withStyle(SpanStyle(color = Color(0xFF64748B))) { append(line) }
        return@buildAnnotatedString
    }
    val tokens = Regex("(@\\w+|\"[^\"]*\"|\\b[A-Za-z_][A-Za-z0-9_]*\\b|\\s+|.)").findAll(line)
    tokens.forEach { match ->
        val t = match.value
        val color = when {
            t.startsWith("@") -> RexNeonPurple
            t.startsWith("\"") -> Color(0xFF6EE7B7)
            t in KOTLIN_KEYWORDS -> RexElectricBlue
            t.firstOrNull()?.isUpperCase() == true -> Color(0xFFFDE68A)
            else -> Color(0xFFE2E8F0)
        }
        withStyle(SpanStyle(color = color, fontWeight = if (t in KOTLIN_KEYWORDS) FontWeight.SemiBold else FontWeight.Normal)) {
            append(t)
        }
    }
}

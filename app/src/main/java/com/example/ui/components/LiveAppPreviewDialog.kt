package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.viewmodel.ActiveWorkspaceState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveAppPreviewDialog(
    workspace: ActiveWorkspaceState,
    onDismiss: () -> Unit
) {
    val tokens = remember(workspace.screenshotReport) {
        workspace.screenshotReport?.screens
            ?.flatMap { it.colorTokens }
            ?.mapNotNull { parseHexColorOrNull(it) }
            .orEmpty()
    }
    val bgColor = tokens.getOrNull(0) ?: Color(0xFF070B14)
    val accentColor = tokens.getOrNull(1) ?: Color(0xFF38BDF8)
    val surfaceColor = tokens.getOrNull(2) ?: Color(0xFF0F172A)
    val isDarkBg = remember(bgColor) {
        val lum = 0.299f * bgColor.red + 0.587f * bgColor.green + 0.114f * bgColor.blue
        lum < 0.5f
    }
    val textPrimary = if (isDarkBg) Color(0xFFF8FAFC) else Color(0xFF0F172A)
    val textSecondary = if (isDarkBg) Color(0xFF94A3B8) else Color(0xFF475569)

    val appTitle = remember(workspace) {
        workspace.apkReport?.packageName?.substringAfterLast('.')?.takeIf { it.isNotBlank() && it != "Unknown" }
            ?: workspace.projectName.ifBlank { "Reconstructed App" }
    }

    val previewTabs = remember(workspace) {
        buildList {
            workspace.screenshotReport?.screens?.forEach { add(it.screenName) }
            workspace.apkReport?.activities?.forEach { act ->
                val short = act.substringAfterLast('.').removeSuffix("Activity").ifBlank { "Home" }
                if (none { it.equals(short, ignoreCase = true) }) add(short)
            }
            if (isEmpty()) {
                add("Home")
                add("Features")
                add("Modules")
            }
        }.take(4)
    }

    var activeTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var actionClicks by remember { mutableIntStateOf(0) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bgColor
        ) {
            Scaffold(
                containerColor = bgColor,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = appTitle,
                                    color = textPrimary,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "LIVE RECONSTRUCTED PREVIEW",
                                    color = accentColor,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_live_preview_button")
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Close live preview",
                                    tint = textPrimary
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = surfaceColor)
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = surfaceColor) {
                        previewTabs.forEachIndexed { idx, label ->
                            NavigationBarItem(
                                selected = activeTab == idx,
                                onClick = { activeTab = idx },
                                icon = {
                                    Icon(
                                        Icons.Filled.Apps,
                                        contentDescription = label,
                                        tint = if (activeTab == idx) accentColor else textSecondary
                                    )
                                },
                                label = {
                                    Text(
                                        text = label.take(12),
                                        color = if (activeTab == idx) accentColor else textSecondary,
                                        maxLines = 1
                                    )
                                }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                val currentScreenTitle = previewTabs.getOrElse(activeTab) { "Home" }
                val matchedVision = workspace.screenshotReport?.screens?.getOrNull(activeTab)
                val archItems = workspace.apkReport?.architectureGraph.orEmpty()
                val endpoints = workspace.apkReport?.apiEndpointsFound.orEmpty()
                val features = workspace.modificationReport?.existingFeatures.orEmpty()

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = surfaceColor),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = currentScreenTitle,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = textPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Surface(
                                        color = accentColor.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(999.dp)
                                    ) {
                                        Text(
                                            text = "v${workspace.versions.getOrNull(workspace.activeVersionIndex)?.versionNumber ?: 1}",
                                            color = accentColor,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = matchedVision?.layoutSummary
                                        ?: workspace.modificationReport?.existingArchitecture
                                        ?: "Interactive Compose shell generated from analyzed binary & UI layout.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = textSecondary
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = { actionClicks++ },
                                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("preview_primary_cta")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(
                                        text = if (actionClicks == 0) "Test $currentScreenTitle Action"
                                        else "$currentScreenTitle Triggered ($actionClicks)"
                                    )
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Search recovered screens, modules & APIs...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    if (matchedVision != null && matchedVision.components.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text("UI Components", style = MaterialTheme.typography.titleSmall, color = accentColor)
                                    Spacer(Modifier.height(6.dp))
                                    matchedVision.components.forEach { comp ->
                                        Text("• $comp", style = MaterialTheme.typography.bodySmall, color = textPrimary)
                                    }
                                }
                            }
                        }
                    }

                    if (archItems.isNotEmpty()) {
                        item {
                            Text("Recovered App Architecture", style = MaterialTheme.typography.titleSmall, color = accentColor)
                        }
                        items(archItems.filter { searchQuery.isBlank() || it.contains(searchQuery, true) }) { layer ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.Layers, contentDescription = null, tint = accentColor, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(10.dp))
                                    Text(layer, style = MaterialTheme.typography.bodySmall, color = textPrimary)
                                }
                            }
                        }
                    }

                    if (endpoints.isNotEmpty()) {
                        item {
                            Text("Recovered Endpoints", style = MaterialTheme.typography.titleSmall, color = accentColor)
                        }
                        items(endpoints.filter { searchQuery.isBlank() || it.contains(searchQuery, true) }.take(8)) { url ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = textSecondary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    if (archItems.isEmpty() && features.isNotEmpty()) {
                        items(features.filter { searchQuery.isBlank() || it.contains(searchQuery, true) }) { feat ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = feat,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = textPrimary,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseHexColorOrNull(raw: String): Color? {
    val clean = raw.trim().removePrefix("#")
    if (clean.length != 6 && clean.length != 8) return null
    val parsed = clean.toLongOrNull(16) ?: return null
    val argb = if (clean.length == 6) (0xFF000000L or parsed).toInt() else parsed.toInt()
    return Color(argb)
}

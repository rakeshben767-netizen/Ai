package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Html
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.RexLocalSettings
import com.example.domain.model.RexProjectEntity
import com.example.domain.model.RexUserProfile
import com.example.domain.model.SourceInputType
import com.example.ui.components.RexGlassCard
import com.example.ui.components.RexSectionHeader
import com.example.ui.theme.RexCyanMint
import com.example.ui.theme.RexElectricBlue
import com.example.ui.theme.RexNeonPurple
import com.example.viewmodel.DataUiState

private data class LaunchToolItem(
    val type: SourceInputType?,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    userProfile: RexUserProfile?,
    settings: RexLocalSettings,
    projectsState: DataUiState<List<RexProjectEntity>>,
    onSelectInputType: (SourceInputType) -> Unit,
    onOpenChat: () -> Unit,
    onOpenProject: (RexProjectEntity) -> Unit,
    onDeleteProject: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    val launchTools = remember {
        listOf(
            LaunchToolItem(SourceInputType.APK_WITH_SCREENSHOTS, "APK + UI Studio", "Combine APK + screenshots", Icons.Filled.Android, RexElectricBlue, "launch_apk_with_screenshots"),
            LaunchToolItem(SourceInputType.APK_FILE, "Upload APK", "Binary manifest & DEX parser", Icons.Filled.Android, RexCyanMint, "launch_apk_file"),
            LaunchToolItem(SourceInputType.SCREENSHOTS, "Screenshots", "UI colors & screen extractor", Icons.Filled.Image, RexNeonPurple, "launch_screenshots"),
            LaunchToolItem(SourceInputType.APK_URL, "APK URL", "Fetch & inspect remote APK", Icons.Filled.Link, RexNeonPurple, "launch_apk_url"),
            LaunchToolItem(SourceInputType.GITHUB_URL, "GitHub Repo", "Tree, deps & code audit", Icons.Filled.Code, RexCyanMint, "launch_github_url"),
            LaunchToolItem(SourceInputType.GITHUB_ZIP, "Project ZIP", "Android Studio / source ZIP", Icons.Filled.FolderZip, RexNeonPurple, "launch_project_zip"),
            LaunchToolItem(SourceInputType.WEBSITE_URL, "Website URL", "HTML, CSS, JS & frameworks", Icons.Filled.Public, RexElectricBlue, "launch_website_url"),
            LaunchToolItem(null, "AI Architect", "Cloud Q&A & deep reasoning", Icons.Filled.AutoAwesome, RexNeonPurple, "launch_ai_chat")
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
                    .clip(RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_rex_hero_banner_1797324509821),
                    contentDescription = "REX AI command center backdrop",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xE6070B14), Color(0x99070B14))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "REX AI COMMAND",
                                style = MaterialTheme.typography.labelMedium,
                                color = RexElectricBlue
                            )
                            Text(
                                text = "Welcome, ${userProfile?.displayName?.ifBlank { "Architect" } ?: "Architect"}",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            color = RexCyanMint.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, RexCyanMint.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(RexCyanMint)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = settings.aiEngineMode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Text(
                        text = "Inspect authorized APKs, screenshots, websites & repos — reconstruct clean Kotlin/Compose apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }
        }

        item {
            RexSectionHeader(
                title = "Reverse Engineering Suite",
                subtitle = "Choose an authorized source material to analyze",
                icon = Icons.Filled.Terminal
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 2
            ) {
                launchTools.forEach { tool ->
                    Card(
                        modifier = Modifier
                            .weight(1f, fill = true)
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                if (tool.type != null) onSelectInputType(tool.type) else onOpenChat()
                            }
                            .testTag(tool.testTag),
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
                        ),
                        border = BorderStroke(1.dp, tool.accent.copy(alpha = 0.35f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(tool.accent.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(tool.icon, contentDescription = tool.title, tint = tool.accent, modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = tool.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tool.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            RexSectionHeader(
                title = "Project History",
                subtitle = "Cloud-synced analysis reports & generated reconstructions",
                icon = Icons.Filled.History
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search projects or package names...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("project_search_input"),
                shape = RoundedCornerShape(14.dp)
            )
        }

        when (projectsState) {
            is DataUiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            is DataUiState.Error -> {
                item {
                    RexGlassCard {
                        Text(
                            text = "Unable to sync project history: ${projectsState.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            is DataUiState.Success -> {
                val filtered = projectsState.data.filter {
                    searchQuery.isBlank() ||
                        it.name.contains(searchQuery, ignoreCase = true) ||
                        it.apkPackageName.contains(searchQuery, ignoreCase = true) ||
                        it.sourceType.contains(searchQuery, ignoreCase = true)
                }

                if (filtered.isEmpty()) {
                    item {
                        RexGlassCard {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_rex_empty_lab_1797324509453),
                                    contentDescription = "Empty REX analysis lab",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(140.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = "No projects yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Tap any tool above to inspect an authorized APK, screenshot, website, or GitHub repository.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { project ->
                        RexGlassCard(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onOpenProject(project) }
                                .testTag("project_card_${project.id}")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(6.dp)
                                        ) {
                                            Text(
                                                text = project.sourceType.replace('_', ' '),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "v${project.activeVersion} • ${project.fileCount} files",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = project.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (project.apkPackageName.isNotBlank()) {
                                        Text(
                                            text = project.apkPackageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (project.summary.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = project.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onDeleteProject(project.id) },
                                    modifier = Modifier.testTag("delete_project_${project.id}")
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Delete project",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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

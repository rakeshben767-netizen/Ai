package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AiEngineMode
import com.example.data.prefs.RexLocalSettings
import com.example.domain.model.BackendJobEntity
import com.example.domain.model.JobStatus
import com.example.domain.model.PlatformSettingsEntity
import com.example.domain.model.RexProjectEntity
import com.example.domain.model.RexUserProfile
import com.example.ui.components.RexGlassCard
import com.example.ui.components.RexSectionHeader
import com.example.ui.theme.RexCyanMint
import com.example.ui.theme.RexElectricBlue
import com.example.ui.theme.RexErrorCoral
import com.example.ui.theme.RexNeonPurple
import com.example.viewmodel.DataUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminAndSettingsScreen(
    userProfile: RexUserProfile?,
    userEmail: String,
    isAdmin: Boolean,
    firebaseConnected: Boolean,
    settings: RexLocalSettings,
    platformSettings: PlatformSettingsEntity,
    adminUsersState: DataUiState<List<RexUserProfile>>,
    adminProjectsState: DataUiState<List<RexProjectEntity>>,
    adminJobsState: DataUiState<List<BackendJobEntity>>,
    onToggleDarkTheme: (Boolean) -> Unit,
    onSelectAiMode: (AiEngineMode) -> Unit,
    onSaveServerSettings: (String, String, String, String) -> Unit,
    onToggleUserBlocked: (String, Boolean) -> Unit,
    onSavePlatformSettings: (String, Long, Boolean, Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    var customUrl by remember(settings.customEndpointUrl) { mutableStateOf(settings.customEndpointUrl) }
    var customModel by remember(settings.customModelName) { mutableStateOf(settings.customModelName) }
    var customKey by remember(settings.customApiKey) { mutableStateOf(settings.customApiKey) }
    var backendUrl by remember(settings.backendApiUrl) { mutableStateOf(settings.backendApiUrl) }
    var showCustomFields by remember(settings.aiEngineMode, settings.customEndpointUrl) {
        mutableStateOf(
            settings.aiEngineMode == AiEngineMode.CUSTOM_ENDPOINT ||
                settings.customEndpointUrl.isNotBlank() ||
                settings.backendApiUrl.isNotBlank()
        )
    }

    var globalDefaultModel by remember(platformSettings.defaultModel) { mutableStateOf(platformSettings.defaultModel) }
    var globalMaxMb by remember(platformSettings.maxUploadMb) { mutableStateOf(platformSettings.maxUploadMb.toString()) }
    var globalCustomEnabled by remember(platformSettings.customEndpointsEnabled) { mutableStateOf(platformSettings.customEndpointsEnabled) }
    var globalMaintenance by remember(platformSettings.maintenanceMode) { mutableStateOf(platformSettings.maintenanceMode) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            RexGlassCard(highlightAccent = true) {
                RexSectionHeader(
                    title = userProfile?.displayName?.ifBlank { "REX Architect" } ?: "REX Architect",
                    subtitle = userEmail.ifBlank { userProfile?.email.orEmpty() },
                    icon = Icons.Filled.Person,
                    trailing = {
                        Surface(
                            color = if (isAdmin) RexNeonPurple.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                text = (userProfile?.role ?: if (isAdmin) "owner" else "user").uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isAdmin) RexNeonPurple else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatChip("Projects", (userProfile?.projectsCount ?: 0L).toString(), Modifier.weight(1f))
                    StatChip("APKs", (userProfile?.apkUploadsCount ?: 0L).toString(), Modifier.weight(1f))
                    StatChip("AI Calls", (userProfile?.aiRequestsCount ?: 0L).toString(), Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sign_out_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }

        item {
            RexGlassCard {
                RexSectionHeader(
                    title = "Appearance & Theme",
                    subtitle = "Default futuristic dark navy or high-clarity light mode",
                    icon = Icons.Filled.Palette
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Futuristic Dark Navy Theme", style = MaterialTheme.typography.bodyMedium)
                        Text("Electric blue & purple accent palette", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = settings.darkTheme,
                        onCheckedChange = onToggleDarkTheme,
                        modifier = Modifier.testTag("theme_switch")
                    )
                }
            }
        }

        item {
            RexGlassCard {
                RexSectionHeader(
                    title = "AI & Reverse Engineering Engine",
                    subtitle = "Built-in Cloud + On-Device engine requires zero external server setup",
                    icon = Icons.Filled.Dns
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = RexCyanMint.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, RexCyanMint.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = when {
                                settings.aiEngineMode == AiEngineMode.CUSTOM_ENDPOINT && settings.customEndpointUrl.isNotBlank() ->
                                    "Active: Custom AI Server (${settings.customModelName})"
                                firebaseConnected ->
                                    "Connected: Firebase AI Logic (Gemini) + On-Device Analyzer"
                                else ->
                                    "Ready: On-Device Reverse Engineering Engine Active"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = RexCyanMint
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (firebaseConnected) {
                                "Gemini AI, APK binary/DEX inspection, Screenshot Vision, Live App Preview, and ZIP export are all active."
                            } else {
                                "APK binary/DEX inspection, Screenshot color/layout extraction, Live App Preview, and Android Studio ZIP export all work automatically without any external URL."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AiEngineMode.entries.forEach { mode ->
                        FilterChip(
                            selected = settings.aiEngineMode == mode,
                            onClick = {
                                onSelectAiMode(mode)
                                if (mode == AiEngineMode.CUSTOM_ENDPOINT) showCustomFields = true
                            },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("ai_mode_${mode.name}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showCustomFields = !showCustomFields },
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text(
                        if (showCustomFields) "Hide Optional Custom Server Settings"
                        else "Configure Optional Custom Server (Advanced)"
                    )
                }
                if (showCustomFields) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        label = { Text("Custom OpenAI / vLLM Endpoint URL (optional)") },
                        placeholder = { Text("https://ai.yourdomain.com/v1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customModel,
                        onValueChange = { customModel = it },
                        label = { Text("Custom Model ID (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customKey,
                        onValueChange = { customKey = it },
                        label = { Text("Custom Endpoint Bearer Token (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = backendUrl,
                        onValueChange = { backendUrl = it },
                        label = { Text("REX FastAPI Build Worker URL (optional)") },
                        placeholder = { Text("https://api.yourdomain.com") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { onSaveServerSettings(customUrl, customModel, customKey, backendUrl) },
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_server_settings_button")
                    ) {
                        Text("Save Optional Server Configuration")
                    }
                }
            }
        }

        if (isAdmin) {
            item {
                RexSectionHeader(
                    title = "Super Admin Console",
                    subtitle = "Protected by server-side Firestore rules & owner verification",
                    icon = Icons.Filled.AdminPanelSettings
                )
            }

            item {
                val users = (adminUsersState as? DataUiState.Success)?.data.orEmpty()
                val projects = (adminProjectsState as? DataUiState.Success)?.data.orEmpty()
                val jobs = (adminJobsState as? DataUiState.Success)?.data.orEmpty()
                val failedJobs = jobs.count { it.status == JobStatus.FAILED.name }

                RexGlassCard(highlightAccent = true) {
                    Text("Platform Telemetry", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatChip("Users", users.size.toString(), Modifier.weight(1f))
                        StatChip("Active", users.count { it.status == "active" }.toString(), Modifier.weight(1f))
                        StatChip("Projects", projects.size.toString(), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatChip("Jobs", jobs.size.toString(), Modifier.weight(1f))
                        StatChip("Errors", failedJobs.toString(), Modifier.weight(1f))
                        StatChip("APKs", projects.count { it.sourceType.startsWith("APK") }.toString(), Modifier.weight(1f))
                    }
                }
            }

            item {
                RexGlassCard {
                    Text("Global Platform Settings", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = globalDefaultModel,
                        onValueChange = { globalDefaultModel = it },
                        label = { Text("Default AI Model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = globalMaxMb,
                        onValueChange = { globalMaxMb = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Max Upload Size (MB)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Allow Custom AI Endpoints", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = globalCustomEnabled, onCheckedChange = { globalCustomEnabled = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Maintenance Mode", style = MaterialTheme.typography.bodySmall)
                        Switch(checked = globalMaintenance, onCheckedChange = { globalMaintenance = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onSavePlatformSettings(
                                globalDefaultModel.ifBlank { "gemini-4-hydrogen" },
                                globalMaxMb.toLongOrNull() ?: 50L,
                                globalCustomEnabled,
                                globalMaintenance
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_platform_settings_button")
                    ) {
                        Text("Update Global Settings")
                    }
                }
            }

            when (adminUsersState) {
                is DataUiState.Success -> {
                    item {
                        Text("Registered Users (${adminUsersState.data.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    items(adminUsersState.data, key = { it.id }) { u ->
                        val isBlocked = u.status.equals("blocked", ignoreCase = true)
                        RexGlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(u.displayName.ifBlank { u.email }, style = MaterialTheme.typography.titleSmall)
                                    Text(u.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(
                                        "Role: ${u.role} • Status: ${u.status} • Projects: ${u.projectsCount} • AI: ${u.aiRequestsCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isBlocked) RexErrorCoral else RexCyanMint
                                    )
                                }
                                if (u.role != "owner") {
                                    Button(
                                        onClick = { onToggleUserBlocked(u.id, !isBlocked) },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isBlocked) RexCyanMint else RexErrorCoral
                                        ),
                                        modifier = Modifier.testTag("toggle_block_${u.id}")
                                    ) {
                                        Text(if (isBlocked) "Unblock" else "Block")
                                    }
                                }
                            }
                        }
                    }
                }
                is DataUiState.Error -> {
                    item {
                        RexGlassCard {
                            Text("Admin users query error: ${adminUsersState.message}", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                DataUiState.Loading -> {}
            }

            if (adminJobsState is DataUiState.Success && adminJobsState.data.isNotEmpty()) {
                item {
                    Text("Recent Backend / Analysis Jobs", style = MaterialTheme.typography.titleMedium)
                }
                items(adminJobsState.data.take(15), key = { it.id }) { job ->
                    RexGlassCard {
                        Text("${job.projectName} (${job.sourceType})", style = MaterialTheme.typography.titleSmall)
                        Text("Status: ${job.status} • ${job.progress}%", style = MaterialTheme.typography.labelSmall, color = RexElectricBlue)
                        if (job.logsSummary.isNotBlank()) {
                            Text(job.logsSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (job.errorMessage.isNotBlank()) {
                            Text("Error: ${job.errorMessage}", style = MaterialTheme.typography.bodySmall, color = RexErrorCoral)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = RexElectricBlue)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

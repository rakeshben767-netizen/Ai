package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.model.ChatMessageItem
import com.example.ui.components.RexGlassCard
import com.example.ui.components.RexSectionHeader
import com.example.ui.theme.RexCyanMint
import com.example.ui.theme.RexElectricBlue
import com.example.ui.theme.RexNeonPurple
import com.example.viewmodel.ActiveWorkspaceState

@Composable
fun ArchitectChatScreen(
    workspace: ActiveWorkspaceState,
    isCloudChatReady: Boolean = true,
    onSendMessage: (text: String, useDeepThinking: Boolean, useSearchGrounding: Boolean) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var useDeepThinking by remember { mutableStateOf(false) }
    var useSearchGrounding by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(workspace.chatMessages.size, workspace.streamingReply) {
        val targetIndex = (workspace.chatMessages.size - 1).coerceAtLeast(0)
        if (workspace.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(targetIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        RexSectionHeader(
            title = "AI Architect Chat",
            subtitle = "Context: ${workspace.projectName}",
            icon = Icons.Filled.AutoAwesome
        )

        Spacer(Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = useDeepThinking,
                onClick = {
                    useDeepThinking = !useDeepThinking
                    if (useDeepThinking) useSearchGrounding = false
                },
                label = { Text("High Thinking (Carbon)") },
                leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("toggle_high_thinking")
            )
            FilterChip(
                selected = useSearchGrounding,
                onClick = {
                    useSearchGrounding = !useSearchGrounding
                    if (useSearchGrounding) useDeepThinking = false
                },
                label = { Text("Google Search Grounding") },
                leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.testTag("toggle_search_grounding")
            )
        }

        Spacer(Modifier.height(8.dp))

        if (!isCloudChatReady) {
            RexGlassCard {
                Text("On-Device Engine Active", style = MaterialTheme.typography.titleSmall, color = RexCyanMint)
                Spacer(Modifier.height(4.dp))
                Text(
                    "APK binary/DEX reverse engineering, UI screenshot color/layout extraction, Live App Preview, and ZIP export all work offline. Connect Firebase (google-services.json) or an optional Custom Endpoint in Settings for live cloud Q&A.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (workspace.chatMessages.isEmpty() && workspace.streamingReply == null) {
                item {
                    RexGlassCard(highlightAccent = true) {
                        Text("REX AI Software Architect", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Ask questions about your active APK, screenshots, website, or repository. Toggle High Thinking for deep architectural reasoning or Google Search Grounding for live SDK/CVE lookup.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Explain the APK architecture & permissions",
                                "Audit potential security risks",
                                "Suggest Material 3 Compose navigation",
                                "Latest Android Credential Manager best practices"
                            ).forEach { prompt ->
                                Surface(
                                    onClick = {
                                        onSendMessage(prompt, useDeepThinking, useSearchGrounding)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    border = BorderStroke(1.dp, RexElectricBlue.copy(alpha = 0.4f))
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            items(workspace.chatMessages, key = { it.id }) { msg ->
                ChatBubble(msg)
            }

            if (workspace.streamingReply != null) {
                item {
                    ChatBubble(
                        ChatMessageItem(
                            id = "streaming",
                            role = "model",
                            content = workspace.streamingReply.ifBlank { "Thinking..." },
                            modelUsed = if (useDeepThinking) "gemini-4-carbon (High Thinking)" else "Streaming...",
                            usedDeepThinking = useDeepThinking,
                            usedSearchGrounding = useSearchGrounding
                        )
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Ask REX AI about code, UI, or architecture...") },
                maxLines = 4,
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field"),
                shape = RoundedCornerShape(16.dp)
            )

            IconButton(
                onClick = {
                    val msg = inputText
                    inputText = ""
                    onSendMessage(msg, useDeepThinking, useSearchGrounding)
                },
                enabled = !workspace.isChatBusy && inputText.isNotBlank(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = RexElectricBlue,
                    contentColor = Color(0xFF001822)
                ),
                modifier = Modifier
                    .size(50.dp)
                    .testTag("chat_send_button")
            ) {
                if (workspace.isChatBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color(0xFF001822))
                } else {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send message")
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessageItem) {
    val isUser = message.role == "user"
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 520.dp),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = if (isUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(
                1.dp,
                if (isUser) RexElectricBlue.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            )
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                if (!isUser && message.modelUsed.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = message.modelUsed,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.usedDeepThinking) RexNeonPurple else RexElectricBlue
                        )
                        if (message.usedSearchGrounding) {
                            Spacer(Modifier.width(6.dp))
                            Text("• Grounded", style = MaterialTheme.typography.labelSmall, color = RexCyanMint)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                if (message.groundingSources.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Sources:", style = MaterialTheme.typography.labelSmall, color = RexCyanMint)
                    message.groundingSources.take(5).forEach { src ->
                        Text(
                            text = "• $src",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.domain.model.AiProviderConfig
import com.kestrel.domain.model.AiProviderType

/**
 * Multi-AI Curator & Chat Screen for Phone and Android TV.
 * Configure Gemini, OpenAI, Anthropic Claude, Groq, OpenRouter, or local Ollama,
 * talk directly for latest releases, and receive proactive "Maybe you'll like..." notifications.
 */
@Composable
fun AiCuratorPage(
    isTv: Boolean = false,
    onBack: () -> Unit,
    onOpenSearchForPick: (String) -> Unit,
    viewModel: KestrelNextViewModel = hiltViewModel()
) {
    val prefs by viewModel.aiPreferences.collectAsState()
    val messages by viewModel.aiChatMessages.collectAsState()
    val picks by viewModel.aiLatestRecommendations.collectAsState()
    val ui by viewModel.aiUi.collectAsState()
    val colors = KestrelTheme.colors

    var showProviderSettings by remember { mutableStateOf(false) }
    var promptInput by remember { mutableStateOf("") }

    val activeConfig = prefs.providers.firstOrNull { it.provider == prefs.activeProvider }
        ?: AiProviderConfig(prefs.activeProvider)
    var apiKeyField by remember(activeConfig.provider, activeConfig.apiKey) { mutableStateOf(activeConfig.apiKey) }
    var modelField by remember(activeConfig.provider, activeConfig.model) { mutableStateOf(activeConfig.model) }
    var baseUrlField by remember(activeConfig.provider, activeConfig.baseUrl) { mutableStateOf(activeConfig.baseUrl) }

    val quickPrompts = listOf(
        "Best new sci-fi movies & series this month?",
        "Recommend hidden-gem anime like Solo Leveling",
        "Pick a dark fantasy novel or manga for tonight",
        "Surprise me based on my watch history"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .padding(horizontal = if (isTv) 32.dp else 16.dp, vertical = if (isTv) 22.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = if (isTv) Modifier.tvFocusable() else Modifier) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("AI Curator", color = colors.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Active: ${prefs.activeProvider.displayName} (${activeConfig.model})", color = colors.textSecondary, fontSize = 12.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.triggerProactivePicksNow() },
                        enabled = !ui.isGeneratingPicks,
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Icon(Icons.Outlined.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (ui.isGeneratingPicks) "Curating..." else "Pick For Me")
                    }
                    OutlinedButton(
                        onClick = { showProviderSettings = !showProviderSettings },
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Text(if (showProviderSettings) "Hide APIs" else "AI APIs")
                    }
                }
            }
        }

        ui.notice?.let { item { Text(it, color = Color(0xFF4ADE80), fontSize = 13.sp) } }
        ui.error?.let { item { Text(err = it, color = Color(0xFFF87171)) } }

        // Multi-AI Provider Switcher + Config Panel
        if (showProviderSettings) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Multi-AI Provider Setup", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(AiProviderType.entries) { p ->
                            val selected = p == prefs.activeProvider
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colors.accent else colors.surface)
                                    .then(if (isTv) Modifier.tvFocusable() else Modifier)
                                    .clickable { viewModel.selectAiProvider(p) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(p.displayName, color = if (selected) Color.White else colors.textPrimary, fontSize = 12.sp)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = apiKeyField,
                        onValueChange = { apiKeyField = it },
                        label = { Text("${prefs.activeProvider.displayName} API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelField,
                        onValueChange = { modelField = it },
                        label = { Text("Model Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = baseUrlField,
                        onValueChange = { baseUrlField = it },
                        label = { Text("API Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Proactive 'Maybe you'll like' notifications", color = colors.textPrimary, fontSize = 13.sp)
                        Switch(
                            checked = prefs.proactiveNotificationsEnabled,
                            onCheckedChange = { viewModel.setProactiveNotifications(it, prefs.checkIntervalHours) }
                        )
                    }
                    Button(
                        onClick = {
                            viewModel.saveAiProviderConfig(
                                activeConfig.copy(
                                    apiKey = apiKeyField.trim(),
                                    model = modelField.trim().ifBlank { prefs.activeProvider.defaultModel },
                                    baseUrl = baseUrlField.trim().ifBlank { prefs.activeProvider.defaultBaseUrl },
                                    isEnabled = true
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                        modifier = if (isTv) Modifier.tvFocusable() else Modifier
                    ) {
                        Text("Save Provider Configuration")
                    }
                }
            }
        }

        // Quick Prompts (especially effortless on Android TV remote!)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickPrompts) { q ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceLow)
                            .border(1.dp, colors.borderSubtle, RoundedCornerShape(8.dp))
                            .then(if (isTv) Modifier.tvFocusable() else Modifier)
                            .clickable { viewModel.sendAiChat(q) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(q, color = colors.textPrimary, fontSize = 12.sp)
                    }
                }
            }
        }

        // Chat Input Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    placeholder = { Text("Ask AI what to watch or read tonight...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        viewModel.sendAiChat(promptInput)
                        promptInput = ""
                    },
                    enabled = !ui.isSending && promptInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent),
                    modifier = if (isTv) Modifier.tvFocusable() else Modifier
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send")
                }
            }
        }

        // Conversation Messages + Inline Actionable Picks
        items(messages, key = { it.id }) { msg ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (msg.isUser) colors.surfaceHigh else colors.surfaceLow)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (msg.isUser) "You" else "Kestrel AI · ${msg.providerUsed?.displayName ?: "Curator"}",
                    color = if (msg.isUser) colors.accent else colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(msg.text, color = colors.textPrimary, fontSize = 14.sp)
                if (msg.picks.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(msg.picks) { pick ->
                            Column(
                                modifier = Modifier
                                    .width(230.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                    .then(if (isTv) Modifier.tvFocusable() else Modifier)
                                    .clickable { onOpenSearchForPick(pick.searchQuery) }
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(pick.title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    "${pick.mediaType} · ${pick.year ?: "Latest"} · ${pick.matchPercent}% match",
                                    color = colors.accent,
                                    fontSize = 11.sp
                                )
                                Text(pick.reason, color = colors.textSecondary, fontSize = 12.sp, maxLines = 3)
                            }
                        }
                    }
                }
            }
        }

        // Latest Proactive Recommendations Shelf
        if (picks.isNotEmpty()) {
            item {
                Text("Maybe You'll Like", color = colors.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(picks) { pick ->
                        Column(
                            modifier = Modifier
                                .width(240.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceLow)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(10.dp))
                                .then(if (isTv) Modifier.tvFocusable() else Modifier)
                                .clickable { onOpenSearchForPick(pick.searchQuery) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(pick.title, color = colors.textPrimary, fontWeight = FontWeight.Bold)
                            Text("${pick.mediaType} · ${pick.matchPercent}% Match", color = Color(0xFF4ADE80), fontSize = 12.sp)
                            Text(pick.reason, color = colors.textSecondary, fontSize = 12.sp, maxLines = 3)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Text(err: String, color: Color) {
    androidx.compose.material3.Text(text = err, color = color, fontSize = 13.sp)
}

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.WithoutPlatformOverscroll
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.designsystem.kestrelSettingsGlass
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.domain.model.AiProviderConfig
import com.kestrel.domain.model.AiProviderType

@Composable
fun AiCuratorPage(
    isTv: Boolean,
    onBack: () -> Unit,
    onOpenSearchForPick: (String) -> Unit,
    viewModel: KestrelNextViewModel = hiltViewModel()
) = RepoThemeScopeHost { headerTextColor, headerSubtextColor ->
    val prefs by viewModel.aiPreferences.collectAsState()
    val messages by viewModel.aiChatMessages.collectAsState()
    val picks by viewModel.aiLatestPicks.collectAsState()
    val ui by viewModel.aiUi.collectAsState()
    val context = LocalContext.current
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()

    var showApiSetup by remember { mutableStateOf(false) }
    var promptInput by remember { mutableStateOf("") }
    val activeConfig = prefs.providers.firstOrNull { it.provider == prefs.activeProvider }
        ?: AiProviderConfig(prefs.activeProvider)
    val isConfigured = activeConfig.provider == AiProviderType.OLLAMA_LOCAL || activeConfig.apiKey.isNotBlank()
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size)
        }
    }

    if (showApiSetup) {
        AiApiConfigurationScreen(
            prefs = prefs,
            headerTextColor = headerTextColor,
            headerSubtextColor = headerSubtextColor,
            onBack = { showApiSetup = false },
            onOpenUrl = { openExternalUrl(context, it) },
            onSaveConfig = { cfg ->
                viewModel.saveAiProviderConfig(cfg)
                showApiSetup = false
            },
            onSetProactive = { enabled, hours -> viewModel.setProactiveNotifications(enabled, hours) }
        )
        return@RepoThemeScopeHost
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = if (isTv) 32.dp else 16.dp)
            .padding(bottom = navClearance + 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Fixed Header — title gets weight(1f), compact "For You" pill NEVER squishes!
        KestrelSubPageHeader(
            title = "AI Curator",
            subtitle = "${activeConfig.provider.displayName} • ${activeConfig.model}",
            headerTextColor = headerTextColor,
            headerSubtextColor = headerSubtextColor,
            onBack = onBack,
            trailingActions = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    KestrelGlassPillButton(
                        label = "For You",
                        icon = Icons.Outlined.NotificationsActive,
                        busy = ui.isGeneratingPicks,
                        accentTint = colors.accent,
                        onClick = {
                            if (!isConfigured) showApiSetup = true
                            else viewModel.triggerProactivePicksNow()
                        }
                    )
                    KestrelOrbIconButton(
                        icon = Icons.Outlined.Tune,
                        contentDescription = "AI API Settings",
                        onClick = { showApiSetup = true }
                    )
                }
            }
        )

        if (!ui.notice.isNullOrBlank()) {
            KestrelBannerAlert(ui.notice!!, isError = false, onDismiss = viewModel::clearAiBanner)
        }
        if (!ui.error.isNullOrBlank()) {
            KestrelBannerAlert(ui.error!!, isError = true, onDismiss = viewModel::clearAiBanner)
        }

        // Scrollable Chat + Onboarding + Recommendations ABOVE the docked composer bar!
        WithoutPlatformOverscroll {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                flingBehavior = rememberKestrelFling(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                // Inline Free API Setup Card whenever no API key is configured yet
                if (!isConfigured) {
                    item(key = "ai_setup_banner") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                                Text("Connect an AI API in 30 Seconds", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            }
                            Text(
                                "Google Gemini & Groq offer generous FREE API keys. Tap a link below, create a key, then paste it into AI API Settings.",
                                fontSize = 12.5.sp,
                                color = colors.textSecondary,
                                lineHeight = 18.sp
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KestrelGlassPillButton(
                                    label = "Free Gemini Key",
                                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                                    onClick = { openExternalUrl(context, "https://aistudio.google.com/apikey") },
                                    modifier = Modifier.weight(1f)
                                )
                                KestrelGlassPillButton(
                                    label = "Free Groq Key",
                                    icon = Icons.AutoMirrored.Outlined.OpenInNew,
                                    onClick = { openExternalUrl(context, "https://console.groq.com/keys") },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            KestrelGlassPillButton(
                                label = "Configure AI API Key",
                                icon = Icons.Outlined.Key,
                                filled = true,
                                onClick = { showApiSetup = true },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Latest Proactive "Maybe you'll like..." Picks Row
                if (picks.isNotEmpty()) {
                    item(key = "ai_picks_row") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Maybe You'll Like", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = headerTextColor)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(picks, key = { "${it.title}_${it.year ?: 0}_${it.mediaType}" }) { pick ->
                                    Column(
                                        modifier = Modifier
                                            .size(width = 215.dp, height = 118.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .kestrelSettingsGlass(tokens = liquid, cornerRadius = 18.dp, elevated = true)
                                            .clickable { onOpenSearchForPick(pick.title) }
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(pick.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(pick.reason, fontSize = 11.5.sp, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text("${pick.mediaType} • Tap to Watch >", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = colors.accent)
                                    }
                                }
                            }
                        }
                    }
                }

                // Chat Messages
                if (messages.isEmpty()) {
                    item(key = "ai_welcome") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Ask Kestrel AI anything", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Text(
                                "Ask for trending anime, hidden-gem movies, light novels similar to your favorites, or tap 'For You' to get proactive personalized picks.",
                                fontSize = 12.5.sp,
                                color = colors.textSecondary,
                                lineHeight = 18.sp
                            )
                        }
                    }
                } else {
                    items(messages, key = { it.id }) { msg ->
                        val isUser = msg.isUser
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(if (isUser) colors.accentDim else colors.surface)
                                    .border(
                                        1.dp,
                                        if (isUser) colors.accent.copy(alpha = 0.45f) else colors.borderSubtle,
                                        RoundedCornerShape(18.dp)
                                    )
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (isUser) "You" else "${activeConfig.provider.displayName} AI",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isUser) colors.accent else colors.textSecondary
                                )
                                Text(
                                    text = msg.text,
                                    fontSize = 13.5.sp,
                                    color = colors.textPrimary,
                                    lineHeight = 19.sp
                                )
                                if (msg.picks.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(msg.picks, key = { "${it.title}_${it.year ?: 0}_${it.mediaType}" }) { pick ->
                                            KestrelGlassChip(
                                                label = "Watch: ${pick.title}",
                                                selected = true,
                                                onClick = { onOpenSearchForPick(pick.title) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (ui.isSending) {
                    item(key = "ai_typing") {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
                            Text("${activeConfig.provider.displayName} is thinking...", fontSize = 12.5.sp, color = colors.textSecondary)
                        }
                    }
                }
            }
        }

        // Quick Prompt Chips right above Composer
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val quickPrompts = listOf(
                "Best new movies & series this week",
                "Hidden-gem anime like Solo Leveling",
                "Top web novels & manga to read tonight",
                "Surprise me based on my taste"
            )
            items(quickPrompts) { qp ->
                KestrelGlassChip(
                    label = qp,
                    selected = false,
                    onClick = {
                        if (!isConfigured) showApiSetup = true
                        else viewModel.sendAiChat(qp)
                    }
                )
            }
        }

        // Docked Bottom Glass Composer Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .kestrelSettingsGlass(tokens = liquid, cornerRadius = 28.dp, elevated = true)
                .padding(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (messages.isNotEmpty()) {
                KestrelOrbIconButton(
                    icon = Icons.Outlined.DeleteSweep,
                    contentDescription = "Clear Chat",
                    size = 38.dp,
                    onClick = viewModel::clearAiChat
                )
            }
            TextField(
                value = promptInput,
                onValueChange = { promptInput = it },
                placeholder = {
                    Text(
                        if (isConfigured) "Ask AI what to watch or read..." else "Configure AI API key first...",
                        color = colors.textSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.weight(1f),
                maxLines = 3,
                textStyle = TextStyle(fontSize = 14.sp, color = colors.textPrimary),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = colors.accent
                )
            )
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable(enabled = !ui.isSending) {
                        if (!isConfigured) {
                            showApiSetup = true
                        } else if (promptInput.isNotBlank()) {
                            val q = promptInput
                            promptInput = ""
                            viewModel.sendAiChat(q)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Send,
                    contentDescription = "Send",
                    tint = colors.onAccent,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun AiApiConfigurationScreen(
    prefs: com.kestrel.domain.model.AiCuratorPreferences,
    headerTextColor: Color,
    headerSubtextColor: Color,
    onBack: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onSaveConfig: (AiProviderConfig) -> Unit,
    onSetProactive: (Boolean, Int) -> Unit
) {
    val colors = KestrelTheme.colors
    val liquid = KestrelTheme.liquidGlass
    val navClearance = kestrelNavClearance()
    var selectedProvider by remember { mutableStateOf(prefs.activeProvider) }
    val current = prefs.providers.firstOrNull { it.provider == selectedProvider }
        ?: AiProviderConfig(selectedProvider)
    var apiKey by remember(selectedProvider, current.apiKey) { mutableStateOf(current.apiKey) }
    var model by remember(selectedProvider, current.model) { mutableStateOf(current.model) }
    var baseUrl by remember(selectedProvider, current.baseUrl) { mutableStateOf(current.baseUrl) }

    val (portalUrl, guideSteps) = aiProviderGuide(selectedProvider)

    WithoutPlatformOverscroll {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            flingBehavior = rememberKestrelFling(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = navClearance + 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "ai_cfg_header") {
                KestrelSubPageHeader(
                    title = "AI API Settings",
                    subtitle = "Connect Gemini, Groq, OpenRouter, OpenAI, Claude or Local Ollama",
                    headerTextColor = headerTextColor,
                    headerSubtextColor = headerSubtextColor,
                    onBack = onBack
                )
            }

            item(key = "ai_cfg_providers") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AiProviderType.entries, key = { it.name }) { p ->
                        KestrelGlassChip(
                            label = p.displayName,
                            selected = selectedProvider == p,
                            onClick = { selectedProvider = p }
                        )
                    }
                }
            }

            item(key = "ai_cfg_guide") {
                KestrelSetupGuideCard(
                    title = "How to get a ${selectedProvider.displayName} API Key",
                    steps = guideSteps,
                    portalUrl = portalUrl,
                    portalButtonLabel = "Open ${selectedProvider.displayName} API Key Page",
                    onOpenUrl = onOpenUrl
                )
            }

            item(key = "ai_cfg_form") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp, elevated = true)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedProvider != AiProviderType.OLLAMA_LOCAL) {
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("${selectedProvider.displayName} API Key") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            )
                        )
                    }
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary
                        )
                    )
                    KestrelGlassPillButton(
                        label = "Save & Activate ${selectedProvider.displayName}",
                        icon = Icons.Outlined.Key,
                        filled = true,
                        onClick = {
                            onSaveConfig(
                                current.copy(
                                    apiKey = apiKey.trim(),
                                    model = model.trim().ifBlank { selectedProvider.defaultModel },
                                    baseUrl = baseUrl.trim().ifBlank { selectedProvider.defaultBaseUrl },
                                    isEnabled = true
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "ai_cfg_proactive") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .kestrelSettingsGlass(tokens = liquid, cornerRadius = 20.dp)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Proactive 'Maybe you'll like' Notifications", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Text("AI checks new releases and notifies you with personalized picks", fontSize = 12.sp, color = colors.textSecondary)
                        }
                        Switch(
                            checked = prefs.proactiveNotificationsEnabled,
                            onCheckedChange = { onSetProactive(it, prefs.checkIntervalHours) }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(6, 12, 24).forEach { hrs ->
                            KestrelGlassChip(
                                label = "Every ${hrs}h",
                                selected = prefs.checkIntervalHours == hrs,
                                onClick = { onSetProactive(prefs.proactiveNotificationsEnabled, hrs) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun aiProviderGuide(provider: AiProviderType): Pair<String, List<String>> = when (provider) {
    AiProviderType.GEMINI -> "https://aistudio.google.com/apikey" to listOf(
        "Tap 'Open Google Gemini API Key Page' below and sign in with your Google account.",
        "Tap 'Create API Key' (free tier included — no credit card required).",
        "Copy the key starting with AIza... and paste it below, then tap Save."
    )
    AiProviderType.GROQ -> "https://console.groq.com/keys" to listOf(
        "Tap 'Open Groq API Key Page' below and sign in for a free ultra-fast Llama 3.3 key.",
        "Tap 'Create API Key', copy the key starting with gsk_..., and paste it below."
    )
    AiProviderType.OPENROUTER -> "https://openrouter.ai/keys" to listOf(
        "Tap 'Open OpenRouter API Key Page' below to access 100+ free & paid AI models.",
        "Create a key (sk-or-...) and paste it below."
    )
    AiProviderType.OPENAI -> "https://platform.openai.com/api-keys" to listOf(
        "Open OpenAI Platform -> API Keys -> Create new secret key.",
        "Paste your sk-... key below and choose gpt-4o-mini or gpt-4o."
    )
    AiProviderType.ANTHROPIC -> "https://console.anthropic.com/settings/keys" to listOf(
        "Open Anthropic Console -> API Keys -> Create Key.",
        "Paste your sk-ant-... key below."
    )
    AiProviderType.OLLAMA_LOCAL -> "https://ollama.com/download" to listOf(
        "Install Ollama on your PC on the same Wi-Fi and run: OLLAMA_HOST=0.0.0.0 ollama serve",
        "Set Base URL to http://YOUR-PC-IP:11434 and choose any pulled model (e.g. llama3.2). No API key needed!"
    )
}

package com.pyxelor.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pyxelor.app.core.mcp.AiChatClient
import com.pyxelor.app.core.mcp.McpLocalServer
import com.pyxelor.app.core.mcp.McpToolEngine
import com.pyxelor.app.core.security.TokenVault
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.LocalAppLanguage
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.theme.LocalPyxelorColors
import kotlinx.coroutines.launch

data class AiChatBubble(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val toolCalls: List<String> = emptyList()
)

@Composable
fun AiAgentScreen(
    vault: TokenVault,
    toolEngine: McpToolEngine,
    mcpServer: McpLocalServer,
    activeRepoFullName: String?,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = LocalPyxelorColors.current
    val strings = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val scope = rememberCoroutineScope()

    val aiClient = remember(toolEngine) { AiChatClient(toolEngine) }

    var baseUrl by remember { mutableStateOf(vault.getAiBaseUrl()) }
    var apiKey by remember { mutableStateOf(vault.getAiApiKey()) }
    var model by remember { mutableStateOf(vault.getAiModel()) }
    var mcpEnabled by remember { mutableStateOf(mcpServer.isRunning) }
    var showConfig by remember { mutableStateOf(apiKey.isBlank()) }

    var inputText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var currentToolStep by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf<List<AiChatBubble>>(emptyList()) }

    val isFa = language == AppLanguage.PERSIAN

    fun sendPrompt(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty() || isThinking) return
        if (apiKey.isBlank()) {
            showConfig = true
            return
        }
        val history = messages.map { (if (it.isUser) "user" else "assistant") to it.text }
        messages = messages + AiChatBubble(System.currentTimeMillis(), true, clean)
        inputText = ""
        isThinking = true
        currentToolStep = null

        scope.launch {
            aiClient.runAgentTurn(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                userPrompt = clean,
                activeRepo = activeRepoFullName,
                historyMessages = history,
                onToolStep = { step -> currentToolStep = step }
            ).onSuccess { res ->
                messages = messages + AiChatBubble(
                    id = System.currentTimeMillis() + 1,
                    isUser = false,
                    text = res.replyText,
                    toolCalls = res.toolCallsLog
                )
            }.onFailure { err ->
                messages = messages + AiChatBubble(
                    id = System.currentTimeMillis() + 1,
                    isUser = false,
                    text = "Error: ${err.message ?: "Request failed"}"
                )
            }
            currentToolStep = null
            isThinking = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.border)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onClose) {
                Text(strings.back, color = colors.textSecondary)
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isFa) "دستیار هوش مصنوعی • MCP" else "Pyxelor AI • MCP",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1
                )
                Text(
                    text = activeRepoFullName ?: (if (isFa) "همه مخازن (${toolEngine.tools.size} ابزار)" else "All repos (${toolEngine.tools.size} MCP tools)"),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = { showConfig = !showConfig },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(if (isFa) "تنظیمات" else "Config", color = colors.accent)
            }
        }

        if (showConfig) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .border(1.dp, colors.border)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = baseUrl.contains("openai.com"),
                            onClick = {
                                baseUrl = "https://api.openai.com/v1"
                                model = "gpt-4o-mini"
                            },
                            label = { Text("OpenAI") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = baseUrl.contains("generativelanguage.googleapis.com"),
                            onClick = {
                                baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai"
                                model = "gemini-2.5-flash"
                            },
                            label = { Text("Gemini") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = baseUrl.contains("openrouter.ai"),
                            onClick = {
                                baseUrl = "https://openrouter.ai/api/v1"
                                model = "anthropic/claude-3.5-sonnet"
                            },
                            label = { Text("OpenRouter") }
                        )
                    }
                }

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("Base URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("API Key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Local MCP Server Toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.elevated, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isFa) "سرور محلی MCP (JSON-RPC 2.0)" else "Local MCP Server (JSON-RPC 2.0)",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = mcpServer.endpointUrl,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                            color = colors.accent
                        )
                    }
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(mcpServer.endpointUrl))
                        Toast.makeText(context, strings.copied, Toast.LENGTH_SHORT).show()
                    }) {
                        Text(strings.copyAll, color = colors.textSecondary)
                    }
                    Switch(
                        checked = mcpEnabled,
                        onCheckedChange = { on ->
                            mcpEnabled = on
                            vault.setMcpServerEnabled(on)
                            if (on) mcpServer.start(scope) else mcpServer.stop()
                        }
                    )
                }

                Button(
                    onClick = {
                        vault.setAiBaseUrl(baseUrl)
                        vault.setAiApiKey(apiKey)
                        vault.setAiModel(model)
                        showConfig = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Text(if (isFa) "ذخیره تنظیمات" else "Save Settings")
                }
            }
        }

        // Quick prompts when chat is empty
        if (messages.isEmpty()) {
            val quickPrompts = if (isFa) {
                listOf(
                    "آخرین اکشن‌ها و لاگ خطاها رو بررسی کن",
                    "لیست ریلیزها و فایل‌های APK رو نشون بده",
                    "فایل‌های مخزن رو لیست کن و توضیح بده"
                )
            } else {
                listOf(
                    "Check latest Actions runs & logs",
                    "List Releases and APK assets",
                    "List repository files and summarize"
                )
            }
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isFa) "پیشنهادهای سریع:" else "Quick prompts:",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
                quickPrompts.forEach { q ->
                    OutlinedButton(
                        onClick = { sendPrompt(q) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(q, color = colors.textPrimary, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (msg.isUser) Alignment.End else Alignment.Start
                ) {
                    if (msg.toolCalls.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .padding(bottom = 4.dp)
                                .background(colors.elevated, RoundedCornerShape(10.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            msg.toolCalls.forEach { tc ->
                                Text(
                                    text = "⚡ MCP: $tc",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .background(
                                color = if (msg.isUser) colors.accentSoft else colors.surface,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (msg.isUser) colors.accent.copy(alpha = 0.4f) else colors.border,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Text(
                            text = msg.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                }
            }

            if (isThinking) {
                item(key = "thinking") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.elevated, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
                        Text(
                            text = currentToolStep?.let { "MCP → $it" } ?: (if (isFa) "در حال پردازش..." else "Thinking..."),
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Input Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.border)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text(if (isFa) "دستور بده (مثلاً فایل را ویرایش کن...)" else "Ask AI to inspect or edit repo...") },
                maxLines = 3,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            )
            Button(
                onClick = { sendPrompt(inputText) },
                enabled = !isThinking && inputText.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
            ) {
                Text(if (isFa) "ارسال" else "Send")
            }
        }
    }
}

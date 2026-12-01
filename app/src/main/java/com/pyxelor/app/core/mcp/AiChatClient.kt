package com.pyxelor.app.core.mcp

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AiTurnResult(
    val replyText: String,
    val toolCallsLog: List<String>
)

class AiChatClient(
    private val toolEngine: McpToolEngine
) {
    private val client = OkHttpClient.Builder()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.CLEARTEXT))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun runAgentTurn(
        baseUrl: String,
        apiKey: String,
        model: String,
        userPrompt: String,
        activeRepo: String?,
        historyMessages: List<Pair<String, String>>,
        onToolStep: (String) -> Unit
    ): Result<AiTurnResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(apiKey.isNotBlank()) { "API Key is required." }
            val cleanBase = baseUrl.trim().trimEnd('/')
            val endpoint = if (cleanBase.endsWith("/chat/completions")) cleanBase else "$cleanBase/chat/completions"

            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", buildString {
                        append("You are Pyxelor AI, an expert GitHub engineering assistant connected via MCP tools. ")
                        append("You can read/write/delete repository files, inspect commits, read GitHub Actions runs/jobs/logs, rerun workflows, read Releases, and create tags. ")
                        if (!activeRepo.isNullOrBlank()) {
                            append("Current active repository: $activeRepo. ")
                        }
                        append("Reply in the user's language (Persian or English) concisely and clearly.")
                    })
                })
                historyMessages.takeLast(8).forEach { (role, content) ->
                    put(JSONObject().put("role", role).put("content", content))
                }
                put(JSONObject().put("role", "user").put("content", userPrompt))
            }

            val toolsArr = toolEngine.openAiToolsJson()
            val toolLog = mutableListOf<String>()

            for (step in 0 until 8) {
                val payload = JSONObject().apply {
                    put("model", model.ifBlank { "gpt-4o-mini" })
                    put("messages", messages)
                    put("tools", toolsArr)
                    put("tool_choice", "auto")
                }

                val req = Request.Builder()
                    .url(endpoint)
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .build()

                val respJson = client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("AI API ${resp.code}: ${body.take(300)}")
                    }
                    JSONObject(body)
                }

                val msg = respJson.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                val toolCalls = msg.optJSONArray("tool_calls")

                if (toolCalls == null || toolCalls.length() == 0) {
                    val content = msg.optString("content", "").trim()
                    return@runCatching AiTurnResult(content.ifBlank { "Done." }, toolLog)
                }

                messages.put(msg)
                for (i in 0 until toolCalls.length()) {
                    val tc = toolCalls.getJSONObject(i)
                    val tcId = tc.getString("id")
                    val fn = tc.getJSONObject("function")
                    val fnName = fn.getString("name")
                    val argsStr = fn.optString("arguments", "{}")
                    val argsObj = runCatching { JSONObject(argsStr) }.getOrDefault(JSONObject())

                    val stepLabel = "$fnName(${argsObj.optString("path").ifBlank { argsObj.optString("repo").ifBlank { activeRepo.orEmpty() } }})"
                    toolLog.add(stepLabel)
                    onToolStep(stepLabel)

                    val toolOut = toolEngine.callTool(fnName, argsObj, activeRepo).fold(
                        onSuccess = { it },
                        onFailure = { "Error: ${it.message}" }
                    )

                    messages.put(JSONObject().apply {
                        put("role", "tool")
                        put("tool_call_id", tcId)
                        put("content", toolOut)
                    })
                }
            }

            AiTurnResult("Reached maximum tool steps.", toolLog)
        }
    }
}

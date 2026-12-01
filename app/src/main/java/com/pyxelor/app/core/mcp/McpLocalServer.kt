package com.pyxelor.app.core.mcp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

class McpLocalServer(
    private val toolEngine: McpToolEngine,
    private val port: Int = 8765
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    val endpointUrl: String = "http://127.0.0.1:$port/mcp"
    val isRunning: Boolean get() = serverSocket?.isClosed == false

    fun start(scope: CoroutineScope) {
        if (isRunning) return
        acceptJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val ss = ServerSocket(port, 16, InetAddress.getByName("127.0.0.1"))
                serverSocket = ss
                while (isActive && !ss.isClosed) {
                    val client = ss.accept()
                    launch { handleClient(client) }
                }
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"

            var contentLength = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                }
            }

            if (method == "GET") {
                val info = JSONObject().apply {
                    put("name", "pyxelor-mcp")
                    put("version", "1.0.0")
                    put("protocol", "MCP JSON-RPC 2.0")
                    put("toolsCount", toolEngine.tools.size)
                }.toString()
                writeHttp(s, 200, info)
                return
            }

            val bodyChars = CharArray(contentLength)
            var totalRead = 0
            while (totalRead < contentLength) {
                val r = reader.read(bodyChars, totalRead, contentLength - totalRead)
                if (r <= 0) break
                totalRead += r
            }
            val bodyStr = String(bodyChars, 0, totalRead)
            val reqJson = runCatching { JSONObject(bodyStr) }.getOrNull()
            if (reqJson == null) {
                writeHttp(s, 400, jsonRpcError(JSONObject.NULL, -32700, "Parse error"))
                return
            }

            val id = reqJson.opt("id") ?: JSONObject.NULL
            val rpcMethod = reqJson.optString("method")
            val params = reqJson.optJSONObject("params") ?: JSONObject()

            val response = when (rpcMethod) {
                "initialize" -> jsonRpcOk(id, JSONObject().apply {
                    put("protocolVersion", "2024-11-05")
                    put("serverInfo", JSONObject().put("name", "pyxelor-mcp").put("version", "1.0.0"))
                    put("capabilities", JSONObject().put("tools", JSONObject()))
                })
                "notifications/initialized" -> jsonRpcOk(id, JSONObject())
                "tools/list" -> jsonRpcOk(id, JSONObject().put("tools", toolEngine.toolsListJson()))
                "tools/call" -> {
                    val toolName = params.optString("name")
                    val args = params.optJSONObject("arguments") ?: JSONObject()
                    val result = toolEngine.callTool(toolName, args)
                    result.fold(
                        onSuccess = { text ->
                            jsonRpcOk(id, JSONObject().apply {
                                put("content", JSONArray().put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", text)
                                }))
                            })
                        },
                        onFailure = { err ->
                            jsonRpcOk(id, JSONObject().apply {
                                put("isError", true)
                                put("content", JSONArray().put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", err.message ?: "Tool error")
                                }))
                            })
                        }
                    )
                }
                else -> jsonRpcError(id, -32601, "Method not found: $rpcMethod")
            }
            writeHttp(s, 200, response)
        }
    }

    private fun jsonRpcOk(id: Any, result: JSONObject): String = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }.toString()

    private fun jsonRpcError(id: Any, code: Int, message: String): String = JSONObject().apply {
        put("jsonrpc", "2.0")
        put("id", id)
        put("error", JSONObject().put("code", code).put("message", message))
    }.toString()

    private fun writeHttp(socket: Socket, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val headers = "HTTP/1.1 $status OK\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        val out = socket.getOutputStream()
        out.write(headers.toByteArray(Charsets.US_ASCII))
        out.write(bytes)
        out.flush()
    }
}

package com.pyxelor.app.core.network

import androidx.compose.runtime.Immutable
import com.pyxelor.app.core.security.SavedAccount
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

@Immutable
data class DiscoveredRepo(
    val id: Long,
    val fullName: String,
    val name: String,
    val owner: String,
    val cloneUrl: String,
    val defaultBranch: String,
    val isPrivate: Boolean,
    val language: String?
)

@Immutable
data class DiscoveryResult(
    val account: SavedAccount,
    val repos: List<DiscoveredRepo>
)

class GitHubApiClient {

    private val client = OkHttpClient.Builder()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun discoverAccountAndRepos(rawToken: String): Result<DiscoveryResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = rawToken.trim()
                require(token.isNotEmpty()) { "Token cannot be empty" }

                val (userJson, scopesHeader) = getJsonObject("https://api.github.com/user", token)
                val username = userJson.getString("login")
                val avatarUrl = userJson.optString("avatar_url", "")

                val hasPushAccess = if (scopesHeader.isNullOrBlank()) {
                    true
                } else {
                    val scopes = scopesHeader.split(",").map { it.trim() }
                    scopes.contains("repo") || scopes.contains("public_repo")
                }

                val orgsArray = getJsonArray("https://api.github.com/user/orgs", token)
                val orgs = buildList {
                    for (i in 0 until orgsArray.length()) {
                        add(orgsArray.getJSONObject(i).getString("login"))
                    }
                }

                val reposArray = getJsonArray(
                    "https://api.github.com/user/repos?per_page=100&sort=updated&affiliation=owner,collaborator,organization_member",
                    token
                )
                val repos = buildList {
                    for (i in 0 until reposArray.length()) {
                        add(parseRepo(reposArray.getJSONObject(i)))
                    }
                }

                DiscoveryResult(
                    account = SavedAccount(
                        username = username,
                        avatarUrl = avatarUrl,
                        token = token,
                        hasPushAccess = hasPushAccess,
                        orgs = orgs
                    ),
                    repos = repos
                )
            }
        }

    suspend fun createRepository(
        token: String,
        name: String,
        description: String,
        isPrivate: Boolean
    ): Result<DiscoveredRepo> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("name", name.trim())
                put("description", description.trim())
                put("private", isPrivate)
                put("auto_init", true)
            }
            val req = Request.Builder()
                .url("https://api.github.com/user/repos")
                .post(payload.toString().toRequestBody(jsonMedia))
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: ${extractMessage(body)}")
                parseRepo(JSONObject(body))
            }
        }
    }

    private fun parseRepo(obj: JSONObject): DiscoveredRepo {
        val ownerObj = obj.getJSONObject("owner")
        return DiscoveredRepo(
            id = obj.getLong("id"),
            fullName = obj.getString("full_name"),
            name = obj.getString("name"),
            owner = ownerObj.getString("login"),
            cloneUrl = obj.getString("clone_url"),
            defaultBranch = obj.optString("default_branch", "main"),
            isPrivate = obj.optBoolean("private", false),
            language = obj.optString("language").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    private fun getJsonObject(url: String, token: String): Pair<JSONObject, String?> {
        val req = buildRequest(url, token)
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("GitHub API ${resp.code}: ${extractMessage(body)}")
            }
            return JSONObject(body) to resp.header("X-OAuth-Scopes")
        }
    }

    private fun getJsonArray(url: String, token: String): JSONArray {
        val req = buildRequest(url, token)
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("GitHub API ${resp.code}: ${extractMessage(body)}")
            }
            return JSONArray(body)
        }
    }

    private fun buildRequest(url: String, token: String): Request =
        Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()

    private fun extractMessage(body: String): String =
        runCatching { JSONObject(body).optString("message", body) }.getOrDefault(body)
}

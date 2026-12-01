package com.pyxelor.app.core.mcp

import com.pyxelor.app.core.git.GitHubSyncEngine
import com.pyxelor.app.core.storage.RepoStore
import org.json.JSONArray
import org.json.JSONObject

data class McpToolDef(
    val name: String,
    val description: String,
    val properties: Map<String, Pair<String, String>>,
    val required: List<String>
) {
    fun toMcpJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        put("inputSchema", schemaJson())
    }

    fun toOpenAiToolJson(): JSONObject = JSONObject().apply {
        put("type", "function")
        put("function", JSONObject().apply {
            put("name", name)
            put("description", description)
            put("parameters", schemaJson())
        })
    }

    private fun schemaJson(): JSONObject = JSONObject().apply {
        put("type", "object")
        val props = JSONObject()
        properties.forEach { (k, pair) ->
            props.put(k, JSONObject().apply {
                put("type", pair.first)
                put("description", pair.second)
            })
        }
        put("properties", props)
        put("required", JSONArray(required))
    }
}

class McpToolEngine(
    private val syncEngine: GitHubSyncEngine,
    private val repoStore: RepoStore,
    private val tokenProvider: () -> String
) {

    val tools: List<McpToolDef> = listOf(
        McpToolDef(
            name = "list_repos",
            description = "List all synced GitHub repositories for the connected user.",
            properties = emptyMap(),
            required = emptyList()
        ),
        McpToolDef(
            name = "list_files",
            description = "List file paths in a GitHub repository on a branch.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "branch" to ("string" to "Branch name (default: main)")
            ),
            required = listOf("repo")
        ),
        McpToolDef(
            name = "read_file",
            description = "Read the text content of a file in a GitHub repository.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "branch" to ("string" to "Branch name (default: main)"),
                "path" to ("string" to "File path inside the repository")
            ),
            required = listOf("repo", "path")
        ),
        McpToolDef(
            name = "write_file",
            description = "Create or update a file in a GitHub repository and commit it.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "branch" to ("string" to "Branch name (default: main)"),
                "path" to ("string" to "File path inside the repository"),
                "content" to ("string" to "Complete new file content"),
                "message" to ("string" to "Git commit message")
            ),
            required = listOf("repo", "path", "content", "message")
        ),
        McpToolDef(
            name = "delete_file",
            description = "Delete a file from a GitHub repository.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "branch" to ("string" to "Branch name (default: main)"),
                "path" to ("string" to "File path to delete"),
                "message" to ("string" to "Git commit message")
            ),
            required = listOf("repo", "path", "message")
        ),
        McpToolDef(
            name = "list_commits",
            description = "List recent commits on a branch of a repository.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "branch" to ("string" to "Branch name (default: main)")
            ),
            required = listOf("repo")
        ),
        McpToolDef(
            name = "list_workflow_runs",
            description = "List recent GitHub Actions workflow runs for a repository.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)")
            ),
            required = listOf("repo")
        ),
        McpToolDef(
            name = "get_workflow_jobs",
            description = "Get jobs and steps for a specific GitHub Actions workflow run ID.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "run_id" to ("integer" to "Workflow run ID")
            ),
            required = listOf("repo", "run_id")
        ),
        McpToolDef(
            name = "get_job_logs",
            description = "Fetch plain-text logs for a specific GitHub Actions job ID (returns the tail up to 12000 chars).",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "job_id" to ("integer" to "Workflow job ID")
            ),
            required = listOf("repo", "job_id")
        ),
        McpToolDef(
            name = "rerun_workflow",
            description = "Re-run a GitHub Actions workflow run by run_id.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "run_id" to ("integer" to "Workflow run ID")
            ),
            required = listOf("repo", "run_id")
        ),
        McpToolDef(
            name = "list_releases",
            description = "List GitHub Releases and their downloadable assets (including APKs) for a repository.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)")
            ),
            required = listOf("repo")
        ),
        McpToolDef(
            name = "create_tag",
            description = "Create a Git tag (e.g. v2.5.0) on a branch to trigger release workflows.",
            properties = mapOf(
                "repo" to ("string" to "Full repository name (owner/name)"),
                "branch" to ("string" to "Branch name (default: main)"),
                "tag" to ("string" to "Tag name (e.g. v2.5.0)")
            ),
            required = listOf("repo", "tag")
        )
    )

    fun toolsListJson(): JSONArray = JSONArray().apply {
        tools.forEach { put(it.toMcpJson()) }
    }

    fun openAiToolsJson(): JSONArray = JSONArray().apply {
        tools.forEach { put(it.toOpenAiToolJson()) }
    }

    suspend fun callTool(name: String, args: JSONObject, defaultRepo: String? = null): Result<String> {
        val token = tokenProvider()
        if (token.isBlank()) return Result.failure(IllegalStateException("GitHub token is not connected."))
        val repo = args.optString("repo").ifBlank { defaultRepo.orEmpty() }
        val branch = args.optString("branch").ifBlank { "main" }

        return when (name) {
            "list_repos" -> runCatching {
                val list = repoStore.getSavedRepos()
                val arr = JSONArray()
                list.forEach { r ->
                    arr.put(JSONObject().apply {
                        put("fullName", r.fullName)
                        put("defaultBranch", r.defaultBranch)
                        put("private", r.isPrivate)
                        put("language", r.language ?: "")
                    })
                }
                arr.toString()
            }
            "list_files" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                syncEngine.fetchRepoFiles(token, repo, branch).map { files ->
                    val arr = JSONArray()
                    files.take(250).forEach { arr.put("${it.path} (${it.size}B)") }
                    if (files.size > 250) arr.put("... and ${files.size - 250} more files")
                    arr.toString()
                }
            }
            "read_file" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val path = args.optString("path")
                syncEngine.fetchFileText(token, repo, branch, path).map { (text, sha) ->
                    JSONObject().apply {
                        put("path", path)
                        put("sha", sha)
                        put("content", text.take(24000))
                    }.toString()
                }
            }
            "write_file" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val path = args.optString("path")
                val content = args.optString("content")
                val message = args.optString("message").ifBlank { "ai: update $path" }
                val existingSha = syncEngine.fetchFileText(token, repo, branch, path).getOrNull()?.second
                syncEngine.upsertSingleFile(token, repo, branch, path, existingSha, content, message).map { commitSha ->
                    JSONObject().apply {
                        put("ok", true)
                        put("path", path)
                        put("commitSha", commitSha)
                    }.toString()
                }
            }
            "delete_file" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val path = args.optString("path")
                val message = args.optString("message").ifBlank { "ai: delete $path" }
                val existing = syncEngine.fetchFileText(token, repo, branch, path)
                val sha = existing.getOrNull()?.second
                    ?: return Result.failure(IllegalStateException("File not found: $path"))
                syncEngine.deleteFile(token, repo, branch, path, sha, message).map { commitSha ->
                    JSONObject().apply {
                        put("ok", true)
                        put("deleted", path)
                        put("commitSha", commitSha)
                    }.toString()
                }
            }
            "list_commits" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                syncEngine.fetchRecentCommits(token, repo, branch).map { list ->
                    val arr = JSONArray()
                    list.forEach { c ->
                        arr.put(JSONObject().apply {
                            put("sha", c.shortSha)
                            put("message", c.message)
                            put("author", c.author)
                        })
                    }
                    arr.toString()
                }
            }
            "list_workflow_runs" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                syncEngine.fetchWorkflowRuns(token, repo).map { runs ->
                    val arr = JSONArray()
                    runs.forEach { r ->
                        arr.put(JSONObject().apply {
                            put("id", r.id)
                            put("runNumber", r.runNumber)
                            put("name", r.name)
                            put("branch", r.branch)
                            put("status", r.status)
                            put("conclusion", r.conclusion ?: "")
                            put("duration", r.durationText)
                        })
                    }
                    arr.toString()
                }
            }
            "get_workflow_jobs" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val runId = args.optLong("run_id")
                syncEngine.fetchWorkflowJobs(token, repo, runId).map { jobs ->
                    val arr = JSONArray()
                    jobs.forEach { j ->
                        val stepsArr = JSONArray()
                        j.steps.forEach { s ->
                            stepsArr.put("${s.number}. ${s.name} [${s.conclusion ?: s.status}] ${s.durationText}")
                        }
                        arr.put(JSONObject().apply {
                            put("jobId", j.id)
                            put("name", j.name)
                            put("status", j.status)
                            put("conclusion", j.conclusion ?: "")
                            put("steps", stepsArr)
                        })
                    }
                    arr.toString()
                }
            }
            "get_job_logs" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val jobId = args.optLong("job_id")
                syncEngine.fetchJobLogText(token, repo, jobId).map { it.takeLast(12000) }
            }
            "rerun_workflow" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val runId = args.optLong("run_id")
                syncEngine.rerunWorkflow(token, repo, runId).map {
                    JSONObject().put("ok", true).put("rerun", runId).toString()
                }
            }
            "list_releases" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                syncEngine.fetchReleases(token, repo).map { list ->
                    val arr = JSONArray()
                    list.forEach { rel ->
                        val assetsArr = JSONArray()
                        rel.assets.forEach { a -> assetsArr.put("${a.name} (${a.size / 1024}KB, ${a.downloadCount} downloads)") }
                        arr.put(JSONObject().apply {
                            put("tag", rel.tagName)
                            put("name", rel.name)
                            put("publishedAt", rel.publishedAt)
                            put("prerelease", rel.isPrerelease)
                            put("assets", assetsArr)
                            put("notes", rel.body.take(800))
                        })
                    }
                    arr.toString()
                }
            }
            "create_tag" -> {
                requireRepo(repo) ?: return Result.failure(IllegalArgumentException("Missing repo"))
                val tag = args.optString("tag")
                syncEngine.createTag(token, repo, branch, tag).map { created ->
                    JSONObject().put("ok", true).put("tag", created).toString()
                }
            }
            else -> Result.failure(IllegalArgumentException("Unknown tool: $name"))
        }
    }

    private fun requireRepo(repo: String): String? = repo.takeIf { it.contains("/") }
}

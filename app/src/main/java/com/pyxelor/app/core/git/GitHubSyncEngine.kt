package com.pyxelor.app.core.git

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.BufferedOutputStream
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.File
import java.io.OutputStream
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

enum class ZipSyncMode {
    OVERLAY,
    MIRROR
}

@Immutable
data class RepoFileEntry(
    val path: String,
    val type: String,
    val size: Long
)

@Immutable
data class RepoMetadata(
    val stars: Int,
    val forks: Int,
    val openIssues: Int,
    val description: String?
)

@Immutable
data class CommitSummary(
    val sha: String,
    val shortSha: String,
    val message: String,
    val author: String
)

@Immutable
data class CommitFileChange(
    val filename: String,
    val status: String,
    val additions: Int,
    val deletions: Int,
    val patch: String?
)

@Immutable
data class WorkflowRunSummary(
    val id: Long,
    val runNumber: Int,
    val name: String,
    val workflowName: String,
    val branch: String,
    val headSha: String,
    val event: String,
    val status: String,
    val conclusion: String?,
    val htmlUrl: String,
    val createdAt: String,
    val durationText: String
)

@Immutable
data class WorkflowStepSummary(
    val number: Int,
    val name: String,
    val status: String,
    val conclusion: String?,
    val durationText: String
)

@Immutable
data class WorkflowJobSummary(
    val id: Long,
    val name: String,
    val status: String,
    val conclusion: String?,
    val durationText: String,
    val steps: List<WorkflowStepSummary>
)

@Immutable
data class WorkflowArtifact(
    val id: Long,
    val name: String,
    val sizeInBytes: Long,
    val archiveDownloadUrl: String
)

@Immutable
data class ReleaseAsset(
    val id: Long,
    val name: String,
    val size: Long,
    val downloadCount: Int,
    val apiUrl: String,
    val browserDownloadUrl: String
)

@Immutable
data class RepoRelease(
    val id: Long,
    val tagName: String,
    val name: String,
    val body: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val htmlUrl: String,
    val assets: List<ReleaseAsset>
)

class GitHubSyncEngine {

    private val client = OkHttpClient.Builder()
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private fun computeDuration(startIso: String?, endIso: String?): String {
        if (startIso.isNullOrBlank() || endIso.isNullOrBlank() || startIso == "null" || endIso == "null") return ""
        return runCatching {
            val secs = Duration.between(Instant.parse(startIso), Instant.parse(endIso)).seconds.coerceAtLeast(0L)
            if (secs >= 60L) "${secs / 60}m ${secs % 60}s" else "${secs}s"
        }.getOrDefault("")
    }

    suspend fun fetchRepoMetadata(token: String, repoFullName: String): Result<RepoMetadata> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = getJson("https://api.github.com/repos/$repoFullName", token)
                RepoMetadata(
                    stars = json.optInt("stargazers_count", 0),
                    forks = json.optInt("forks_count", 0),
                    openIssues = json.optInt("open_issues_count", 0),
                    description = json.optString("description").takeIf { it.isNotBlank() && it != "null" }
                )
            }
        }

    suspend fun fetchBranches(token: String, repoFullName: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val arr = getJsonArray("https://api.github.com/repos/$repoFullName/branches?per_page=50", token)
                buildList {
                    for (i in 0 until arr.length()) add(arr.getJSONObject(i).getString("name"))
                }
            }
        }

    suspend fun createBranch(
        token: String,
        repoFullName: String,
        fromBranch: String,
        newBranchName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val refJson = getJson("https://api.github.com/repos/$repoFullName/git/ref/heads/$fromBranch", token)
            val sha = refJson.getJSONObject("object").getString("sha")
            val payload = JSONObject().apply {
                put("ref", "refs/heads/$newBranchName")
                put("sha", sha)
            }
            postJson("https://api.github.com/repos/$repoFullName/git/refs", token, payload)
            newBranchName
        }
    }

    suspend fun createPullRequest(
        token: String,
        repoFullName: String,
        title: String,
        headBranch: String,
        baseBranch: String,
        bodyText: String
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("title", title)
                put("head", headBranch)
                put("base", baseBranch)
                put("body", bodyText)
            }
            val resp = postJson("https://api.github.com/repos/$repoFullName/pulls", token, payload)
            resp.getInt("number")
        }
    }

    suspend fun fetchRepoFiles(
        token: String,
        repoFullName: String,
        branch: String
    ): Result<List<RepoFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val treeJson = getJson(
                "https://api.github.com/repos/$repoFullName/git/trees/$branch?recursive=1",
                token
            )
            val arr = treeJson.optJSONArray("tree") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (obj.optString("type") == "blob") {
                        add(
                            RepoFileEntry(
                                path = obj.getString("path"),
                                type = "blob",
                                size = obj.optLong("size", 0L)
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun fetchRecentCommits(
        token: String,
        repoFullName: String,
        branch: String
    ): Result<List<CommitSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = getJsonArray(
                "https://api.github.com/repos/$repoFullName/commits?sha=$branch&per_page=25",
                token
            )
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val sha = obj.getString("sha")
                    val commit = obj.getJSONObject("commit")
                    val authorName = commit.optJSONObject("author")?.optString("name") ?: "Unknown"
                    add(
                        CommitSummary(
                            sha = sha,
                            shortSha = sha.take(7),
                            message = commit.optString("message", "").lines().firstOrNull().orEmpty(),
                            author = authorName
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchCommitChanges(
        token: String,
        repoFullName: String,
        sha: String
    ): Result<List<CommitFileChange>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("https://api.github.com/repos/$repoFullName/commits/$sha", token)
            val files = json.optJSONArray("files") ?: JSONArray()
            buildList {
                for (i in 0 until files.length()) {
                    val f = files.getJSONObject(i)
                    add(
                        CommitFileChange(
                            filename = f.getString("filename"),
                            status = f.optString("status", "modified"),
                            additions = f.optInt("additions", 0),
                            deletions = f.optInt("deletions", 0),
                            patch = f.optString("patch").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchWorkflowRuns(
        token: String,
        repoFullName: String
    ): Result<List<WorkflowRunSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("https://api.github.com/repos/$repoFullName/actions/runs?per_page=20", token)
            val runs = json.optJSONArray("workflow_runs") ?: JSONArray()
            buildList {
                for (i in 0 until runs.length()) {
                    val r = runs.getJSONObject(i)
                    val wfName = r.optString("name", "Workflow")
                    val title = r.optString("display_title").takeIf { it.isNotBlank() && it != "null" } ?: wfName
                    val startedAt = r.optString("run_started_at")
                    val updatedAt = r.optString("updated_at")
                    add(
                        WorkflowRunSummary(
                            id = r.getLong("id"),
                            runNumber = r.optInt("run_number", 0),
                            name = title,
                            workflowName = wfName,
                            branch = r.optString("head_branch", "main"),
                            headSha = r.optString("head_sha", "").take(7),
                            event = r.optString("event", "push"),
                            status = r.optString("status", "unknown"),
                            conclusion = r.optString("conclusion").takeIf { it.isNotBlank() && it != "null" },
                            htmlUrl = r.optString("html_url", ""),
                            createdAt = r.optString("created_at", "").take(16).replace("T", " "),
                            durationText = computeDuration(startedAt, updatedAt)
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchWorkflowJobs(
        token: String,
        repoFullName: String,
        runId: Long
    ): Result<List<WorkflowJobSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("https://api.github.com/repos/$repoFullName/actions/runs/$runId/jobs?per_page=30", token)
            val jobs = json.optJSONArray("jobs") ?: JSONArray()
            buildList {
                for (i in 0 until jobs.length()) {
                    val j = jobs.getJSONObject(i)
                    val stepsArr = j.optJSONArray("steps") ?: JSONArray()
                    val steps = buildList {
                        for (sIdx in 0 until stepsArr.length()) {
                            val s = stepsArr.getJSONObject(sIdx)
                            add(
                                WorkflowStepSummary(
                                    number = s.optInt("number", sIdx + 1),
                                    name = s.optString("name", "Step ${sIdx + 1}"),
                                    status = s.optString("status", "unknown"),
                                    conclusion = s.optString("conclusion").takeIf { it.isNotBlank() && it != "null" },
                                    durationText = computeDuration(s.optString("started_at"), s.optString("completed_at"))
                                )
                            )
                        }
                    }
                    add(
                        WorkflowJobSummary(
                            id = j.getLong("id"),
                            name = j.optString("name", "Job"),
                            status = j.optString("status", "unknown"),
                            conclusion = j.optString("conclusion").takeIf { it.isNotBlank() && it != "null" },
                            durationText = computeDuration(j.optString("started_at"), j.optString("completed_at")),
                            steps = steps
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchWorkflowArtifacts(
        token: String,
        repoFullName: String,
        runId: Long
    ): Result<List<WorkflowArtifact>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson("https://api.github.com/repos/$repoFullName/actions/runs/$runId/artifacts", token)
            val arr = json.optJSONArray("artifacts") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    if (a.optBoolean("expired", false)) continue
                    add(
                        WorkflowArtifact(
                            id = a.getLong("id"),
                            name = a.getString("name"),
                            sizeInBytes = a.optLong("size_in_bytes", 0L),
                            archiveDownloadUrl = a.getString("archive_download_url")
                        )
                    )
                }
            }
        }
    }

    suspend fun fetchJobLogText(
        token: String,
        repoFullName: String,
        jobId: Long
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$repoFullName/actions/jobs/$jobId/logs")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
                body
            }
        }
    }

    suspend fun rerunWorkflow(
        token: String,
        repoFullName: String,
        runId: Long
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.github.com/repos/$repoFullName/actions/runs/$runId/rerun")
                .post("".toRequestBody(jsonMedia))
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val body = resp.body?.string().orEmpty()
                    throw IllegalStateException("GitHub ${resp.code}: $body")
                }
            }
        }
    }

    suspend fun fetchReleases(
        token: String,
        repoFullName: String
    ): Result<List<RepoRelease>> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = getJsonArray("https://api.github.com/repos/$repoFullName/releases?per_page=15", token)
            buildList {
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    val assetsArr = r.optJSONArray("assets") ?: JSONArray()
                    val assets = buildList {
                        for (aIdx in 0 until assetsArr.length()) {
                            val a = assetsArr.getJSONObject(aIdx)
                            add(
                                ReleaseAsset(
                                    id = a.getLong("id"),
                                    name = a.getString("name"),
                                    size = a.optLong("size", 0L),
                                    downloadCount = a.optInt("download_count", 0),
                                    apiUrl = a.getString("url"),
                                    browserDownloadUrl = a.optString("browser_download_url", "")
                                )
                            )
                        }
                    }
                    add(
                        RepoRelease(
                            id = r.getLong("id"),
                            tagName = r.getString("tag_name"),
                            name = r.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: r.getString("tag_name"),
                            body = r.optString("body", "").takeIf { it != "null" }.orEmpty(),
                            publishedAt = r.optString("published_at", "").take(10),
                            isPrerelease = r.optBoolean("prerelease", false),
                            htmlUrl = r.optString("html_url", ""),
                            assets = assets
                        )
                    )
                }
            }
        }
    }

    suspend fun createTag(
        token: String,
        repoFullName: String,
        branch: String,
        tagName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanTag = tagName.trim()
            val refJson = getJson("https://api.github.com/repos/$repoFullName/git/ref/heads/$branch", token)
            val sha = refJson.getJSONObject("object").getString("sha")
            val payload = JSONObject().apply {
                put("ref", "refs/tags/$cleanTag")
                put("sha", sha)
            }
            postJson("https://api.github.com/repos/$repoFullName/git/refs", token, payload)
            cleanTag
        }
    }

    suspend fun createRelease(
        token: String,
        repoFullName: String,
        tagName: String,
        targetBranch: String,
        releaseName: String,
        releaseNotes: String = "",
        isPrerelease: Boolean = false
    ): Result<RepoRelease> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("tag_name", tagName.trim())
                put("target_commitish", targetBranch)
                put("name", releaseName.ifBlank { tagName.trim() })
                put("prerelease", isPrerelease)
                if (releaseNotes.isNotBlank()) {
                    put("body", releaseNotes.trim())
                } else {
                    put("generate_release_notes", true)
                }
            }
            val r = postJson("https://api.github.com/repos/$repoFullName/releases", token, payload)
            RepoRelease(
                id = r.getLong("id"),
                tagName = r.getString("tag_name"),
                name = r.optString("name", tagName),
                body = r.optString("body", ""),
                publishedAt = r.optString("published_at", "").take(10),
                isPrerelease = r.optBoolean("prerelease", false),
                htmlUrl = r.optString("html_url", ""),
                assets = emptyList()
            )
        }
    }

    suspend fun saveTextToDownloads(
        context: Context,
        fileName: String,
        text: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            writeBytesToDownloads(context, fileName, "text/plain", text.toByteArray(Charsets.UTF_8))
            fileName
        }
    }

    suspend fun downloadToDownloads(
        context: Context,
        token: String,
        url: String,
        acceptHeader: String,
        fileName: String,
        mimeType: String,
        onProgress: (Float) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Accept", acceptHeader)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = resp.body?.string().orEmpty().take(200)
                    throw IllegalStateException("GitHub ${resp.code}: $err")
                }
                val body = resp.body ?: throw IllegalStateException("Empty response body")
                val total = body.contentLength()
                openDownloadsStream(context, fileName, mimeType).use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(16 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            copied += read
                            if (total > 0L) {
                                onProgress((copied.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            onProgress(1f)
            fileName
        }
    }


    suspend fun downloadFilteredZipToDownloads(
        context: Context,
        token: String,
        repoFullName: String,
        branch: String,
        files: List<RepoFileEntry>,
        fileName: String,
        onProgress: (Float) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(files.isNotEmpty()) { "No matching files found to export." }
            val total = files.size
            val completed = AtomicInteger(0)
            val semaphore = Semaphore(8)
            val zipMutex = Mutex()

            openDownloadsStream(context, fileName, "application/zip").use { rawOut ->
                ZipOutputStream(BufferedOutputStream(rawOut)).use { zos ->
                    zos.setLevel(Deflater.BEST_COMPRESSION)
                    coroutineScope {
                        files.map { entry ->
                            async {
                                val bytes = semaphore.withPermit {
                                    val encodedPath = entry.path.split("/").joinToString("/") { seg ->
                                        URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
                                    }
                                    val rawUrl = "https://raw.githubusercontent.com/$repoFullName/$branch/$encodedPath"
                                    val req = Request.Builder()
                                        .url(rawUrl)
                                        .header("Authorization", "Bearer $token")
                                        .build()
                                    client.newCall(req).execute().use { resp ->
                                        if (!resp.isSuccessful) null else resp.body?.bytes()
                                    }
                                }
                                if (bytes != null) {
                                    zipMutex.withLock {
                                        zos.putNextEntry(ZipEntry(entry.path))
                                        zos.write(bytes)
                                        zos.closeEntry()
                                    }
                                }
                                val done = completed.incrementAndGet()
                                onProgress((done.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }.awaitAll()
                    }
                    zos.finish()
                }
            }
            onProgress(1f)
            "$fileName ($total files)"
        }
    }

    private fun writeBytesToDownloads(context: Context, fileName: String, mimeType: String, bytes: ByteArray) {
        openDownloadsStream(context, fileName, mimeType).use { it.write(bytes) }
    }

    private fun openDownloadsStream(context: Context, fileName: String, mimeType: String): OutputStream {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Pyxelor")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create file in Downloads")
            resolver.openOutputStream(uri) ?: throw IllegalStateException("Could not open Downloads stream")
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Pyxelor").apply {
                mkdirs()
            }
            File(dir, fileName).outputStream()
        }
    }

    suspend fun fetchFileText(
        token: String,
        repoFullName: String,
        branch: String,
        path: String
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val json = getJson(
                "https://api.github.com/repos/$repoFullName/contents/$path?ref=$branch",
                token
            )
            val sha = json.getString("sha")
            val contentB64 = json.optString("content", "").replace("\n", "")
            val text = String(Base64.decode(contentB64, Base64.DEFAULT), Charsets.UTF_8)
            text to sha
        }
    }

    suspend fun upsertSingleFile(
        token: String,
        repoFullName: String,
        branch: String,
        path: String,
        fileSha: String?,
        newText: String,
        commitMessage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = Base64.encodeToString(newText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val payload = JSONObject().apply {
                put("message", commitMessage)
                put("content", encoded)
                if (!fileSha.isNullOrBlank()) put("sha", fileSha)
                put("branch", branch)
            }
            val resp = putJson(
                "https://api.github.com/repos/$repoFullName/contents/$path",
                token,
                payload
            )
            resp.getJSONObject("commit").getString("sha")
        }
    }

    suspend fun deleteFile(
        token: String,
        repoFullName: String,
        branch: String,
        path: String,
        fileSha: String,
        commitMessage: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("message", commitMessage)
                put("sha", fileSha)
                put("branch", branch)
            }
            val req = Request.Builder()
                .url("https://api.github.com/repos/$repoFullName/contents/$path")
                .delete(payload.toString().toRequestBody(jsonMedia))
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.github+json")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
                JSONObject(body).getJSONObject("commit").getString("sha")
            }
        }
    }

    suspend fun pushExtractedFiles(
        token: String,
        repoFullName: String,
        branch: String,
        extractedDir: File,
        relativePaths: List<String>,
        commitMessage: String,
        mode: ZipSyncMode,
        onProgress: (uploaded: Int, total: Int, currentFile: String, stage: String) -> Unit = { _, _, _, _ -> }
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val total = relativePaths.size.coerceAtLeast(1)
            onProgress(0, total, "", "ref")

            val refUrl = "https://api.github.com/repos/$repoFullName/git/ref/heads/$branch"
            val refJson = getJson(refUrl, token)
            val headCommitSha = refJson.getJSONObject("object").getString("sha")

            val commitJson = getJson("https://api.github.com/repos/$repoFullName/git/commits/$headCommitSha", token)
            val baseTreeSha = commitJson.getJSONObject("tree").getString("sha")

            val treeItems = JSONArray()
            relativePaths.forEachIndexed { idx, rel ->
                val file = File(extractedDir, rel)
                if (!file.isFile) return@forEachIndexed
                onProgress(idx, total, rel, "blob")
                val encoded = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                val blobPayload = JSONObject().apply {
                    put("content", encoded)
                    put("encoding", "base64")
                }
                val blobResp = postJson("https://api.github.com/repos/$repoFullName/git/blobs", token, blobPayload)
                val blobSha = blobResp.getString("sha")

                treeItems.put(
                    JSONObject().apply {
                        put("path", rel)
                        put("mode", "100644")
                        put("type", "blob")
                        put("sha", blobSha)
                    }
                )
                onProgress(idx + 1, total, rel, "blob")
            }

            onProgress(total, total, "", "tree")
            val treePayload = JSONObject().apply {
                if (mode == ZipSyncMode.OVERLAY) {
                    put("base_tree", baseTreeSha)
                }
                put("tree", treeItems)
            }
            val newTreeResp = postJson("https://api.github.com/repos/$repoFullName/git/trees", token, treePayload)
            val newTreeSha = newTreeResp.getString("sha")

            onProgress(total, total, "", "commit")
            val newCommitPayload = JSONObject().apply {
                put("message", commitMessage)
                put("tree", newTreeSha)
                put("parents", JSONArray().put(headCommitSha))
            }
            val newCommitResp = postJson("https://api.github.com/repos/$repoFullName/git/commits", token, newCommitPayload)
            val newCommitSha = newCommitResp.getString("sha")

            val patchPayload = JSONObject().apply {
                put("sha", newCommitSha)
                put("force", false)
            }
            patchJson(refUrl.replace("/git/ref/", "/git/refs/"), token, patchPayload)
            onProgress(total, total, "", "done")

            newCommitSha
        }
    }

    suspend fun safeRevertLastCommit(
        token: String,
        repoFullName: String,
        branch: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val refUrl = "https://api.github.com/repos/$repoFullName/git/ref/heads/$branch"
            val headSha = getJson(refUrl, token).getJSONObject("object").getString("sha")
            val headCommit = getJson("https://api.github.com/repos/$repoFullName/git/commits/$headSha", token)
            val parents = headCommit.getJSONArray("parents")
            require(parents.length() > 0) { "No parent commit to revert to." }

            val parentSha = parents.getJSONObject(0).getString("sha")
            val parentCommit = getJson("https://api.github.com/repos/$repoFullName/git/commits/$parentSha", token)
            val parentTreeSha = parentCommit.getJSONObject("tree").getString("sha")

            val revertPayload = JSONObject().apply {
                put("message", "Revert \"${headCommit.optString("message", "last commit")}\"")
                put("tree", parentTreeSha)
                put("parents", JSONArray().put(headSha))
            }
            val revertCommitSha = postJson("https://api.github.com/repos/$repoFullName/git/commits", token, revertPayload)
                .getString("sha")

            patchJson(refUrl.replace("/git/ref/", "/git/refs/"), token, JSONObject().put("sha", revertCommitSha).put("force", false))
            revertCommitSha
        }
    }

    private fun getJson(url: String, token: String): JSONObject {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
            return JSONObject(body)
        }
    }

    private fun getJsonArray(url: String, token: String): JSONArray {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
            return JSONArray(body)
        }
    }

    private fun postJson(url: String, token: String, payload: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMedia))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
            return JSONObject(body)
        }
    }

    private fun putJson(url: String, token: String, payload: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .put(payload.toString().toRequestBody(jsonMedia))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
            return JSONObject(body)
        }
    }

    private fun patchJson(url: String, token: String, payload: JSONObject): JSONObject {
        val req = Request.Builder()
            .url(url)
            .patch(payload.toString().toRequestBody(jsonMedia))
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("GitHub ${resp.code}: $body")
            return JSONObject(body)
        }
    }
}

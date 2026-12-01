package com.pyxelor.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.pyxelor.app.core.git.CommitFileChange
import com.pyxelor.app.core.git.CommitSummary
import com.pyxelor.app.core.git.GitHubSyncEngine
import com.pyxelor.app.core.git.RepoFileEntry
import com.pyxelor.app.core.git.RepoMetadata
import com.pyxelor.app.core.git.RepoRelease
import com.pyxelor.app.core.git.WorkflowArtifact
import com.pyxelor.app.core.git.WorkflowJobSummary
import com.pyxelor.app.core.git.WorkflowRunSummary
import com.pyxelor.app.core.security.BiometricGate
import com.pyxelor.app.core.storage.SavedRepo
import com.pyxelor.app.ui.components.MarkdownCard
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.icons.PyxelorIcons
import com.pyxelor.app.ui.theme.LocalPyxelorColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed class BrowserNode {
    data class Folder(val name: String, val fullPath: String, val itemCount: Int) : BrowserNode()
    data class FileItem(val name: String, val entry: RepoFileEntry) : BrowserNode()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoDetailScreen(
    repo: SavedRepo,
    token: String,
    biometricLockEnabled: Boolean,
    syncEngine: GitHubSyncEngine,
    onBack: () -> Unit,
    onDropZipClick: (currentBranch: String) -> Unit,
    onOpenAiClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val colors = LocalPyxelorColors.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var currentBranch by remember(repo.id) { mutableStateOf(repo.defaultBranch) }
    var branches by remember(repo.id) { mutableStateOf(listOf(repo.defaultBranch)) }
    var showBranchSheet by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }

    var selectedTab by remember { mutableIntStateOf(0) }
    var metadata by remember { mutableStateOf<RepoMetadata?>(null) }
    var allFiles by remember { mutableStateOf<List<RepoFileEntry>>(emptyList()) }
    var currentFolder by remember { mutableStateOf("") }
    var fileSearch by remember { mutableStateOf("") }
    var readmeContent by remember { mutableStateOf<String?>(null) }

    var commits by remember { mutableStateOf<List<CommitSummary>>(emptyList()) }
    var inspectedCommit by remember { mutableStateOf<CommitSummary?>(null) }
    var commitChanges by remember { mutableStateOf<List<CommitFileChange>>(emptyList()) }

    var workflowRuns by remember { mutableStateOf<List<WorkflowRunSummary>>(emptyList()) }
    var inspectedRun by remember { mutableStateOf<WorkflowRunSummary?>(null) }
    var runJobs by remember { mutableStateOf<List<WorkflowJobSummary>>(emptyList()) }
    var runArtifacts by remember { mutableStateOf<List<WorkflowArtifact>>(emptyList()) }
    var isLoadingJobs by remember { mutableStateOf(false) }

    var inspectedJobLog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isLoadingJobLog by remember { mutableStateOf(false) }

    var releases by remember { mutableStateOf<List<RepoRelease>>(emptyList()) }
    var inspectedRelease by remember { mutableStateOf<RepoRelease?>(null) }
    var showNewReleaseDialog by remember { mutableStateOf(false) }
    var newReleaseTag by remember { mutableStateOf("") }
    var newReleaseTitle by remember { mutableStateOf("") }
    var newReleaseNotes by remember { mutableStateOf("") }
    var newReleasePrerelease by remember { mutableStateOf(false) }
    var createTagOnly by remember { mutableStateOf(true) }
    var isCreatingRelease by remember { mutableStateOf(false) }

    var downloadingName by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isLoadingTree by remember { mutableStateOf(true) }

    var editingPath by remember { mutableStateOf<String?>(null) }
    var editingSha by remember { mutableStateOf<String?>(null) }
    var editingText by remember { mutableStateOf("") }
    var isNewFile by remember { mutableStateOf(false) }
    var isEditorBusy by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var showExportZipDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }

    fun reloadRepoData(branch: String) {
        scope.launch {
            isLoadingTree = true
            syncEngine.fetchRepoFiles(token, repo.fullName, branch).onSuccess { list ->
                allFiles = list
                val readmeEntry = list.firstOrNull { it.path.equals("README.md", ignoreCase = true) }
                if (readmeEntry != null) {
                    syncEngine.fetchFileText(token, repo.fullName, branch, readmeEntry.path)
                        .onSuccess { (txt, _) -> readmeContent = txt }
                } else {
                    readmeContent = null
                }
            }
            syncEngine.fetchRecentCommits(token, repo.fullName, branch).onSuccess { commits = it }
            syncEngine.fetchWorkflowRuns(token, repo.fullName).onSuccess { workflowRuns = it }
            syncEngine.fetchReleases(token, repo.fullName).onSuccess { releases = it }
            isLoadingTree = false
        }
    }

    fun startDownload(url: String, acceptHeader: String, fileName: String, mimeType: String) {
        scope.launch {
            downloadingName = fileName
            downloadProgress = 0f
            syncEngine.downloadToDownloads(
                context = context,
                token = token,
                url = url,
                acceptHeader = acceptHeader,
                fileName = fileName,
                mimeType = mimeType,
                onProgress = { p -> downloadProgress = p }
            ).onSuccess { saved ->
                statusMessage = strings.savedToDownloads(saved)
                Toast.makeText(context, strings.savedToDownloads(saved), Toast.LENGTH_LONG).show()
            }.onFailure { err ->
                val msg = err.message ?: strings.downloadFailed
                statusMessage = msg
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
            downloadingName = null
        }
    }

    LaunchedEffect(repo.id) {
        syncEngine.fetchRepoMetadata(token, repo.fullName).onSuccess { metadata = it }
        syncEngine.fetchBranches(token, repo.fullName).onSuccess { if (it.isNotEmpty()) branches = it }
        reloadRepoData(currentBranch)
    }

    val hasActiveRuns = remember(workflowRuns) {
        workflowRuns.any { it.status == "in_progress" || it.status == "queued" || it.status == "waiting" }
    }
    LaunchedEffect(selectedTab, hasActiveRuns, inspectedRun?.id) {
        while (selectedTab == 2 && (hasActiveRuns || (inspectedRun != null && inspectedRun?.status != "completed"))) {
            delay(5000L)
            syncEngine.fetchWorkflowRuns(token, repo.fullName).onSuccess { runs ->
                workflowRuns = runs
                val cur = inspectedRun
                if (cur != null) {
                    inspectedRun = runs.firstOrNull { it.id == cur.id } ?: cur
                }
            }
            val cur = inspectedRun
            if (cur != null) {
                syncEngine.fetchWorkflowJobs(token, repo.fullName, cur.id).onSuccess { runJobs = it }
            }
        }
    }

    if (editingPath != null) {
        CodeEditorScreen(
            filePath = editingPath!!,
            initialContent = editingText,
            isNewFile = isNewFile,
            isBusy = isEditorBusy,
            onClose = { editingPath = null },
            onPushFile = { newText, message ->
                val path = editingPath ?: return@CodeEditorScreen
                scope.launch {
                    isEditorBusy = true
                    syncEngine.upsertSingleFile(
                        token = token,
                        repoFullName = repo.fullName,
                        branch = currentBranch,
                        path = path,
                        fileSha = editingSha,
                        newText = newText,
                        commitMessage = message
                    ).onSuccess { sha ->
                        statusMessage = strings.pushedFile(path, sha)
                        editingPath = null
                        reloadRepoData(currentBranch)
                    }.onFailure { err ->
                        statusMessage = err.message ?: strings.pushFailed
                    }
                    isEditorBusy = false
                }
            },
            onDeleteFile = if (editingSha != null && !isNewFile) {
                {
                    val path = editingPath ?: return@CodeEditorScreen
                    val sha = editingSha ?: return@CodeEditorScreen
                    scope.launch {
                        isEditorBusy = true
                        syncEngine.deleteFile(
                            token = token,
                            repoFullName = repo.fullName,
                            branch = currentBranch,
                            path = path,
                            fileSha = sha,
                            commitMessage = "chore: delete $path"
                        ).onSuccess {
                            statusMessage = strings.deletedFile(path)
                            editingPath = null
                            reloadRepoData(currentBranch)
                        }
                        isEditorBusy = false
                    }
                }
            } else null
        )
        return
    }

    val nodes = remember(allFiles, currentFolder, fileSearch) {
        if (fileSearch.isNotBlank()) {
            allFiles.filter { it.path.contains(fileSearch, ignoreCase = true) }
                .map { BrowserNode.FileItem(it.path, it) }
        } else {
            val prefix = if (currentFolder.isEmpty()) "" else "$currentFolder/"
            val folders = linkedMapOf<String, Int>()
            val filesHere = mutableListOf<BrowserNode.FileItem>()

            for (entry in allFiles) {
                if (!entry.path.startsWith(prefix)) continue
                val rest = entry.path.removePrefix(prefix)
                val slash = rest.indexOf('/')
                if (slash >= 0) {
                    val folderName = rest.substring(0, slash)
                    folders[folderName] = (folders[folderName] ?: 0) + 1
                } else if (rest.isNotEmpty()) {
                    filesHere.add(BrowserNode.FileItem(rest, entry))
                }
            }
            val folderNodes = folders.entries.sortedBy { it.key.lowercase() }.map { (name, count) ->
                val full = if (currentFolder.isEmpty()) name else "$currentFolder/$name"
                BrowserNode.Folder(name, full, count)
            }
            folderNodes + filesHere.sortedBy { it.name.lowercase() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = {
                if (currentFolder.isNotEmpty() && selectedTab == 0) {
                    currentFolder = currentFolder.substringBeforeLast('/', "")
                } else {
                    onBack()
                }
            }) {
                Text(if (currentFolder.isNotEmpty() && selectedTab == 0) strings.up else strings.back, color = colors.textSecondary)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (repo.isPrivate) {
                        val lockIcon = remember(colors) { PyxelorIcons.lock(colors.diffModified) }
                        Image(imageVector = lockIcon, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = repo.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (repo.isPrivate) strings.privateLabel else strings.publicLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .border(1.dp, colors.border, RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                val meta = metadata
                if (meta != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val starIcon = remember(colors) { PyxelorIcons.star(colors.diffModified, filled = true) }
                        Image(imageVector = starIcon, contentDescription = null, modifier = Modifier.size(13.dp))
                        Text(
                            text = "${meta.stars}  •  ${strings.forks} ${meta.forks}  •  ${strings.issues} ${meta.openIssues}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = onOpenAiClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("AI", color = colors.accent)
                }
                Button(
                    onClick = { onDropZipClick(currentBranch) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(strings.plusZip)
                }
            }
        }

        // Branch & Quick Action Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val branchIcon = remember(colors) { PyxelorIcons.branch(colors.accent, colors.accentSoft) }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                    .clickable { showBranchSheet = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(imageVector = branchIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(currentBranch, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                Text("▾", color = colors.textSecondary)
            }

            OutlinedTextField(
                value = fileSearch,
                onValueChange = { fileSearch = it },
                placeholder = { Text(strings.goToFile) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            )

            FilledTonalButton(
                onClick = { showNewFileDialog = true },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(strings.plusFile, color = colors.accent)
            }
            FilledTonalButton(
                onClick = { showExportZipDialog = true },
                enabled = allFiles.isNotEmpty() && downloadingName == null,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                val dlIcon = remember(colors) { PyxelorIcons.download(colors.accent, colors.accentSoft) }
                Image(imageVector = dlIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("ZIP", color = colors.accent)
            }
        }

        if (downloadingName != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated, RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${strings.downloadingProgress((downloadProgress * 100).toInt())} • $downloadingName",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LinearProgressIndicator(
                    progress = { downloadProgress },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.accent
                )
            }
        }

        if (statusMessage != null) {
            Text(statusMessage.orEmpty(), color = colors.diffAdded, style = MaterialTheme.typography.labelMedium)
        }

        TabRow(selectedTabIndex = selectedTab, containerColor = colors.surface) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text(strings.tabCode, maxLines = 1) })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text(strings.tabCommits, maxLines = 1) })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text(strings.tabActions, maxLines = 1) })
            Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text(strings.tabReleases, maxLines = 1) })
        }

        if (isLoadingTree) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
        }

        when (selectedTab) {
            0 -> {
                if (currentFolder.isNotEmpty() && fileSearch.isBlank()) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = "${repo.name} / ${currentFolder.replace("/", " / ")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.accent,
                            modifier = Modifier.clickable { currentFolder = "" }
                        )
                    }
                }

                val folderIcon = remember(colors) { PyxelorIcons.folder(colors.accent, colors.accentSoft) }
                val fileIcon = remember(colors) { PyxelorIcons.codeFile(colors.textSecondary, colors.elevated) }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(nodes, key = {
                        when (it) {
                            is BrowserNode.Folder -> "dir:${it.fullPath}"
                            is BrowserNode.FileItem -> "file:${it.entry.path}"
                        }
                    }) { node ->
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            when (node) {
                                is BrowserNode.Folder -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                            .clickable { currentFolder = node.fullPath }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Image(imageVector = folderIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Text(node.name, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, modifier = Modifier.weight(1f))
                                        Text("${node.itemCount}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                }
                                is BrowserNode.FileItem -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(colors.surface)
                                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                            .clickable {
                                                scope.launch {
                                                    syncEngine.fetchFileText(token, repo.fullName, currentBranch, node.entry.path)
                                                        .onSuccess { (text, sha) ->
                                                            editingPath = node.entry.path
                                                            editingSha = sha
                                                            editingText = text
                                                            isNewFile = false
                                                        }
                                                }
                                            }
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Image(imageVector = fileIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Text(
                                            text = node.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text("${node.entry.size} B", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }

                    val md = readmeContent
                    if (currentFolder.isEmpty() && fileSearch.isBlank() && !md.isNullOrBlank()) {
                        item(key = "readme_card") {
                            Spacer(Modifier.height(8.dp))
                            MarkdownCard(markdown = md, title = "README.md")
                        }
                    }
                }
            }

            1 -> {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val executeRevert: () -> Unit = {
                                    scope.launch {
                                        syncEngine.safeRevertLastCommit(token, repo.fullName, currentBranch)
                                            .onSuccess { sha ->
                                                statusMessage = strings.revertedSafely(sha)
                                                reloadRepoData(currentBranch)
                                            }
                                    }
                                }
                                val activity = context as? FragmentActivity
                                if (biometricLockEnabled && activity != null && BiometricGate.canAuthenticate(activity)) {
                                    BiometricGate.authenticate(
                                        activity = activity,
                                        title = strings.confirmSafeRevert,
                                        subtitle = strings.authRevertSubtitle(currentBranch),
                                        onSuccess = executeRevert,
                                        onError = { statusMessage = it }
                                    )
                                } else {
                                    executeRevert()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(strings.safeRevert, color = colors.diffModified)
                        }

                        if (currentBranch != repo.defaultBranch) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        syncEngine.createPullRequest(
                                            token = token,
                                            repoFullName = repo.fullName,
                                            title = "Merge $currentBranch into ${repo.defaultBranch}",
                                            headBranch = currentBranch,
                                            baseBranch = repo.defaultBranch,
                                            bodyText = "Created via Pyxelor"
                                        ).onSuccess { prNum ->
                                            statusMessage = strings.openedPr(prNum)
                                        }.onFailure { err ->
                                            statusMessage = err.message ?: strings.prFailed
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                            ) {
                                Text(strings.openPr)
                            }
                        }
                    }

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(commits, key = { it.sha }) { c ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                    .clickable {
                                        inspectedCommit = c
                                        scope.launch {
                                            syncEngine.fetchCommitChanges(token, repo.fullName, c.sha)
                                                .onSuccess { commitChanges = it }
                                        }
                                    }
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(c.message, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = c.shortSha,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                        color = colors.accent,
                                        modifier = Modifier
                                            .background(colors.accentSoft, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                    Text("• ${c.author}", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .background(if (hasActiveRuns) colors.diffModified else colors.diffAdded, RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = if (hasActiveRuns) "Live (5s auto-refresh)" else "Actions",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (hasActiveRuns) colors.diffModified else colors.textSecondary
                            )
                        }
                        TextButton(
                            onClick = { reloadRepoData(currentBranch) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(strings.sync, color = colors.accent)
                        }
                    }
                    if (workflowRuns.isEmpty() && !isLoadingTree) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(strings.noWorkflowRuns, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(workflowRuns, key = { it.id }) { run ->
                            val statusIcon = when (run.conclusion) {
                                "success" -> PyxelorIcons.checkCircle(colors.diffAdded, colors.diffAddedBg)
                                "failure" -> PyxelorIcons.errorCircle(colors.diffRemoved, colors.diffRemovedBg)
                                else -> PyxelorIcons.clockCircle(colors.diffModified, colors.diffModifiedBg)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                                    .clickable {
                                        inspectedRun = run
                                        runJobs = emptyList()
                                        runArtifacts = emptyList()
                                        isLoadingJobs = true
                                        scope.launch {
                                            syncEngine.fetchWorkflowJobs(token, repo.fullName, run.id)
                                                .onSuccess { runJobs = it }
                                            syncEngine.fetchWorkflowArtifacts(token, repo.fullName, run.id)
                                                .onSuccess { runArtifacts = it }
                                            isLoadingJobs = false
                                        }
                                    }
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Image(
                                    imageVector = statusIcon,
                                    contentDescription = run.conclusion ?: run.status,
                                    modifier = Modifier.padding(top = 2.dp).size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = run.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = colors.textPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${run.workflowName} #${run.runNumber}${if (run.headSha.isNotBlank()) " • ${run.headSha}" else ""}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.textSecondary
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = run.branch,
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                            color = colors.accent,
                                            modifier = Modifier
                                                .background(colors.accentSoft, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                        if (run.durationText.isNotBlank()) {
                                            Text(
                                                text = run.durationText,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.textSecondary
                                            )
                                        }
                                        if (run.createdAt.isNotBlank()) {
                                            Text(
                                                text = run.createdAt,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }

            else -> {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            onClick = { showNewReleaseDialog = true },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                        ) {
                            val tagIcon = remember(colors) { PyxelorIcons.tagRelease(colors.onAccent, colors.onAccent.copy(alpha = 0.2f)) }
                            Image(imageVector = tagIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.newReleaseButton)
                        }
                    }

                    if (releases.isEmpty() && !isLoadingTree) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(strings.noReleases, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        }
                    } else {
                        val latestReleaseId = remember(releases) { releases.firstOrNull { !it.isPrerelease }?.id }
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(releases, key = { it.id }) { rel ->
                                val isLatest = rel.id == latestReleaseId
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.surface)
                                        .border(
                                            width = if (isLatest) 1.5.dp else 1.dp,
                                            color = if (isLatest) colors.diffAdded.copy(alpha = 0.6f) else colors.border,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable { inspectedRelease = rel }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            val tagIcon = remember(colors) { PyxelorIcons.tagRelease(colors.accent, colors.accentSoft) }
                                            Image(imageVector = tagIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = rel.name,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (isLatest) {
                                                Text(
                                                    text = "Latest",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.diffAdded,
                                                    modifier = Modifier
                                                        .background(colors.diffAddedBg, RoundedCornerShape(6.dp))
                                                        .border(1.dp, colors.diffAdded.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            } else if (rel.isPrerelease) {
                                                Text(
                                                    text = "Pre-release",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.diffModified,
                                                    modifier = Modifier
                                                        .background(colors.diffModifiedBg, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(
                                                text = rel.tagName,
                                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                                                color = colors.accent,
                                                modifier = Modifier
                                                    .background(colors.accentSoft, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (rel.publishedAt.isNotBlank()) {
                                        Text(rel.publishedAt, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                    if (rel.body.isNotBlank()) {
                                        val cleanPreview = rel.body
                                            .replace("**", "")
                                            .replace("### ", "")
                                            .replace("## ", "")
                                            .replace("# ", "")
                                            .trim()
                                        Text(
                                            text = cleanPreview.take(220),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.textSecondary,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    rel.assets.forEach { asset ->
                                        val isApk = asset.name.endsWith(".apk", ignoreCase = true)
                                        val sizeMb = String.format("%.1f MB", asset.size / (1024f * 1024f))
                                        val outName = if (isApk) "${repo.name}-${rel.tagName}-${asset.name}" else asset.name
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(colors.elevated)
                                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = asset.name,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "$sizeMb • ${asset.downloadCount} ↓",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = colors.textSecondary
                                                )
                                            }
                                            Button(
                                                onClick = {
                                                    val mime = if (isApk) "application/vnd.android.package-archive" else "application/octet-stream"
                                                    startDownload(asset.apiUrl, "application/octet-stream", outName, mime)
                                                },
                                                enabled = downloadingName == null,
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isApk) colors.diffAdded else colors.accent,
                                                    contentColor = Color.White
                                                )
                                            ) {
                                                val dlIcon = remember { PyxelorIcons.download(Color.White, Color.White.copy(alpha = 0.25f)) }
                                                Image(imageVector = dlIcon, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(Modifier.width(5.dp))
                                                Text(if (isApk) strings.downloadApk else strings.downloadAsset, color = Color.White, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Actions Run Details BottomSheet
    val activeRun = inspectedRun
    if (activeRun != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val matchingRelease = remember(activeRun, releases) {
            releases.firstOrNull { it.tagName == activeRun.branch }
        }
        ModalBottomSheet(
            onDismissRequest = { inspectedRun = null; runJobs = emptyList(); runArtifacts = emptyList() },
            sheetState = sheetState,
            containerColor = colors.surface,
            contentColor = colors.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = activeRun.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.textPrimary
                )

                // Summary Card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.elevated, RoundedCornerShape(12.dp))
                        .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(strings.statusLabel, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                        Text(
                            text = activeRun.conclusion ?: activeRun.status,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = when (activeRun.conclusion) {
                                "success" -> colors.diffAdded
                                "failure" -> colors.diffRemoved
                                else -> colors.diffModified
                            }
                        )
                    }
                    Column {
                        Text(strings.triggerLabel, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                        Text(activeRun.event, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    }
                    if (activeRun.durationText.isNotBlank()) {
                        Column {
                            Text(strings.durationLabel, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                            Text(activeRun.durationText, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        }
                    }
                }

                // Save full logs zip button
                OutlinedButton(
                    onClick = {
                        val logUrl = "https://api.github.com/repos/${repo.fullName}/actions/runs/${activeRun.id}/logs"
                        startDownload(
                            url = logUrl,
                            acceptHeader = "application/vnd.github+json",
                            fileName = "${repo.name}-run-${activeRun.runNumber}-logs.zip",
                            mimeType = "application/zip"
                        )
                    },
                    enabled = downloadingName == null,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    val dlIcon = remember(colors) { PyxelorIcons.download(colors.accent, colors.accentSoft) }
                    Image(imageVector = dlIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(strings.saveLogsZip, color = colors.accent)
                }

                // Matching Release APK inside Actions
                if (matchingRelease != null && matchingRelease.assets.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.diffAddedBg, RoundedCornerShape(12.dp))
                            .border(1.dp, colors.diffAdded.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Release ${matchingRelease.tagName}",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.diffAdded
                        )
                        matchingRelease.assets.forEach { asset ->
                            val isApk = asset.name.endsWith(".apk", ignoreCase = true)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = asset.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Button(
                                    onClick = {
                                        val mime = if (isApk) "application/vnd.android.package-archive" else "application/octet-stream"
                                        startDownload(asset.apiUrl, "application/octet-stream", asset.name, mime)
                                    },
                                    enabled = downloadingName == null,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.diffAdded, contentColor = colors.onAccent)
                                ) {
                                    Text(if (isApk) strings.downloadApk else strings.downloadAsset)
                                }
                            }
                        }
                    }
                }

                // Artifacts inside Actions
                if (runArtifacts.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.elevated, RoundedCornerShape(12.dp))
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(strings.artifactsTitle, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        runArtifacts.forEach { art ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(art.name, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary, modifier = Modifier.weight(1f))
                                TextButton(
                                    onClick = {
                                        startDownload(art.archiveDownloadUrl, "application/vnd.github+json", "${art.name}.zip", "application/zip")
                                    },
                                    enabled = downloadingName == null
                                ) {
                                    Text(strings.downloadAsset, color = colors.accent)
                                }
                            }
                        }
                    }
                }

                if (isLoadingJobs) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                    Text(strings.loadingJobs, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                } else if (runJobs.isEmpty()) {
                    Text(strings.noJobsFound, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                } else {
                    runJobs.forEach { job ->
                        val jobIcon = when (job.conclusion) {
                            "success" -> PyxelorIcons.checkCircle(colors.diffAdded, colors.diffAddedBg)
                            "failure" -> PyxelorIcons.errorCircle(colors.diffRemoved, colors.diffRemovedBg)
                            else -> PyxelorIcons.clockCircle(colors.diffModified, colors.diffModifiedBg)
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.background, RoundedCornerShape(12.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                    Image(imageVector = jobIcon, contentDescription = null, modifier = Modifier.size(20.dp))
                                    Text(job.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (job.durationText.isNotBlank()) {
                                        Text(job.durationText, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                    TextButton(
                                        onClick = {
                                            isLoadingJobLog = true
                                            inspectedJobLog = job.name to ""
                                            scope.launch {
                                                syncEngine.fetchJobLogText(token, repo.fullName, job.id)
                                                    .onSuccess { logTxt -> inspectedJobLog = job.name to logTxt }
                                                    .onFailure { err -> inspectedJobLog = job.name to (err.message ?: "Error loading log") }
                                                isLoadingJobLog = false
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(strings.viewJobLog, color = colors.accent)
                                    }
                                }
                            }
                            HorizontalDivider(color = colors.border)
                            job.steps.forEach { step ->
                                val stepIcon = when (step.conclusion) {
                                    "success" -> PyxelorIcons.checkCircle(colors.diffAdded, colors.diffAddedBg)
                                    "failure" -> PyxelorIcons.errorCircle(colors.diffRemoved, colors.diffRemovedBg)
                                    else -> PyxelorIcons.clockCircle(colors.textSecondary, colors.elevated)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Image(imageVector = stepIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(
                                            text = step.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (step.conclusion == "failure") colors.diffRemoved else colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (step.durationText.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(step.durationText, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (activeRun.htmlUrl.startsWith("http")) {
                        OutlinedButton(
                            onClick = { runCatching { uriHandler.openUri(activeRun.htmlUrl) } },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(strings.openOnGitHub, color = colors.accent)
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                syncEngine.rerunWorkflow(token, repo.fullName, activeRun.id)
                                    .onSuccess {
                                        statusMessage = strings.rerunRequested
                                        inspectedRun = null
                                        reloadRepoData(currentBranch)
                                    }
                                    .onFailure { err ->
                                        statusMessage = err.message ?: strings.pushFailed
                                    }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                    ) {
                        Text(strings.rerunWorkflow)
                    }
                }
            }
        }
    }

    // Job Log Text Viewer + Save .txt
    val jobLog = inspectedJobLog
    if (jobLog != null) {
        AlertDialog(
            onDismissRequest = { inspectedJobLog = null },
            containerColor = colors.surface,
            title = { Text(strings.jobLogTitle(jobLog.first), color = colors.textPrimary) },
            text = {
                if (isLoadingJobLog) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                } else {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .background(colors.codeBg, RoundedCornerShape(8.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        ) {
                            Text(
                                text = jobLog.second.takeLast(12000),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                color = colors.textPrimary,
                                softWrap = false
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(jobLog.second))
                        Toast.makeText(context, strings.copied, Toast.LENGTH_SHORT).show()
                    }) {
                        Text(strings.copyAll, color = colors.textSecondary)
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val safeName = "${repo.name}-${jobLog.first.replace(Regex("[^A-Za-z0-9_-]"), "_")}.txt"
                                syncEngine.saveTextToDownloads(context, safeName, jobLog.second)
                                    .onSuccess { saved ->
                                        Toast.makeText(context, strings.savedToDownloads(saved), Toast.LENGTH_LONG).show()
                                    }
                            }
                        },
                        enabled = !isLoadingJobLog && jobLog.second.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                    ) {
                        Text(strings.saveLogTxt)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedJobLog = null }) {
                    Text(strings.close, color = colors.textSecondary)
                }
            }
        )
    }

    // Release Details BottomSheet
    val activeRelease = inspectedRelease
    if (activeRelease != null) {
        val relSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { inspectedRelease = null },
            sheetState = relSheetState,
            containerColor = colors.surface,
            contentColor = colors.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(activeRelease.name, style = MaterialTheme.typography.headlineSmall, color = colors.textPrimary, modifier = Modifier.weight(1f))
                    Text(
                        text = activeRelease.tagName,
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                        color = colors.accent,
                        modifier = Modifier
                            .background(colors.accentSoft, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                if (activeRelease.publishedAt.isNotBlank()) {
                    Text(activeRelease.publishedAt, style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                }
                if (activeRelease.body.isNotBlank()) {
                    MarkdownCard(markdown = activeRelease.body, title = "Release Notes")
                }
                activeRelease.assets.forEach { asset ->
                    val isApk = asset.name.endsWith(".apk", ignoreCase = true)
                    val sizeMb = String.format("%.1f MB", asset.size / (1024f * 1024f))
                    val outName = if (isApk) "${repo.name}-${activeRelease.tagName}-${asset.name}" else asset.name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.elevated)
                            .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(asset.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("$sizeMb • ${asset.downloadCount} ↓", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
                        }
                        Button(
                            onClick = {
                                val mime = if (isApk) "application/vnd.android.package-archive" else "application/octet-stream"
                                startDownload(asset.apiUrl, "application/octet-stream", outName, mime)
                            },
                            enabled = downloadingName == null,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isApk) colors.diffAdded else colors.accent,
                                contentColor = Color.White
                            )
                        ) {
                            Text(if (isApk) strings.downloadApk else strings.downloadAsset, color = Color.White)
                        }
                    }
                }
                if (activeRelease.htmlUrl.startsWith("http")) {
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri(activeRelease.htmlUrl) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(strings.openOnGitHub, color = colors.accent)
                    }
                }
            }
        }
    }

    // Create Tag & Release Dialog
    if (showNewReleaseDialog) {
        AlertDialog(
            onDismissRequest = { showNewReleaseDialog = false },
            containerColor = colors.surface,
            title = { Text(strings.newReleaseTitle, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newReleaseTag,
                        onValueChange = { newReleaseTag = it },
                        label = { Text(strings.tagNameLabel) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newReleaseTitle,
                        onValueChange = { newReleaseTitle = it },
                        label = { Text(strings.releaseNameLabel) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newReleaseNotes,
                        onValueChange = { newReleaseNotes = it },
                        label = { Text("Notes (optional)") },
                        maxLines = 3
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tag only (Trigger CI Release)", color = colors.textPrimary)
                        Switch(checked = createTagOnly, onCheckedChange = { createTagOnly = it })
                    }
                    if (!createTagOnly) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pre-release", color = colors.textPrimary)
                            Switch(checked = newReleasePrerelease, onCheckedChange = { newReleasePrerelease = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val tag = newReleaseTag.trim()
                        if (tag.isNotEmpty() && !isCreatingRelease) {
                            scope.launch {
                                isCreatingRelease = true
                                val res = if (createTagOnly) {
                                    syncEngine.createTag(token, repo.fullName, currentBranch, tag)
                                } else {
                                    syncEngine.createRelease(
                                        token = token,
                                        repoFullName = repo.fullName,
                                        tagName = tag,
                                        targetBranch = currentBranch,
                                        releaseName = newReleaseTitle,
                                        releaseNotes = newReleaseNotes,
                                        isPrerelease = newReleasePrerelease
                                    ).map { it.tagName }
                                }
                                res.onSuccess { createdTag ->
                                    statusMessage = strings.releaseCreated(createdTag)
                                    newReleaseTag = ""
                                    newReleaseTitle = ""
                                    newReleaseNotes = ""
                                    newReleasePrerelease = false
                                    showNewReleaseDialog = false
                                    selectedTab = 2
                                    reloadRepoData(currentBranch)
                                }.onFailure { err ->
                                    statusMessage = err.message ?: strings.pushFailed
                                }
                                isCreatingRelease = false
                            }
                        }
                    },
                    enabled = !isCreatingRelease && newReleaseTag.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    if (isCreatingRelease) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.onAccent)
                    } else {
                        Text(strings.create)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewReleaseDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    val commit = inspectedCommit
    if (commit != null) {
        AlertDialog(
            onDismissRequest = { inspectedCommit = null; commitChanges = emptyList() },
            containerColor = colors.surface,
            title = { Text(strings.commitTitle(commit.shortSha), color = colors.textPrimary) },
            text = {
                if (commitChanges.isEmpty()) {
                    Text(strings.commitChangesEmpty, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(commitChanges, key = { it.filename }) { ch ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.background, RoundedCornerShape(8.dp))
                                    .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                                    .padding(8.dp)
                            ) {
                                Text(ch.filename, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                                Text("+${ch.additions} / -${ch.deletions} (${ch.status})", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedCommit = null; commitChanges = emptyList() }) {
                    Text(strings.close, color = colors.accent)
                }
            }
        )
    }

    if (showBranchSheet) {
        AlertDialog(
            onDismissRequest = { showBranchSheet = false },
            containerColor = colors.surface,
            title = { Text(strings.switchOrCreateBranch, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    branches.forEach { b ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (b == currentBranch) colors.elevated else colors.surface)
                                .clickable {
                                    currentBranch = b
                                    currentFolder = ""
                                    showBranchSheet = false
                                    reloadRepoData(b)
                                }
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(b, color = if (b == currentBranch) colors.accent else colors.textPrimary)
                            if (b == currentBranch) Text("✓", color = colors.accent)
                        }
                    }
                    OutlinedTextField(
                        value = newBranchName,
                        onValueChange = { newBranchName = it },
                        label = { Text(strings.newBranchName) },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val name = newBranchName.trim()
                        if (name.isNotEmpty()) {
                            scope.launch {
                                syncEngine.createBranch(token, repo.fullName, currentBranch, name)
                                    .onSuccess { created ->
                                        branches = branches + created
                                        currentBranch = created
                                        newBranchName = ""
                                        showBranchSheet = false
                                        reloadRepoData(created)
                                    }
                            }
                        }
                    },
                    enabled = newBranchName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Text(strings.create)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBranchSheet = false }) { Text(strings.close) }
            }
        )
    }

    if (showExportZipDialog) {
        val scopeFiles = remember(allFiles, currentFolder) {
            val prefix = if (currentFolder.isEmpty()) "" else "$currentFolder/"
            if (prefix.isEmpty()) allFiles else allFiles.filter { it.path.startsWith(prefix) }
        }
        val extStats = remember(scopeFiles) {
            scopeFiles
                .groupBy { entry ->
                    val name = entry.path.substringAfterLast('/')
                    val dot = name.lastIndexOf('.')
                    if (dot > 0 && dot < name.length - 1) "." + name.substring(dot + 1).lowercase() else "(no ext)"
                }
                .map { (ext, list) -> Triple(ext, list.size, list.sumOf { it.size }) }
                .sortedByDescending { it.third }
                .take(20)
        }
        var selectedExts by remember(showExportZipDialog, currentFolder) {
            mutableStateOf(
                extStats.map { it.first }
                    .filter { it in setOf(".java", ".kt", ".kts") }
                    .toSet()
                    .ifEmpty { extStats.take(3).map { it.first }.toSet() }
            )
        }

        val matchedFiles = remember(scopeFiles, selectedExts) {
            scopeFiles.filter { entry ->
                val name = entry.path.substringAfterLast('/')
                val dot = name.lastIndexOf('.')
                val ext = if (dot > 0 && dot < name.length - 1) "." + name.substring(dot + 1).lowercase() else "(no ext)"
                ext in selectedExts
            }
        }
        val rawBytes = remember(matchedFiles) { matchedFiles.sumOf { it.size } }
        val rawMb = rawBytes / (1024.0 * 1024.0)
        val estZipMb = rawMb * 0.20

        fun startSelectedZip() {
            showExportZipDialog = false
            val tag = if (selectedExts.size <= 2) selectedExts.joinToString("-") { it.removePrefix(".") } else "${selectedExts.size}types"
            val outName = "${repo.name}-$tag.zip"
            scope.launch {
                downloadingName = outName
                downloadProgress = 0f
                syncEngine.downloadFilteredZipToDownloads(
                    context = context,
                    token = token,
                    repoFullName = repo.fullName,
                    branch = currentBranch,
                    files = matchedFiles,
                    fileName = outName,
                    onProgress = { p -> downloadProgress = p }
                ).onSuccess { saved ->
                    statusMessage = strings.savedToDownloads(saved)
                    Toast.makeText(context, strings.savedToDownloads(saved), Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    val msg = err.message ?: strings.downloadFailed
                    statusMessage = msg
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                }
                downloadingName = null
            }
        }

        AlertDialog(
            onDismissRequest = { showExportZipDialog = false },
            title = { Text("Export Code by Language") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = (if (currentFolder.isEmpty()) "All files ($currentBranch)" else "Folder: $currentFolder") +
                            "\nSelected: ${matchedFiles.size} files • %.1f MB raw (~%.1f MB ZIP)".format(rawMb, estZipMb),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent
                    )
                    Spacer(Modifier.height(4.dp))
                    extStats.forEach { (ext, count, bytes) ->
                        val checked = ext in selectedExts
                        val mb = bytes / (1024.0 * 1024.0)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedExts = if (checked) selectedExts - ext else selectedExts + ext
                                },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    selectedExts = if (isChecked) selectedExts + ext else selectedExts - ext
                                }
                            )
                            Text(
                                text = "$ext  ($count • %.2f MB)".format(mb),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { startSelectedZip() },
                    enabled = matchedFiles.isNotEmpty()
                ) {
                    Text("Download ZIP")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportZipDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = colors.surface,
            title = { Text(strings.newFile, color = colors.textPrimary) },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    label = { Text(strings.fileNameHint) },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clean = newFileName.trim().trimStart('/')
                        if (clean.isNotEmpty()) {
                            val fullPath = if (currentFolder.isEmpty()) clean else "$currentFolder/$clean"
                            editingPath = fullPath
                            editingSha = null
                            editingText = ""
                            isNewFile = true
                            newFileName = ""
                            showNewFileDialog = false
                        }
                    },
                    enabled = newFileName.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Text(strings.createAndEdit)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

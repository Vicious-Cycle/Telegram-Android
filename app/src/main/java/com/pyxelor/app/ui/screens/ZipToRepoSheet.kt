package com.pyxelor.app.ui.screens

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pyxelor.app.core.git.GitHubSyncEngine
import com.pyxelor.app.core.git.ZipSyncMode
import com.pyxelor.app.core.nativebridge.GitNativeBridge
import com.pyxelor.app.core.nativebridge.ZipExtractionReport
import com.pyxelor.app.core.storage.SavedRepo
import com.pyxelor.app.core.workers.ZipPushWorker
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.LocalAppLanguage
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.icons.PyxelorIcons
import com.pyxelor.app.ui.theme.LocalPyxelorColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZipToRepoSheet(
    repo: SavedRepo,
    branchOverride: String?,
    defaultMirror: Boolean,
    username: String,
    token: String,
    zipUri: Uri,
    syncEngine: GitHubSyncEngine,
    onDismiss: () -> Unit,
    onPushSuccess: (String) -> Unit,
    onQueuedBackground: () -> Unit
) {
    val context = LocalContext.current
    val colors = LocalPyxelorColors.current
    val strings = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val baseBranch = branchOverride ?: repo.defaultBranch
    var report by remember { mutableStateOf<ZipExtractionReport?>(null) }
    var extractDir by remember { mutableStateOf<File?>(null) }
    var selectedFiles by remember { mutableStateOf<Set<String>>(emptySet()) }
    var syncMode by remember { mutableStateOf(if (defaultMirror) ZipSyncMode.MIRROR else ZipSyncMode.OVERLAY) }
    var createPatchBranch by remember { mutableStateOf(false) }
    var patchBranchName by remember { mutableStateOf("patch-${System.currentTimeMillis() % 10000}") }
    var commitMessage by remember { mutableStateOf("update: apply zip patch") }
    var isPushing by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableFloatStateOf(0f) }
    var uploadUploaded by remember { mutableIntStateOf(0) }
    var uploadTotal by remember { mutableIntStateOf(0) }
    var uploadCurrentFile by remember { mutableStateOf("") }
    var uploadStage by remember { mutableStateOf("") }
    var pushError by remember { mutableStateOf<String?>(null) }
    var previewFile by remember { mutableStateOf<Pair<String, String>?>(null) }

    val animatedProgress by animateFloatAsState(targetValue = uploadProgress, label = "zipUploadProgress")

    LaunchedEffect(zipUri) {
        withContext(Dispatchers.IO) {
            runCatching {
                val tempZip = File(context.cacheDir, "incoming_patch_${System.currentTimeMillis()}.zip")
                val outDir = File(context.cacheDir, "extracted_patch_${System.currentTimeMillis()}").apply {
                    mkdirs()
                }
                val stream = context.contentResolver.openInputStream(zipUri)
                    ?: error("Could not open selected zip file.")
                stream.use { input ->
                    tempZip.outputStream().use { output -> input.copyTo(output) }
                }
                val res = GitNativeBridge.extractZipSafely(
                    zipPath = tempZip.absolutePath,
                    destDir = outDir.absolutePath,
                    stripSingleRoot = true
                )
                tempZip.delete()
                extractDir = outDir
                report = res
                if (res.ok) {
                    val secretSet = res.secretWarnings.toSet()
                    selectedFiles = res.files.toSet()
                    commitMessage = "update: sync ${selectedFiles.size} files via Pyxelor"
                }
            }.onFailure { err ->
                report = ZipExtractionReport(ok = false, error = err.message ?: "Failed to read zip")
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val zipIcon = remember(colors) { PyxelorIcons.zipDrop(colors.accent, colors.accentSoft) }
                Image(imageVector = zipIcon, contentDescription = null, modifier = Modifier.size(26.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = repo.fullName, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text(
                        text = strings.targetLabel(if (createPatchBranch) patchBranchName else baseBranch),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textSecondary
                    )
                }
            }

            val currentReport = report
            if (currentReport == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                Text(strings.inspectingZip, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
            } else if (!currentReport.ok) {
                Text(
                    text = currentReport.error ?: strings.zipBlocked,
                    color = colors.diffRemoved,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusBadge(strings.selectedBadge(selectedFiles.size, currentReport.files.size), colors.diffAdded, colors.diffAddedBg)
                    StatusBadge("${currentReport.totalBytes / 1024} KB", colors.accent, colors.accentSoft)
                    if (currentReport.ignoredCount > 0) {
                        StatusBadge(strings.filteredBadge(currentReport.ignoredCount), colors.textSecondary, colors.elevated)
                    }
                }

                if (currentReport.secretWarnings.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.diffRemovedBg, RoundedCornerShape(12.dp))
                            .border(1.dp, colors.diffRemoved, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text(strings.secretGuardTitle, color = colors.diffRemoved, style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = currentReport.secretWarnings.joinToString(),
                            color = colors.textPrimary,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 160.dp)
                            .background(colors.background, RoundedCornerShape(12.dp))
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(currentReport.files, key = { it }) { rel ->
                            val checked = rel in selectedFiles
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val dir = extractDir
                                        if (dir != null) {
                                            val content = runCatching { File(dir, rel).readText().take(2500) }.getOrDefault("[Binary file]")
                                            previewFile = rel to content
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isOn ->
                                        selectedFiles = if (isOn) selectedFiles + rel else selectedFiles - rel
                                    }
                                )
                                Text(
                                    text = rel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (checked) colors.textPrimary else colors.textSecondary,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.elevated, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ModePill(strings.overlayMode, syncMode == ZipSyncMode.OVERLAY, Modifier.weight(1f)) {
                        syncMode = ZipSyncMode.OVERLAY
                    }
                    ModePill(strings.mirrorMode, syncMode == ZipSyncMode.MIRROR, Modifier.weight(1f)) {
                        syncMode = ZipSyncMode.MIRROR
                    }
                }
                Text(
                    text = if (syncMode == ZipSyncMode.OVERLAY) strings.overlayDesc else strings.mirrorDesc,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(strings.pushToNewBranch, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                    Switch(checked = createPatchBranch, onCheckedChange = { createPatchBranch = it })
                }

                if (createPatchBranch) {
                    OutlinedTextField(
                        value = patchBranchName,
                        onValueChange = { patchBranchName = it },
                        label = { Text(strings.newBranchName) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("feat:", "fix:", "chore:").forEach { prefix ->
                        FilterChip(
                            selected = commitMessage.startsWith(prefix),
                            onClick = { commitMessage = "$prefix sync ${selectedFiles.size} files" },
                            label = { Text(prefix) }
                        )
                    }
                }

                OutlinedTextField(
                    value = commitMessage,
                    onValueChange = { commitMessage = it },
                    label = { Text(strings.commitMessageLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isPushing) {
                    val pct = (animatedProgress * 100).toInt().coerceIn(0, 100)
                    val stageLabel = when (uploadStage) {
                        "ref" -> if (language == AppLanguage.PERSIAN) "آماده‌سازی شاخه..." else "Preparing branch..."
                        "blob" -> if (language == AppLanguage.PERSIAN) "آپلود فایل $uploadUploaded از $uploadTotal" else "Uploading $uploadUploaded / $uploadTotal"
                        "tree" -> if (language == AppLanguage.PERSIAN) "ساخت ساختار Git..." else "Building Git tree..."
                        "commit" -> if (language == AppLanguage.PERSIAN) "ثبت کامیت نهایی..." else "Creating commit..."
                        else -> if (language == AppLanguage.PERSIAN) "در حال همگام‌سازی..." else "Syncing..."
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.elevated, RoundedCornerShape(12.dp))
                            .border(1.dp, colors.border, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stageLabel, style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Text("$pct%", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
                            color = colors.accent,
                            trackColor = colors.background
                        )
                        if (uploadCurrentFile.isNotBlank()) {
                            Text(
                                text = uploadCurrentFile,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (pushError != null) {
                    Text(text = pushError.orEmpty(), color = colors.diffRemoved, style = MaterialTheme.typography.bodyMedium)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val dir = extractDir ?: return@OutlinedButton
                            ZipPushWorker.enqueue(
                                context = context,
                                username = username,
                                repoFullName = repo.fullName,
                                branch = baseBranch,
                                extractDir = dir,
                                files = selectedFiles.toList(),
                                commitMessage = commitMessage.ifBlank { "update via Pyxelor" },
                                mode = syncMode
                            )
                            onQueuedBackground()
                        },
                        enabled = !isPushing && selectedFiles.isNotEmpty() && !createPatchBranch,
                        modifier = Modifier.height(50.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(strings.queueButton, color = colors.textPrimary)
                    }

                    Button(
                        onClick = {
                            val dir = extractDir ?: return@Button
                            scope.launch {
                                isPushing = true
                                uploadProgress = 0.02f
                                uploadUploaded = 0
                                uploadTotal = selectedFiles.size
                                uploadCurrentFile = ""
                                uploadStage = "ref"
                                pushError = null
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                val targetBranch = if (createPatchBranch) {
                                    syncEngine.createBranch(token, repo.fullName, baseBranch, patchBranchName.trim())
                                        .getOrElse {
                                            pushError = it.message ?: "Branch creation failed"
                                            isPushing = false
                                            return@launch
                                        }
                                } else {
                                    baseBranch
                                }

                                syncEngine.pushExtractedFiles(
                                    token = token,
                                    repoFullName = repo.fullName,
                                    branch = targetBranch,
                                    extractedDir = dir,
                                    relativePaths = selectedFiles.toList(),
                                    commitMessage = commitMessage.ifBlank { "update via Pyxelor" },
                                    mode = syncMode,
                                    onProgress = { uploaded, total, currentFile, stage ->
                                        uploadUploaded = uploaded
                                        uploadTotal = total
                                        uploadCurrentFile = currentFile
                                        uploadStage = stage
                                        uploadProgress = when (stage) {
                                            "ref" -> 0.04f
                                            "blob" -> 0.05f + 0.80f * (uploaded.toFloat() / total.coerceAtLeast(1).toFloat())
                                            "tree" -> 0.90f
                                            "commit" -> 0.96f
                                            "done" -> 1.0f
                                            else -> uploadProgress
                                        }
                                    }
                                ).onSuccess { sha ->
                                    dir.deleteRecursively()
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onPushSuccess(sha)
                                }.onFailure { err ->
                                    pushError = err.message ?: strings.pushFailed
                                }
                                isPushing = false
                            }
                        },
                        enabled = !isPushing && selectedFiles.isNotEmpty(),
                        modifier = Modifier.weight(1f).height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                    ) {
                        AnimatedContent(targetState = isPushing, label = "pushBtn") { pushing ->
                            if (pushing) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.onAccent)
                                    Text("${(animatedProgress * 100).toInt()}%", color = colors.onAccent)
                                }
                            } else {
                                Text(strings.pushFilesButton(selectedFiles.size))
                            }
                        }
                    }
                }
            }
        }
    }

    val preview = previewFile
    if (preview != null) {
        AlertDialog(
            onDismissRequest = { previewFile = null },
            containerColor = colors.surface,
            title = { Text(strings.previewTitle(preview.first), color = colors.textPrimary) },
            text = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        item {
                            Text(
                                text = preview.second,
                                fontFamily = FontFamily.Monospace,
                                color = colors.textSecondary,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { previewFile = null }) {
                    Text(strings.close, color = colors.accent)
                }
            }
        )
    }
}

@Composable
private fun StatusBadge(text: String, fg: Color, bg: Color) {
    Text(
        text = text,
        color = fg,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier
            .background(bg, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun ModePill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalPyxelorColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) colors.surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) colors.accent else colors.textSecondary,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

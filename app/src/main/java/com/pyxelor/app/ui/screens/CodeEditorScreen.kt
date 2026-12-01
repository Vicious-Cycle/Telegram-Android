package com.pyxelor.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pyxelor.app.ui.i18n.AppLanguage
import com.pyxelor.app.ui.i18n.LocalAppLanguage
import com.pyxelor.app.ui.i18n.LocalAppStrings
import com.pyxelor.app.ui.icons.PyxelorIcons
import com.pyxelor.app.ui.theme.LocalPyxelorColors
import kotlin.math.roundToInt

private class CodeSyntaxTransformation(
    private val keywordColor: Color,
    private val keyColor: Color,
    private val stringColor: Color,
    private val commentColor: Color,
    private val numberColor: Color,
    private val defaultColor: Color
) : VisualTransformation {

    private val yamlOrJsonKeyRegex = Regex("(?m)^\\s*-?\\s*([A-Za-z0-9_.-]+):")
    private val keywordRegex = Regex(
        "\\b(fun|val|var|class|object|interface|data|enum|return|if|else|when|for|while|import|package|private|public|suspend|override|true|false|null|int|void|const|auto|namespace|include|def|async|await|function|let|export|from|runs-on|uses|with|run|name|on|jobs|steps|env|needs)\\b"
    )
    private val stringRegex = Regex("\"([^\"\\\\]|\\\\.)*\"|'([^'\\\\]|\\\\.)*'")
    private val commentRegex = Regex("//.*|/\\*[\\s\\S]*?\\*/|#.*")
    private val numberRegex = Regex("\\b\\d+(\\.\\d+)?\\b")

    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val highlighted = buildAnnotatedString {
            append(raw)
            addStyle(SpanStyle(color = defaultColor), 0, raw.length)
            yamlOrJsonKeyRegex.findAll(raw).forEach { m ->
                val g = m.groups[1] ?: return@forEach
                addStyle(SpanStyle(color = keyColor, fontWeight = FontWeight.Medium), g.range.first, g.range.last + 1)
            }
            keywordRegex.findAll(raw).forEach {
                addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1)
            }
            numberRegex.findAll(raw).forEach {
                addStyle(SpanStyle(color = numberColor), it.range.first, it.range.last + 1)
            }
            stringRegex.findAll(raw).forEach {
                addStyle(SpanStyle(color = stringColor), it.range.first, it.range.last + 1)
            }
            commentRegex.findAll(raw).forEach {
                addStyle(SpanStyle(color = commentColor), it.range.first, it.range.last + 1)
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

@Composable
fun CodeEditorScreen(
    filePath: String,
    initialContent: String,
    isNewFile: Boolean,
    isBusy: Boolean,
    onClose: () -> Unit,
    onPushFile: (newContent: String, commitMessage: String) -> Unit,
    onDeleteFile: (() -> Unit)? = null
) {
    val colors = LocalPyxelorColors.current
    val strings = LocalAppStrings.current
    val language = LocalAppLanguage.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isEditMode by remember(filePath) { mutableStateOf(isNewFile) }
    var fieldValue by remember(filePath) { mutableStateOf(TextFieldValue(initialContent)) }
    var undoStack by remember { mutableStateOf<List<TextFieldValue>>(emptyList()) }
    var wordWrap by remember { mutableStateOf(false) }
    var showDiffPreview by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var commitMessage by remember(filePath) {
        mutableStateOf(if (isNewFile) "feat: add $filePath" else "edit: update $filePath")
    }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val isModified = fieldValue.text != initialContent || isNewFile
    val lineStarts = remember(fieldValue.text) {
        buildList {
            add(0)
            fieldValue.text.forEachIndexed { idx, ch ->
                if (ch == '\n') add(idx + 1)
            }
        }
    }
    val lineCount = lineStarts.size

    val syntaxTransformation = remember(colors) {
        CodeSyntaxTransformation(
            keywordColor = colors.accent,
            keyColor = colors.diffAdded,
            stringColor = colors.diffModified,
            commentColor = colors.textSecondary.copy(alpha = 0.7f),
            numberColor = colors.accent.copy(alpha = 0.85f),
            defaultColor = colors.textPrimary
        )
    }

    fun insertToken(snippet: String) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        undoStack = (undoStack + fieldValue).takeLast(20)
        val sel = fieldValue.selection
        val current = fieldValue.text
        val newText = current.substring(0, sel.start) + snippet + current.substring(sel.end)
        val cursor = sel.start + snippet.length
        fieldValue = TextFieldValue(newText, TextRange(cursor))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.codeBg)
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
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(
                onClick = onClose,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(strings.close, color = colors.textSecondary)
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = filePath.substringAfterLast('/'),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = strings.linesSaved(lineCount, isModified),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isModified) colors.diffModified else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!isEditMode) {
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(fieldValue.text))
                        Toast.makeText(context, strings.copied, Toast.LENGTH_SHORT).show()
                    }
                ) {
                    val copyIcon = remember(colors) { PyxelorIcons.copy(colors.textSecondary) }
                    Image(imageVector = copyIcon, contentDescription = strings.copyAll, modifier = Modifier.size(18.dp))
                }
                Button(
                    onClick = { isEditMode = true },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    val editIcon = remember(colors) { PyxelorIcons.edit(colors.onAccent) }
                    Image(imageVector = editIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (language == AppLanguage.PERSIAN) "ویرایش" else "Edit", maxLines = 1)
                }
            } else {
                if (onDeleteFile != null && !isNewFile) {
                    TextButton(
                        onClick = onDeleteFile,
                        enabled = !isBusy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(strings.del, color = colors.diffRemoved)
                    }
                }
                Button(
                    onClick = { showDiffPreview = true },
                    enabled = isModified && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.accent,
                        contentColor = colors.onAccent,
                        disabledContainerColor = colors.elevated,
                        disabledContentColor = colors.textSecondary
                    )
                ) {
                    Text(if (isBusy) "..." else strings.reviewAndPush, maxLines = 1)
                }
            }
        }

        // File breadcrumb bar
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = filePath,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            )
        }

        if (showSearch) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.elevated)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.findInFile) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                val matches = remember(fieldValue.text, searchQuery) {
                    if (searchQuery.isEmpty()) 0 else Regex.escape(searchQuery).toRegex(RegexOption.IGNORE_CASE).findAll(fieldValue.text).count()
                }
                Text("$matches", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                TextButton(onClick = { showSearch = false; searchQuery = "" }) {
                    Text(strings.done, color = colors.textSecondary)
                }
            }
        }

        // Code area forced LTR with exact pixel-aligned line numbers
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            val fallbackLinePx = with(density) { 20.sp.toPx() }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(vScroll)
                    .padding(vertical = 10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(46.dp)
                        .background(colors.codeBg)
                        .padding(end = 8.dp)
                ) {
                    val layout = textLayoutResult
                    lineStarts.forEachIndexed { idx, offset ->
                        val topPx = if (layout != null && offset <= layout.layoutInput.text.length) {
                            val visualLine = layout.getLineForOffset(offset)
                            layout.getLineTop(visualLine)
                        } else {
                            idx * fallbackLinePx
                        }
                        Text(
                            text = "${idx + 1}",
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 20.sp,
                                color = colors.textSecondary.copy(alpha = 0.55f)
                            ),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset { IntOffset(0, topPx.roundToInt()) }
                        )
                    }
                }

                val editorModifier = if (wordWrap) {
                    Modifier.weight(1f).padding(end = 12.dp)
                } else {
                    Modifier.weight(1f).horizontalScroll(hScroll).padding(end = 24.dp)
                }

                BasicTextField(
                    value = fieldValue,
                    onValueChange = { next ->
                        if (isEditMode) {
                            if (next.text != fieldValue.text) {
                                undoStack = (undoStack + fieldValue).takeLast(20)
                            }
                            fieldValue = next
                        }
                    },
                    readOnly = !isEditMode,
                    onTextLayout = { textLayoutResult = it },
                    modifier = editorModifier,
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = colors.textPrimary
                    ),
                    cursorBrush = SolidColor(if (isEditMode) colors.accent else Color.Transparent),
                    visualTransformation = syntaxTransformation
                )
            }
        }

        // Bottom toolbar
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .border(1.dp, colors.border)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isEditMode) {
                item {
                    EditorChip(strings.undo, enabled = undoStack.isNotEmpty()) {
                        if (undoStack.isNotEmpty()) {
                            fieldValue = undoStack.last()
                            undoStack = undoStack.dropLast(1)
                        }
                    }
                }
            }
            item { EditorChip(strings.find) { showSearch = !showSearch } }
            item { EditorChip(if (wordWrap) strings.wrapOn else strings.wrapOff) { wordWrap = !wordWrap } }
            item {
                EditorChip(strings.copyAll) {
                    clipboard.setText(AnnotatedString(fieldValue.text))
                    Toast.makeText(context, strings.copied, Toast.LENGTH_SHORT).show()
                }
            }
            if (isEditMode) {
                items(listOf("Tab" to "    ", "{}" to "{}", "()" to "()", "[]" to "[]", "=" to " = ", "\"" to "\"\"", ";" to ";", "/" to "/")) { (label, token) ->
                    EditorChip(label) { insertToken(token) }
                }
            }
        }
    }

    if (showDiffPreview) {
        val diffLines = remember(initialContent, fieldValue.text) {
            computeSimpleDiff(initialContent, fieldValue.text, strings.noLineChanges)
        }
        AlertDialog(
            onDismissRequest = { showDiffPreview = false },
            containerColor = colors.surface,
            title = { Text(strings.reviewChanges, color = colors.textPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .background(colors.codeBg, RoundedCornerShape(10.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(8.dp)
                        ) {
                            items(diffLines) { (prefix, line) ->
                                val (fg, bg) = when (prefix) {
                                    '+' -> colors.diffAdded to colors.diffAddedBg
                                    '-' -> colors.diffRemoved to colors.diffRemovedBg
                                    else -> colors.textSecondary to Color.Transparent
                                }
                                Text(
                                    text = "$prefix $line",
                                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                                    color = fg,
                                    modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = commitMessage,
                        onValueChange = { commitMessage = it },
                        label = { Text(strings.commitMessageLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDiffPreview = false
                        onPushFile(fieldValue.text, commitMessage.ifBlank { "update $filePath" })
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent)
                ) {
                    Text(strings.commitAndPush)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiffPreview = false }) {
                    Text(strings.back, color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun EditorChip(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalPyxelorColors.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = colors.elevated,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) colors.textPrimary else colors.textSecondary.copy(alpha = 0.4f),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private fun computeSimpleDiff(oldText: String, newText: String, emptyMsg: String): List<Pair<Char, String>> {
    val oldLines = oldText.lines()
    val newLines = newText.lines()
    val oldSet = oldLines.toSet()
    val newSet = newLines.toSet()
    val out = mutableListOf<Pair<Char, String>>()
    oldLines.forEach { if (it !in newSet) out.add('-' to it) }
    newLines.forEach { if (it !in oldSet) out.add('+' to it) }
    if (out.isEmpty()) out.add(' ' to emptyMsg)
    return out.take(120)
}

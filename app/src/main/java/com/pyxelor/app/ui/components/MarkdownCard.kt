package com.pyxelor.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pyxelor.app.ui.theme.LocalPyxelorColors
import com.pyxelor.app.ui.theme.PyxelorColorPalette

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    data class Bullet(val prefix: String, val text: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class CodeBlock(val lang: String, val code: String) : MdBlock()
    data class Badges(val items: List<Pair<String, String>>) : MdBlock()
    data class BannerLabel(val label: String) : MdBlock()
    data class Table(val rows: List<List<String>>) : MdBlock()
    data object Divider : MdBlock()
}

private val badgeRegex = Regex("\\[!\\[([^\\]]*)]\\([^)]*\\)]\\(([^)]*)\\)")
private val imgTagRegex = Regex("<img\\s+[^>]*alt=[\"']([^\"']+)[\"'][^>]*/?>", RegexOption.IGNORE_CASE)
private val htmlTagRegex = Regex("</?(?:div|p|center|span|br|hr|a|img|table|thead|tbody|tr|th|td|sub|sup|details|summary)[^>]*>", RegexOption.IGNORE_CASE)
private val numberedListRegex = Regex("^(\\d+\\.)\\s+(.*)$")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkdownCard(markdown: String, title: String = "README.md") {
    val colors = LocalPyxelorColors.current
    val uriHandler = LocalUriHandler.current
    val blocks = parseMarkdownBlocks(markdown)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(14.dp))
                .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = colors.accent
            )
            HorizontalDivider(color = colors.border)

            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Divider -> HorizontalDivider(color = colors.border)
                    is MdBlock.BannerLabel -> {
                        Text(
                            text = block.label,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }
                    is MdBlock.Heading -> {
                        val size = when (block.level) {
                            1 -> 20.sp
                            2 -> 17.sp
                            3 -> 15.sp
                            else -> 14.sp
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = buildInlineMarkdown(block.text, colors),
                                fontSize = size,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            if (block.level <= 2) {
                                HorizontalDivider(color = colors.border.copy(alpha = 0.6f))
                            }
                        }
                    }
                    is MdBlock.Paragraph -> {
                        Text(
                            text = buildInlineMarkdown(block.text, colors),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textPrimary
                        )
                    }
                    is MdBlock.Bullet -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(block.prefix, color = colors.accent, fontWeight = FontWeight.Bold)
                            Text(
                                text = buildInlineMarkdown(block.text, colors),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MdBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.elevated.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(18.dp)
                                    .background(colors.accent, RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = buildInlineMarkdown(block.text, colors),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textSecondary
                            )
                        }
                    }
                    is MdBlock.CodeBlock -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.codeBg, RoundedCornerShape(10.dp))
                                .border(1.dp, colors.border, RoundedCornerShape(10.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (block.lang.isNotBlank()) {
                                Text(
                                    text = block.lang,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textSecondary
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clipToBounds()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = block.code,
                                    style = TextStyle(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp
                                    ),
                                    color = colors.textPrimary,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    is MdBlock.Table -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp))
                        ) {
                            block.rows.forEachIndexed { rowIdx, cols ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (rowIdx == 0) colors.elevated else colors.surface)
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    cols.forEach { cell ->
                                        Text(
                                            text = buildInlineMarkdown(cell, colors),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (rowIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                if (rowIdx < block.rows.lastIndex) {
                                    HorizontalDivider(color = colors.border.copy(alpha = 0.5f))
                                }
                            }
                        }
                    }
                    is MdBlock.Badges -> {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            block.items.forEach { (label, url) ->
                                Text(
                                    text = label.ifBlank { "Badge" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(colors.accentSoft)
                                        .border(1.dp, colors.accent.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                        .clickable {
                                            if (url.startsWith("http")) {
                                                runCatching { uriHandler.openUri(url) }
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.lines()
    val out = mutableListOf<MdBlock>()
    val pendingBadges = mutableListOf<Pair<String, String>>()
    val pendingTable = mutableListOf<List<String>>()
    var inCode = false
    var codeLang = ""
    val codeBuf = StringBuilder()

    fun flushBadges() {
        if (pendingBadges.isNotEmpty()) {
            out.add(MdBlock.Badges(pendingBadges.toList()))
            pendingBadges.clear()
        }
    }

    fun flushTable() {
        if (pendingTable.isNotEmpty()) {
            out.add(MdBlock.Table(pendingTable.toList()))
            pendingTable.clear()
        }
    }

    for (rawLine in lines) {
        val trimmed = rawLine.trim()
        if (trimmed.startsWith("```")) {
            flushBadges()
            flushTable()
            if (!inCode) {
                inCode = true
                codeLang = trimmed.removePrefix("```").trim()
                codeBuf.clear()
            } else {
                inCode = false
                out.add(MdBlock.CodeBlock(codeLang, codeBuf.toString().trimEnd()))
            }
            continue
        }
        if (inCode) {
            codeBuf.appendLine(rawLine)
            continue
        }

        val imgMatch = imgTagRegex.find(trimmed)
        if (imgMatch != null && trimmed.startsWith("<")) {
            flushBadges()
            flushTable()
            val alt = imgMatch.groupValues[1].trim()
            if (alt.isNotBlank()) out.add(MdBlock.BannerLabel(alt))
            continue
        }

        val badgeMatches = badgeRegex.findAll(trimmed).toList()
        if (badgeMatches.isNotEmpty() && badgeRegex.replace(trimmed, "").trim().isEmpty()) {
            flushTable()
            badgeMatches.forEach { m ->
                pendingBadges.add(m.groupValues[1] to m.groupValues[2])
            }
            continue
        }

        val cleaned = htmlTagRegex.replace(trimmed, "").trim()
        if (cleaned.isEmpty()) {
            flushBadges()
            flushTable()
            continue
        }
        flushBadges()

        if (cleaned.startsWith("|") && cleaned.endsWith("|")) {
            val cells = cleaned.trim('|').split("|").map { it.trim() }
            val isSeparator = cells.all { it.isNotEmpty() && it.all { ch -> ch == '-' || ch == ':' } }
            if (!isSeparator) pendingTable.add(cells)
            continue
        } else {
            flushTable()
        }

        val numMatch = numberedListRegex.find(cleaned)
        when {
            cleaned == "---" || cleaned == "***" || cleaned == "___" -> out.add(MdBlock.Divider)
            cleaned.startsWith("#### ") -> out.add(MdBlock.Heading(4, cleaned.removePrefix("#### ")))
            cleaned.startsWith("### ") -> out.add(MdBlock.Heading(3, cleaned.removePrefix("### ")))
            cleaned.startsWith("## ") -> out.add(MdBlock.Heading(2, cleaned.removePrefix("## ")))
            cleaned.startsWith("# ") -> out.add(MdBlock.Heading(1, cleaned.removePrefix("# ")))
            cleaned.startsWith("> ") -> out.add(MdBlock.Quote(cleaned.removePrefix("> ")))
            cleaned.startsWith("- ") || cleaned.startsWith("* ") -> out.add(MdBlock.Bullet("•", cleaned.drop(2)))
            numMatch != null -> out.add(MdBlock.Bullet(numMatch.groupValues[1], numMatch.groupValues[2]))
            else -> out.add(MdBlock.Paragraph(cleaned))
        }
    }
    flushBadges()
    flushTable()
    if (inCode && codeBuf.isNotEmpty()) {
        out.add(MdBlock.CodeBlock(codeLang, codeBuf.toString().trimEnd()))
    }
    return out
}

private fun buildInlineMarkdown(input: String, colors: PyxelorColorPalette): AnnotatedString {
    return buildAnnotatedString {
        appendInlineSegment(input, colors)
    }
}

private fun AnnotatedString.Builder.appendInlineSegment(input: String, colors: PyxelorColorPalette) {
    var i = 0
    while (i < input.length) {
        when {
            input[i] == '[' -> {
                val closeBracket = input.indexOf(']', i + 1)
                if (closeBracket != -1 && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                    val closeParen = input.indexOf(')', closeBracket + 2)
                    if (closeParen != -1) {
                        val label = input.substring(i + 1, closeBracket)
                        val url = input.substring(closeBracket + 2, closeParen)
                        val linkStyle = TextLinkStyles(
                            style = SpanStyle(
                                color = colors.accent,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        )
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            pushLink(LinkAnnotation.Url(url, linkStyle))
                            appendInlineSegment(label, colors)
                            pop()
                        } else {
                            pushStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.Medium))
                            appendInlineSegment(label, colors)
                            pop()
                        }
                        i = closeParen + 1
                        continue
                    }
                }
                append(input[i])
                i++
            }
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end != -1) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    appendInlineSegment(input.substring(i + 2, end), colors)
                    pop()
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            input[i] == '`' -> {
                val end = input.indexOf('`', i + 1)
                if (end != -1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = colors.elevated,
                            color = colors.accent
                        )
                    )
                    append(" ${input.substring(i + 1, end)} ")
                    pop()
                    i = end + 1
                } else {
                    append('`')
                    i++
                }
            }
            input[i] == '*' -> {
                val end = input.indexOf('*', i + 1)
                if (end != -1 && end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    appendInlineSegment(input.substring(i + 1, end), colors)
                    pop()
                    i = end + 1
                } else {
                    append('*')
                    i++
                }
            }
            else -> {
                append(input[i])
                i++
            }
        }
    }
}

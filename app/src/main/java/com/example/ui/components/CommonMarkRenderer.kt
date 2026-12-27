package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAioVisualTokens

/**
 * Pure-Kotlin block-level CommonMark + GFM table AST (Spec v2 Section 10.6.A).
 * Streaming-safe: closed blocks stay locked, and an unclosed fence renders as plain text
 * until closed so raw backticks/stars never flash during generation.
 */
sealed interface CmBlock {
    data class Heading(val level: Int, val text: String) : CmBlock
    data class Paragraph(val text: String) : CmBlock
    data class BulletItem(val text: String) : CmBlock
    data class NumberedItem(val index: String, val text: String) : CmBlock
    data class CodeBlock(val language: String, val code: String, val isClosed: Boolean) : CmBlock
    data class TableBlock(val headers: List<String>, val rows: List<List<String>>) : CmBlock
    data object Divider : CmBlock
}

fun parseCommonMarkBlocks(markdown: String, isStreaming: Boolean = false): List<CmBlock> {
    if (markdown.isBlank()) return emptyList()
    val lines = markdown.replace("\r\n", "\n").split('\n')
    val blocks = mutableListOf<CmBlock>()
    var i = 0
    val paraBuf = mutableListOf<String>()

    fun flushPara() {
        if (paraBuf.isNotEmpty()) {
            blocks.add(CmBlock.Paragraph(paraBuf.joinToString("\n").trim()))
            paraBuf.clear()
        }
    }

    while (i < lines.size) {
        val raw = lines[i]
        val trimmed = raw.trim()

        // Fenced code block
        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            var j = i + 1
            var closed = false
            while (j < lines.size) {
                if (lines[j].trim().startsWith("```")) {
                    closed = true
                    j++
                    break
                }
                codeLines.add(lines[j])
                j++
            }
            if (!closed && isStreaming) {
                // Keep unclosed fence calm and plain while streaming
                blocks.add(CmBlock.Paragraph(codeLines.joinToString("\n")))
            } else {
                blocks.add(CmBlock.CodeBlock(language = lang, code = codeLines.joinToString("\n"), isClosed = closed))
            }
            i = j
            continue
        }

        // Blank line
        if (trimmed.isEmpty()) {
            flushPara()
            i++
            continue
        }

        // Horizontal divider (--- or ***)
        if (Regex("""^([-*_])\1{2,}$""").matches(trimmed)) {
            flushPara()
            blocks.add(CmBlock.Divider)
            i++
            continue
        }

        // Heading (limit visual hierarchy to 2 levels per Spec v2)
        val headingMatch = Regex("""^(#{1,6})\s+(.+)$""").find(trimmed)
        if (headingMatch != null) {
            flushPara()
            val lvl = if (headingMatch.groupValues[1].length <= 2) 1 else 2
            blocks.add(CmBlock.Heading(level = lvl, text = headingMatch.groupValues[2].trim()))
            i++
            continue
        }

        // GFM table detection
        if (trimmed.contains('|') && i + 1 < lines.size &&
            Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)+\|?\s*$""").matches(lines[i + 1])
        ) {
            flushPara()
            val headers = splitTableRow(trimmed)
            val rows = mutableListOf<List<String>>()
            var j = i + 2
            while (j < lines.size && lines[j].contains('|') && lines[j].isNotBlank()) {
                rows.add(splitTableRow(lines[j].trim()))
                j++
            }
            blocks.add(CmBlock.TableBlock(headers, rows))
            i = j
            continue
        }

        // Bullet list item
        val bulletMatch = Regex("""^[-*]\s+(.+)$""").find(trimmed)
        if (bulletMatch != null) {
            flushPara()
            blocks.add(CmBlock.BulletItem(bulletMatch.groupValues[1]))
            i++
            continue
        }

        // Numbered list item
        val numMatch = Regex("""^(\d+\.)\s+(.+)$""").find(trimmed)
        if (numMatch != null) {
            flushPara()
            blocks.add(CmBlock.NumberedItem(numMatch.groupValues[1], numMatch.groupValues[2]))
            i++
            continue
        }

        paraBuf.add(raw)
        i++
    }
    flushPara()
    return blocks
}

private fun splitTableRow(row: String): List<String> =
    row.trim().trim('|').split('|').map { it.trim() }

@Composable
fun CommonMarkContent(
    markdown: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
    onOpenFilePath: ((String) -> Unit)? = null
) {
    val blocks = remember(markdown, isStreaming) {
        parseCommonMarkBlocks(markdown, isStreaming)
    }
    val tokens = LocalAioVisualTokens.current
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = 16.sp,
        lineHeight = 24.sp
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is CmBlock.Heading -> {
                    Text(
                        text = renderInlineCommonMark(block.text, tokens.codeSurface, MaterialTheme.colorScheme.onSurface),
                        style = if (block.level == 1) {
                            MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                        } else {
                            MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        },
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                is CmBlock.Paragraph -> {
                    Text(
                        text = renderInlineCommonMark(block.text, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface),
                        style = bodyStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                is CmBlock.BulletItem -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "•",
                            style = bodyStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(18.dp)
                        )
                        Text(
                            text = renderInlineCommonMark(block.text, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface),
                            style = bodyStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is CmBlock.NumberedItem -> {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = block.index,
                            style = bodyStyle.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(26.dp)
                        )
                        Text(
                            text = renderInlineCommonMark(block.text, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface),
                            style = bodyStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                CmBlock.Divider -> {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }

                is CmBlock.CodeBlock -> {
                    CalmCodeBlock(language = block.language, code = block.code)
                }

                is CmBlock.TableBlock -> {
                    CalmStackedTableCard(headers = block.headers, rows = block.rows)
                }
            }
        }
    }
}

@Composable
private fun CalmCodeBlock(
    language: String,
    code: String
) {
    val context = LocalContext.current
    val tokens = LocalAioVisualTokens.current
    var wrapLines by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }
    val lines = remember(code) { code.lines() }
    val needsFold = lines.size > 12
    val visibleCode = if (needsFold && !expanded) lines.take(12).joinToString("\n") else code

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = tokens.codeSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(tokens.codeHeaderSurface)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "Text" }.replaceFirstChar { it.uppercase() },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { wrapLines = !wrapLines },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Outlined.WrapText,
                            contentDescription = if (wrapLines) "Switch to horizontal scroll" else "Wrap lines",
                            tint = if (wrapLines) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Code", code))
                            Toast.makeText(context, "Copied code", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            contentDescription = "Copy code",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            val textMod = Modifier
                .fillMaxWidth()
                .let { if (!wrapLines) it.horizontalScroll(rememberScrollState()) else it }
                .padding(12.dp)
            Text(
                text = visibleCode,
                fontFamily = JetBrainsMonoFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface,
                softWrap = wrapLines,
                modifier = textMod
            )
            if (needsFold) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(if (expanded) "Show less" else "Show all (${lines.size} lines)")
                }
            }
        }
    }
}

@Composable
private fun CalmStackedTableCard(
    headers: List<String>,
    rows: List<List<String>>
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            rows.forEachIndexed { rIdx, row ->
                if (rIdx > 0) {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    headers.forEachIndexed { cIdx, header ->
                        val cell = row.getOrNull(cIdx).orEmpty()
                        if (cell.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = header,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(104.dp)
                                )
                                Text(
                                    text = cell,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun renderInlineCommonMark(
    text: String,
    codeChipBg: androidx.compose.ui.graphics.Color,
    inkColor: androidx.compose.ui.graphics.Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = inkColor))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeChipBg,
                            fontSize = 14.sp
                        )
                    )
                    append(" ${text.substring(i + 1, end)} ")
                    pop()
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

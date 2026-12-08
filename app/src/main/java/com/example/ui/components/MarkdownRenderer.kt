package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeBlockBgDark
import com.example.ui.theme.CodeBlockHeaderDark
import com.example.ui.theme.CodeCommentColor
import com.example.ui.theme.CodeKeywordColor
import com.example.ui.theme.CodeNumberColor
import com.example.ui.theme.CodePlainColor
import com.example.ui.theme.CodeStringColor
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay

private sealed class MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock()
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
    data class Quote(val text: String) : MarkdownBlock()
    data class BulletItem(val bullet: String, val text: String) : MarkdownBlock()
    data object Divider : MarkdownBlock()
}

private fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = raw.replace("\r\n", "\n").split("\n")
    var idx = 0

    while (idx < lines.size) {
        val line = lines[idx]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val codeLines = mutableListOf<String>()
            idx++
            while (idx < lines.size && !lines[idx].trim().startsWith("```")) {
                codeLines.add(lines[idx])
                idx++
            }
            if (idx < lines.size) idx++ // consume closing ```
            blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
            continue
        }

        if (trimmed.isEmpty()) {
            idx++
            continue
        }

        if (trimmed == "---" || trimmed == "***" || trimmed == "___") {
            blocks.add(MarkdownBlock.Divider)
            idx++
            continue
        }

        val headingMatch = Regex("^(#{1,3})\\s+(.*)$").find(trimmed)
        if (headingMatch != null) {
            blocks.add(
                MarkdownBlock.Heading(
                    level = headingMatch.groupValues[1].length,
                    text = headingMatch.groupValues[2],
                )
            )
            idx++
            continue
        }

        if (trimmed.startsWith("> ")) {
            val quoteLines = mutableListOf<String>()
            while (idx < lines.size && lines[idx].trim().startsWith("> ")) {
                quoteLines.add(lines[idx].trim().removePrefix("> "))
                idx++
            }
            blocks.add(MarkdownBlock.Quote(quoteLines.joinToString("\n")))
            continue
        }

        val bulletMatch = Regex("^([-*•]|\\d+\\.)\\s+(.*)$").find(trimmed)
        if (bulletMatch != null) {
            val marker = bulletMatch.groupValues[1]
            val bullet = if (marker in setOf("-", "*", "•")) "•" else marker
            blocks.add(MarkdownBlock.BulletItem(bullet, bulletMatch.groupValues[2]))
            idx++
            continue
        }

        val paraLines = mutableListOf<String>()
        while (idx < lines.size) {
            val current = lines[idx].trim()
            if (current.isEmpty() ||
                current.startsWith("```") ||
                current.startsWith("#") ||
                current.startsWith("> ") ||
                current == "---" ||
                Regex("^([-*•]|\\d+\\.)\\s+").containsMatchIn(current)
            ) {
                break
            }
            paraLines.add(lines[idx])
            idx++
        }
        if (paraLines.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
        } else {
            idx++
        }
    }
    return blocks
}

private fun parseInlineMarkdown(
    text: String,
    inlineCodeBg: Color,
    inlineCodeColor: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            background = inlineCodeBg,
                            color = inlineCodeColor,
                            fontSize = 13.5.sp,
                        )
                    ) {
                        append(" ${text.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '*' && (i + 1 < text.length && text[i + 1] != ' ') -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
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

private val codeKeywords = setOf(
    "fun", "val", "var", "class", "object", "interface", "data", "sealed", "enum", "suspend",
    "return", "if", "else", "when", "for", "while", "try", "catch", "finally", "throw", "import",
    "package", "private", "public", "internal", "override", "true", "false", "null", "def", "async",
    "await", "from", "const", "let", "function", "export", "default", "SELECT", "FROM", "WHERE",
    "INSERT", "UPDATE", "DELETE", "CREATE", "TABLE", "ORDER", "BY", "JOIN", "AND", "OR", "NOT"
)

private fun highlightCode(code: String): AnnotatedString = buildAnnotatedString {
    val tokenRegex = Regex(
        """(//[^\n]*|#[^\n]*|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\b\d+(?:\.\d+)?\b|\b[A-Za-z_][A-Za-z0-9_]*\b)"""
    )
    var lastIndex = 0
    for (match in tokenRegex.findAll(code)) {
        if (match.range.first > lastIndex) {
            withStyle(SpanStyle(color = CodePlainColor)) {
                append(code.substring(lastIndex, match.range.first))
            }
        }
        val token = match.value
        val color = when {
            token.startsWith("//") || token.startsWith("#") -> CodeCommentColor
            token.startsWith("\"") || token.startsWith("'") -> CodeStringColor
            token[0].isDigit() -> CodeNumberColor
            token in codeKeywords -> CodeKeywordColor
            else -> CodePlainColor
        }
        withStyle(SpanStyle(color = color)) {
            append(token)
        }
        lastIndex = match.range.last + 1
    }
    if (lastIndex < code.length) {
        withStyle(SpanStyle(color = CodePlainColor)) {
            append(code.substring(lastIndex))
        }
    }
}

@Composable
fun MarkdownMessageText(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val inlineCodeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val inlineCodeColor = MaterialTheme.colorScheme.primary

    SelectionContainer {
        Column(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            blocks.forEachIndexed { index, block ->
                when (block) {
                    is MarkdownBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.titleLarge
                            2 -> MaterialTheme.typography.titleMedium
                            else -> MaterialTheme.typography.titleSmall
                        }
                        Text(
                            text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor),
                            style = style,
                            color = textColor,
                        )
                    }
                    is MarkdownBlock.Paragraph -> {
                        Text(
                            text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor,
                        )
                    }
                    is MarkdownBlock.BulletItem -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = block.bullet,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor),
                                style = MaterialTheme.typography.bodyLarge,
                                color = textColor,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    is MarkdownBlock.Quote -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(end = 10.dp)
                                    .size(width = 3.dp, height = 20.dp)
                                    .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(2.dp))
                            )
                            Text(
                                text = parseInlineMarkdown(block.text, inlineCodeBg, inlineCodeColor),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is MarkdownBlock.CodeBlock -> {
                        CodeBlockCard(
                            language = block.language.ifBlank { "code" },
                            code = block.code,
                            blockIndex = index,
                        )
                    }
                    MarkdownBlock.Divider -> {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    blockIndex: Int,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val highlighted = remember(code) { highlightCode(code) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CodeBlockBgDark)
            .border(1.dp, Color(0xFF2B3342), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CodeBlockHeaderDark)
                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = language.lowercase(),
                style = MaterialTheme.typography.labelSmall,
                color = CodeCommentColor,
            )
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
                modifier = Modifier.testTag("copy_code_button_$blockIndex"),
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = if (copied) "Code copied" else "Copy code",
                    tint = if (copied) CodeStringColor else CodePlainColor,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (copied) "Copied" else "Copy",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (copied) CodeStringColor else CodePlainColor,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            Text(
                text = highlighted,
                fontFamily = MonoFontFamily,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
}

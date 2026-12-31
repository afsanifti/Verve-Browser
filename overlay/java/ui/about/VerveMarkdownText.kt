package org.chromium.chrome.browser.verve.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Bullet(val indentLevel: Int, val text: String) : MdBlock
    data class Numbered(val marker: String, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
}

@Composable
fun VerveMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val bodyColor = MaterialTheme.colorScheme.onSurfaceVariant
    val headingColor = MaterialTheme.colorScheme.onSurface
    val bulletColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }
                    Text(
                        text = remember(block.text, codeBg) {
                            parseInlineMarkdown(block.text, codeBg)
                        },
                        style = style,
                        fontWeight = FontWeight.SemiBold,
                        color = headingColor,
                        modifier = Modifier.padding(top = if (block.level <= 2) 4.dp else 2.dp),
                    )
                }

                is MdBlock.Bullet -> {
                    val startPad = (block.indentLevel * 16).dp
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = startPad),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (block.indentLevel == 0) "•" else "◦",
                            style = MaterialTheme.typography.bodyMedium,
                            color = bulletColor,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = remember(block.text, codeBg) {
                                parseInlineMarkdown(block.text, codeBg)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Numbered -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = block.marker,
                            style = MaterialTheme.typography.bodyMedium,
                            color = bulletColor,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.widthIn(min = 18.dp),
                        )
                        Text(
                            text = remember(block.text, codeBg) {
                                parseInlineMarkdown(block.text, codeBg)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                is MdBlock.Paragraph -> {
                    Text(
                        text = remember(block.text, codeBg) {
                            parseInlineMarkdown(block.text, codeBg)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = bodyColor,
                    )
                }
            }
        }
    }
}

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val result = mutableListOf<MdBlock>()
    val paragraphBuffer = StringBuilder()

    fun flushParagraph() {
        val text = paragraphBuffer.toString().trim()
        if (text.isNotEmpty()) {
            result.add(MdBlock.Paragraph(text))
        }
        paragraphBuffer.clear()
    }

    val numberedRegex = Regex("^(\\d+\\.)\\s+(.*)$")

    for (rawLine in lines) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            flushParagraph()
            continue
        }

        val leadingSpaces = rawLine.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val indentLevel = (leadingSpaces / 2).coerceAtMost(2)

        when {
            trimmed.startsWith("### ") -> {
                flushParagraph()
                result.add(MdBlock.Heading(3, trimmed.removePrefix("### ").trim()))
            }

            trimmed.startsWith("## ") -> {
                flushParagraph()
                result.add(MdBlock.Heading(2, trimmed.removePrefix("## ").trim()))
            }

            trimmed.startsWith("# ") -> {
                flushParagraph()
                result.add(MdBlock.Heading(1, trimmed.removePrefix("# ").trim()))
            }

            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                result.add(MdBlock.Bullet(indentLevel, trimmed.substring(2).trim()))
            }

            numberedRegex.matches(trimmed) -> {
                flushParagraph()
                val match = numberedRegex.matchEntire(trimmed)!!
                result.add(MdBlock.Numbered(match.groupValues[1], match.groupValues[2].trim()))
            }

            else -> {
                if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(' ')
                paragraphBuffer.append(trimmed)
            }
        }
    }
    flushParagraph()
    return result
}

private fun parseInlineMarkdown(
    input: String,
    codeBackground: Color,
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < input.length) {
        when {
            input.startsWith("**", i) -> {
                val end = input.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(input.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(input[i])
                    i++
                }
            }

            input[i] == '`' -> {
                val end = input.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = codeBackground,
                        ),
                    )
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(input[i])
                    i++
                }
            }

            input[i] == '*' -> {
                val end = input.indexOf('*', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(input.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(input[i])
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
package com.el_launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.el_launcher.service.rememberAsyncImage
import com.el_launcher.ui.theme.MinecraftFontFamily
import com.el_launcher.util.PlatformUtils

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val cleanBlocks = remember(markdown) {
        parseMarkdownBlocks(markdown)
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        cleanBlocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Header -> {
                    val (fontSize, lineHeight) = when (block.level) {
                        1 -> 22.sp to 28.sp
                        2 -> 19.sp to 25.sp
                        3 -> 17.sp to 23.sp
                        else -> 16.sp to 22.sp
                    }
                    Text(
                        text = block.text,
                        fontFamily = MinecraftFontFamily,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }
                is MarkdownBlock.Quote -> {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .background(com.el_launcher.ui.theme.themed(Color(0xFF6CB23E)))
                        )
                        Spacer(Modifier.width(10.dp))
                        ClickableMarkdownLine(annotated = block.annotated)
                    }
                }
                is MarkdownBlock.ListItem -> {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                        Text(
                            text = "• ",
                            fontFamily = MinecraftFontFamily,
                            fontSize = 16.sp,
                            lineHeight = 23.sp,
                            color = com.el_launcher.ui.theme.themed(Color(0xFF6CB23E))
                        )
                        ClickableMarkdownLine(annotated = block.annotated)
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    ClickableMarkdownLine(annotated = block.annotated)
                }
                is MarkdownBlock.Divider -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .height(1.dp)
                            .background(com.el_launcher.ui.theme.themed(Color(0xFF383634)))
                    )
                }
                is MarkdownBlock.ImageGroup -> {
                    if (block.images.size == 1) {
                        MarkdownSingleImage(block.images.first())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            block.images.forEach { img ->
                                MarkdownBadgeImage(img)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownSingleImage(img: MarkdownImage) {
    val bitmap = rememberAsyncImage(img.url)
    if (bitmap != null) {
        val aspect = bitmap.width.toFloat() / bitmap.height.toFloat().coerceAtLeast(1f)
        val isDivider = img.url.contains("divider", ignoreCase = true) || img.alt.contains("divider", ignoreCase = true) || aspect >= 8f
        val isHeadline = img.url.contains("headline", ignoreCase = true) || img.url.contains("large", ignoreCase = true)

        val modifier = Modifier
            .padding(vertical = if (isDivider) 6.dp else 6.dp)
            .clickable(enabled = !img.linkUrl.isNullOrBlank()) {
                img.linkUrl?.let { PlatformUtils.openFileOrUrl(it) }
            }
            .pointerHoverIcon(if (!img.linkUrl.isNullOrBlank()) PointerIcon.Hand else PointerIcon.Default)

        if (isDivider) {
            Image(
                bitmap = bitmap,
                contentDescription = img.alt,
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(max = 24.dp),
                contentScale = ContentScale.FillWidth,
                filterQuality = FilterQuality.High
            )
        } else if (isHeadline || (bitmap.height in 40..90 && aspect < 6f)) {
            Image(
                bitmap = bitmap,
                contentDescription = img.alt,
                modifier = modifier
                    .heightIn(max = 48.dp),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                filterQuality = FilterQuality.High
            )
        } else if (bitmap.height < 40) {
            Image(
                bitmap = bitmap,
                contentDescription = img.alt,
                modifier = modifier
                    .heightIn(max = 32.dp),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                filterQuality = FilterQuality.High
            )
        } else {
            // High-resolution screenshots, banners, and diagrams
            Image(
                bitmap = bitmap,
                contentDescription = img.alt,
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                filterQuality = FilterQuality.High
            )
        }
    }
}

@Composable
private fun MarkdownBadgeImage(img: MarkdownImage) {
    val bitmap = rememberAsyncImage(img.url)
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = img.alt,
            modifier = Modifier
                .heightIn(min = 20.dp, max = 44.dp)
                .wrapContentWidth()
                .clickable(enabled = !img.linkUrl.isNullOrBlank()) {
                    img.linkUrl?.let { PlatformUtils.openFileOrUrl(it) }
                }
                .pointerHoverIcon(if (!img.linkUrl.isNullOrBlank()) PointerIcon.Hand else PointerIcon.Default),
            contentScale = ContentScale.Fit,
            filterQuality = FilterQuality.High
        )
    }
}

@Composable
private fun ClickableMarkdownLine(annotated: AnnotatedString) {
    ClickableText(
        text = annotated,
        style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            color = Color(0xFFE5E0D8)
        ),
        onClick = { offset ->
            annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                .firstOrNull()?.let { annotation ->
                    PlatformUtils.openFileOrUrl(annotation.item)
                }
        }
    )
}

data class MarkdownImage(
    val url: String,
    val alt: String = "",
    val linkUrl: String? = null
)

private sealed class MarkdownBlock {
    data class Header(val level: Int, val text: String) : MarkdownBlock()
    data class Quote(val annotated: AnnotatedString) : MarkdownBlock()
    data class ListItem(val annotated: AnnotatedString) : MarkdownBlock()
    data class Paragraph(val annotated: AnnotatedString) : MarkdownBlock()
    object Divider : MarkdownBlock()
    data class ImageGroup(val images: List<MarkdownImage>) : MarkdownBlock()
}

private fun extractImgAttributes(imgTag: String): Pair<String, String>? {
    val srcMatch = Regex("(?i)src=[\"']([^\"']+)[\"']").find(imgTag) ?: return null
    val src = srcMatch.groupValues[1]
    val altMatch = Regex("(?i)alt=[\"']([^\"']*)[\"']").find(imgTag)
    val alt = altMatch?.groupValues?.get(1) ?: "image"
    return src to alt
}

private fun cleanHtmlTags(input: String): String {
    // 1. Convert linked img tags: <a href="link"><img src="img" alt="alt"></a> -> [![alt](img)](link)
    val aImgRegex = Regex("(?is)<a\\s+[^>]*href=[\"']([^\"']+)[\"'][^>]*>\\s*(<img\\s+[^>]*>)\\s*</a>")
    val step1 = aImgRegex.replace(input) { match ->
        val link = match.groupValues[1]
        val imgTag = match.groupValues[2]
        val pair = extractImgAttributes(imgTag)
        if (pair != null) {
            "[![${pair.second}](${pair.first})]($link)"
        } else ""
    }

    // 2. Convert plain img tags: <img src="img" alt="alt"> -> ![alt](img)
    val imgRegex = Regex("(?is)<img\\s+[^>]*>")
    val step2 = imgRegex.replace(step1) { match ->
        val pair = extractImgAttributes(match.value)
        if (pair != null) {
            "![${pair.second}](${pair.first})"
        } else ""
    }

    // 3. Convert normal a tags: <a href="url">text</a> -> [text](url)
    val aRegex = Regex("(?is)<a\\s+[^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")
    val step3 = aRegex.replace(step2) { match ->
        val url = match.groupValues[1]
        val text = match.groupValues[2].trim()
        if (text.isEmpty()) "" else "[$text]($url)"
    }

    // 4. Line breaks, lists and horizontal rules
    val step4 = step3
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)<hr\\s*/?>"), "\n---\n")
        .replace(Regex("(?i)<li[^>]*>"), "\n- ")
        .replace(Regex("(?i)</li[^>]*>"), "\n")

    // 5. Remove any remaining HTML tags (<details>, <summary>, <center>, <div>, <p>, <span>, etc.)
    val step5 = step4.replace(Regex("(?i)<[^>]+>"), "")

    // 6. Decode common HTML entities
    return step5
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
}

private fun isBadgeOrButton(img: MarkdownImage): Boolean {
    val u = img.url.lowercase()
    val a = img.alt.lowercase()
    if (u.contains("banner") || a.contains("banner")) return false
    if (u.contains("divider") || a.contains("divider")) return false
    if (u.contains("headline") || u.contains("large") || a.contains("about") || a.contains("features") || a.contains("requirements")) return false
    return true
}

private fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    val cleaned = cleanHtmlTags(raw)
    val lines = cleaned.lines()
    val blocks = mutableListOf<MarkdownBlock>()
    var lastWasBadgeGroup = false

    val imgPattern = Regex("""\[!\[(.*?)\]\((.*?)\)\]\((.*?)\)|!\[(.*?)\]\((.*?)\)""")

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) {
            lastWasBadgeGroup = false
            continue
        }

        // Dividers: ---, ***, ___
        if (trimmed == "---" || trimmed == "***" || trimmed == "___" ||
            trimmed.matches(Regex("^-{3,}$")) || trimmed.matches(Regex("^\\*{3,}$"))
        ) {
            blocks.add(MarkdownBlock.Divider)
            lastWasBadgeGroup = false
            continue
        }

        // Image check: does the line consist of image tokens?
        val matches = imgPattern.findAll(trimmed).toList()
        if (matches.isNotEmpty()) {
            val totalMatchedLen = matches.sumOf { it.value.length }
            val nonSpaceLen = trimmed.replace(" ", "").length
            // If line is predominantly images (e.g. banners or badges)
            if (totalMatchedLen >= nonSpaceLen * 0.8) {
                val images = matches.map { match ->
                    val linkedAlt = match.groups[1]?.value
                    val linkedSrc = match.groups[2]?.value
                    val linkedUrl = match.groups[3]?.value

                    val plainAlt = match.groups[4]?.value
                    val plainSrc = match.groups[5]?.value

                    if (linkedSrc != null && linkedUrl != null) {
                        MarkdownImage(url = linkedSrc, alt = linkedAlt ?: "", linkUrl = linkedUrl)
                    } else {
                        MarkdownImage(url = plainSrc ?: "", alt = plainAlt ?: "", linkUrl = null)
                    }
                }.filter { it.url.isNotBlank() }

                if (images.isNotEmpty()) {
                    val allBadges = images.all { isBadgeOrButton(it) }
                    if (allBadges && lastWasBadgeGroup && blocks.isNotEmpty() && blocks.last() is MarkdownBlock.ImageGroup) {
                        val prev = blocks.removeAt(blocks.size - 1) as MarkdownBlock.ImageGroup
                        blocks.add(MarkdownBlock.ImageGroup(prev.images + images))
                        lastWasBadgeGroup = true
                    } else {
                        blocks.add(MarkdownBlock.ImageGroup(images))
                        lastWasBadgeGroup = allBadges
                    }
                    continue
                }
            }
        }

        lastWasBadgeGroup = false

        // Headers
        if (trimmed.startsWith("#### ")) {
            blocks.add(MarkdownBlock.Header(4, trimmed.removePrefix("#### ").trim()))
        } else if (trimmed.startsWith("### ")) {
            blocks.add(MarkdownBlock.Header(3, trimmed.removePrefix("### ").trim()))
        } else if (trimmed.startsWith("## ")) {
            blocks.add(MarkdownBlock.Header(2, trimmed.removePrefix("## ").trim()))
        } else if (trimmed.startsWith("# ")) {
            blocks.add(MarkdownBlock.Header(1, trimmed.removePrefix("# ").trim()))
        } else if (trimmed.startsWith("> ")) {
            val content = trimmed.removePrefix("> ").trim()
            blocks.add(MarkdownBlock.Quote(parseInlineMarkdown(content)))
        } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            val content = trimmed.substring(2).trim()
            blocks.add(MarkdownBlock.ListItem(parseInlineMarkdown(content)))
        } else {
            blocks.add(MarkdownBlock.Paragraph(parseInlineMarkdown(trimmed)))
        }
    }

    return blocks
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        val len = text.length

        while (i < len) {
            // Skip image syntax ![alt](url) to avoid showing ! as text and alt as link
            if (text.startsWith("![", i)) {
                val closeBracket = text.indexOf(']', i + 2)
                if (closeBracket != -1 && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 1)
                    if (closeParen != -1) {
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Check for link [title](url)
            if (text[i] == '[') {
                val closeBracket = text.indexOf(']', i)
                if (closeBracket > i && closeBracket + 1 < len && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 1)
                    if (closeParen > closeBracket + 1) {
                        val title = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen)

                        val start = length
                        append(title)
                        addStyle(
                            style = SpanStyle(
                                color = Color(0xFF55AAFF),
                                textDecoration = TextDecoration.Underline
                            ),
                            start = start,
                            end = length
                        )
                        addStringAnnotation(tag = "URL", annotation = url, start = start, end = length)
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Check for bold **text** or __text__
            if ((text.startsWith("**", i) || text.startsWith("__", i)) && i + 2 < len) {
                val marker = text.substring(i, i + 2)
                val close = text.indexOf(marker, i + 2)
                if (close != -1) {
                    val boldText = text.substring(i + 2, close)
                    val start = length
                    append(boldText)
                    addStyle(
                        style = SpanStyle(fontWeight = FontWeight.Bold, color = Color.White),
                        start = start,
                        end = length
                    )
                    i = close + 2
                    continue
                }
            }

            // Check for italic *text* or _text_
            if ((text[i] == '*' || text[i] == '_') && i + 1 < len) {
                val marker = text[i]
                val close = text.indexOf(marker, i + 1)
                if (close != -1) {
                    val italicText = text.substring(i + 1, close)
                    val start = length
                    append(italicText)
                    addStyle(
                        style = SpanStyle(fontStyle = FontStyle.Italic),
                        start = start,
                        end = length
                    )
                    i = close + 1
                    continue
                }
            }

            append(text[i])
            i++
        }
    }
}

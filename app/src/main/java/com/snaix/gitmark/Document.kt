package com.snaix.gitmark

import java.util.Locale
import org.commonmark.ext.autolink.AutolinkExtension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.ext.task.list.items.TaskListItemsExtension
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

data class Heading(val title: String, val level: Int, val block: Int, val anchor: String)
data class Picture(val source: String, val alt: String, val width: String, val linked: String? = null)

internal fun Element.picture(dark: Boolean): Picture? {
    val img = if (tagName() == "img") this else selectFirst("img") ?: return null
    val source = img.closest("picture")?.select("source[srcset]")?.firstOrNull {
        val condition = it.attr("media").replace(" ", "")
        condition.contains("prefers-color-scheme:${if (dark) "dark" else "light"}", true)
    }
    val url = source?.attr("srcset")?.trim()?.substringBefore(' ') ?: img.attr("src")
    val link = img.closest("a[href]")?.attr("href")
    return Picture(url, img.attr("alt"), img.attr("width"), link)
}

sealed class Block(val plain: String) {
    class Paragraph(
        val element: Element,
        val level: Int = 0,
        val centered: Boolean = false,
        val quoted: Boolean = false,
        val indent: Int = 0,
        val marker: String? = null,
    ) : Block(element.text())
    class Images(val items: List<Picture>, val centered: Boolean) : Block(items.joinToString { it.alt })
    class Code(val text: String, val language: String) : Block(text)
    class Equation(val formula: String) : Block(formula)
    class Table(val rows: List<List<Element>>) : Block(rows.joinToString("\n") { row -> row.joinToString(" ") { it.text() } })
    data object Rule : Block("")
}

data class Document(
    val blocks: List<Block>,
    val headings: List<Heading>,
    val anchors: Map<String, Int>,
) {
    fun matches(query: String): List<Int> = if (query.isBlank()) emptyList() else
        blocks.indices.filter { blocks[it].plain.contains(query.trim(), ignoreCase = true) }

    companion object {
        private val extensions = listOf(
            TablesExtension.create(), StrikethroughExtension.create(),
            TaskListItemsExtension.create(), AutolinkExtension.create(),
        )
        private val parser = Parser.builder().extensions(extensions).build()
        private val renderer = HtmlRenderer.builder().extensions(extensions).build()
        private val fences = Regex("^ {0,3}(```+|~~~+)")

        // GitHub's display-math delimiter is not part of CommonMark. Convert
        // it to a math fence without interpreting examples inside code blocks.
        private fun mathBlocks(markdown: String): String {
            if (!markdown.contains("$$")) return markdown
            val output = StringBuilder()
            var fence: String? = null
            var math: StringBuilder? = null
            markdown.lineSequence().forEach { line ->
                val token = line.trim()
                val delimiter = fences.find(line)?.groupValues?.get(1)
                when {
                    fence != null || delimiter != null -> {
                        if (fence == null) fence = delimiter
                        else if (delimiter != null && token == delimiter && delimiter.startsWith(fence)) fence = null
                        output.appendLine(line)
                    }
                    token == "$$" && math == null -> math = StringBuilder()
                    token == "$$" -> {
                        output.appendLine("```math").append(math).appendLine("```")
                        math = null
                    }
                    math != null -> math.appendLine(line)
                    token.length > 4 && token.startsWith("$$") && token.endsWith("$$") ->
                        output.appendLine("```math").appendLine(token.drop(2).dropLast(2)).appendLine("```")
                    else -> output.appendLine(line)
                }
            }
            if (math != null) output.appendLine("$$").append(math)
            return output.toString()
        }

        fun parse(markdown: String, dark: Boolean): Document {
            val html = renderer.render(parser.parse(mathBlocks(markdown)))
            // The HTML is only an intermediate tree. The reader creates native
            // text, image and table views, and never evaluates page scripts.
            val root = Jsoup.parseBodyFragment(html).body()
            root.select("script,style,noscript,iframe,object,embed,video,audio,template").remove()
            return BlockBuilder(dark).build(root)
        }
    }
}

private class BlockBuilder(private val dark: Boolean) {
    private val blocks = mutableListOf<Block>()
    private val headings = mutableListOf<Heading>()
    private val anchors = mutableMapOf<String, Int>()
    private val used = mutableSetOf<String>()
    private val containers = setOf("p", "div", "article", "section", "center", "header", "footer",
        "main", "details", "summary", "dl", "dd", "dt", "figure", "figcaption")
    private val htmlHeading = Regex("h[1-6]")

    fun build(body: Element): Document {
        walk(body)
        return Document(blocks, headings, anchors)
    }

    private fun headingId(title: String): String {
        val base = title.trim().lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}\\p{M}_\\s-]"), "").replace(Regex("\\s"), "-")
        var key = base
        var number = 0
        while (!used.add(key)) key = "$base-${++number}"
        return key
    }

    private fun walk(parent: Element, center: Boolean = false, quoted: Boolean = false,
                     indent: Int = 0, bullet: String? = null) {
        val centered = when (parent.attr("align").lowercase()) {
            "left", "right" -> false
            "center" -> true
            else -> center || parent.tagName() == "center"
        }
        val level = parent.tagName().takeIf(htmlHeading::matches)?.last()?.digitToInt() ?: 0
        var paragraph = Element("p")
        var marker = bullet
        val images = mutableListOf<Picture>()
        fun flushParagraph() {
            val text = paragraph.text()
            if (text.isNotBlank()) {
                if (level > 0) {
                    val anchor = headingId(text)
                    headings += Heading(text, level, blocks.size, anchor)
                    anchors[anchor] = blocks.size
                }
                blocks += Block.Paragraph(paragraph, level, centered, quoted, indent, marker)
                marker = null
            }
            paragraph = Element("p")
        }
        fun flushImages() {
            if (images.isNotEmpty()) {
                blocks += Block.Images(images.toList(), centered)
                images.clear()
            }
        }
        for (node in parent.childNodes()) {
            if (node is TextNode && node.isBlank && paragraph.childNodeSize() == 0) continue
            val el = node as? Element
            val tag = el?.tagName().orEmpty()
            val image = el != null && (tag == "picture" || tag == "img" ||
                (tag == "a" && el.text().isEmpty() && el.selectFirst("img") != null))
            if (image) {
                flushParagraph()
                el.picture(dark)?.let(images::add)
                continue
            }
            flushImages()
            if (el == null) {
                if (node is TextNode) paragraph.appendChild(node.clone())
                continue
            }
            val anchor = el.id().ifEmpty { el.attr("name") }
            if (anchor.isNotBlank()) anchors.putIfAbsent(anchor.lowercase(Locale.ROOT), blocks.size)
            if (tag in containers || tag in setOf("ul", "ol", "pre", "hr", "blockquote", "table") ||
                htmlHeading.matches(tag)) {
                flushParagraph()
                when (tag) {
                    "ul", "ol" -> {
                        var order = el.attr("start").toIntOrNull() ?: 1
                        for (item in el.children().filter { it.tagName() == "li" }) {
                            val checkbox = item.selectFirst("input[type=checkbox]")?.takeIf { it.closest("li") === item }
                            val symbol = when {
                                checkbox != null -> if (checkbox.hasAttr("checked")) "☑" else "☐"
                                tag == "ol" -> "${order++}."
                                else -> "•"
                            }
                            walk(item, centered, quoted, indent + 1, symbol)
                        }
                    }
                    "table" -> {
                        val rows = el.select("tr").map { row ->
                            row.children().filter { it.tagName() == "td" || it.tagName() == "th" }
                        }.filter(List<*>::isNotEmpty)
                        if (rows.isNotEmpty()) blocks += Block.Table(rows)
                    }
                    "blockquote" -> walk(el, centered, true, indent)
                    "pre" -> {
                        val code = el.selectFirst("code") ?: el
                        val language = code.classNames().firstOrNull { it.startsWith("language-") }
                            ?.removePrefix("language-").orEmpty()
                        val text = code.wholeText().removeSuffix("\n")
                        blocks += if (language == "math") Block.Equation(text) else Block.Code(text, language)
                    }
                    "hr" -> blocks += Block.Rule
                    else -> walk(el, centered, quoted, indent, marker)
                }
                marker = null
            } else if (tag != "input") {
                paragraph.appendChild(el.clone())
            }
        }
        flushParagraph()
        flushImages()
    }
}

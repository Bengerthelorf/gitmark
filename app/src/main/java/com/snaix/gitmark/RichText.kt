package com.snaix.gitmark

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.view.View
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import ru.noties.jlatexmath.JLatexMathDrawable

internal fun Context.equation(formula: String, size: Float): Drawable? {
    if (formula.length !in 1..2048) return null
    return runCatching {
        JLatexMathDrawable.builder(formula).textSize(size).color(ink).build().apply {
            require(intrinsicWidth in 1..16384 && intrinsicHeight in 1..4096)
            setBounds(0, 0, intrinsicWidth, intrinsicHeight)
        }
    }.getOrNull()
}

internal fun Context.highlight(value: CharSequence, query: String): CharSequence {
    if (query.isBlank()) return value
    val output = SpannableStringBuilder(value)
    val text = value.toString()
    var i = text.indexOf(query, ignoreCase = true)
    var count = 0
    while (i >= 0 && count++ < 500) {
        output.setSpan(BackgroundColorSpan(getColor(R.color.highlight)),
            i, i + query.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        i = text.indexOf(query, i + query.length, ignoreCase = true)
    }
    return output
}

internal class RichText(
    private val context: Context,
    private val textSize: Float,
    private val open: (String) -> Unit,
) {
    private val output = SpannableStringBuilder()

    fun render(element: Element, query: String): CharSequence {
        append(element)
        while (output.isNotEmpty() && output.last().isWhitespace()) output.delete(output.length - 1, output.length)
        return context.highlight(output, query)
    }

    private fun mark(start: Int, value: Any) {
        if (output.length > start) output.setSpan(value, start, output.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    private fun append(node: Node) {
        if (node is TextNode) {
            val value = node.wholeText.replace(whitespace, " ")
            val text = if (output.isEmpty() || output.last().isWhitespace()) value.trimStart() else value
            var from = 0
            for (match in inline.findAll(text)) {
                output.append(text.substring(from, match.range.first))
                val start = output.length
                output.append(match.value)
                context.equation(match.groupValues[1], textSize)?.let {
                    mark(start, ImageSpan(it, ImageSpan.ALIGN_BASELINE))
                }
                from = match.range.last + 1
            }
            output.append(text.substring(from))
            return
        }
        if (node !is Element) return
        val start = output.length
        val tag = node.tagName()
        when (tag) {
            "br" -> output.append('\n')
            "img" -> output.append(node.attr("alt"))
            "code", "kbd", "tt" -> {
                output.append('\u00a0').append(node.wholeText()).append('\u00a0')
                mark(start, TypefaceSpan("monospace"))
                mark(start, RelativeSizeSpan(.88f))
                mark(start, BackgroundColorSpan(context.getColor(R.color.inset)))
            }
            else -> node.childNodes().forEach(::append)
        }
        when (tag) {
            "strong", "b" -> mark(start, StyleSpan(Typeface.BOLD))
            "em", "i" -> mark(start, StyleSpan(Typeface.ITALIC))
            "del", "s", "strike" -> mark(start, StrikethroughSpan())
            "u", "ins" -> mark(start, UnderlineSpan())
            "small" -> mark(start, RelativeSizeSpan(.84f))
            "sup" -> { mark(start, SuperscriptSpan()); mark(start, RelativeSizeSpan(.76f)) }
            "sub" -> { mark(start, SubscriptSpan()); mark(start, RelativeSizeSpan(.76f)) }
            "mark" -> mark(start, BackgroundColorSpan(context.getColor(R.color.highlight)))
            "a" -> {
                val url = node.attr("href")
                if (url.isBlank()) return
                val color = context.accent
                mark(start, ForegroundColorSpan(color))
                mark(start, object : ClickableSpan() {
                    override fun onClick(widget: View) = open(url)
                    override fun updateDrawState(ds: TextPaint) {
                        ds.color = color
                        ds.isUnderlineText = false
                    }
                })
            }
        }
    }

    companion object {
        private val whitespace = Regex("[\\t\\n\\r ]+")
        private val inline = Regex("""(?<![\w$])\$(?!\s|\$)([^$\n]{1,512}?)(?<!\s)\$(?![\d$])""")
    }
}

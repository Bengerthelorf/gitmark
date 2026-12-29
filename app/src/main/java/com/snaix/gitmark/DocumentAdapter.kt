package com.snaix.gitmark

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.text.method.LinkMovementMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TableLayout
import android.widget.TableRow
import androidx.core.view.ViewCompat
import androidx.core.view.isNotEmpty
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jsoup.nodes.Element
import kotlin.math.min
import kotlin.math.roundToInt

internal class DocumentAdapter(
    private val host: ReaderActivity,
    private val file: Location?,
    private val blocks: List<Block>,
    private val query: String = "",
) : RecyclerView.Adapter<DocumentAdapter.Holder>() {
    private val bodySize = host.library.fontSize
    private val images = host.library.images
    private val availableWidth get() = (host.body.width.takeIf { it > 0 }
        ?: host.resources.displayMetrics.widthPixels) - host.dp(44)
    private val margin get() = host.dp(22)
    private val accent = host.accent
    private val muted = host.muted
    private val chip = host.getColor(R.color.inset)
    private val divider = host.getColor(R.color.separator)
    private val jobs = mutableSetOf<Job>()

    fun usesCurrentSettings() = bodySize == host.library.fontSize && images == host.library.images

    override fun getItemCount() = blocks.size
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(host.column().apply {
        layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    })

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.render(blocks[position], position)
    override fun onViewRecycled(holder: Holder) = holder.clear()
    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        jobs.toList().forEach { it.cancel() }
        jobs.clear()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    inner class Holder(private val view: LinearLayout) : RecyclerView.ViewHolder(view) {
        private val loads = mutableListOf<Job>()

        fun clear() {
            loads.forEach { it.cancel() }
            loads.clear()
            view.removeAllViews()
        }

        fun render(block: Block, position: Int) {
            clear()
            val heading = block is Block.Paragraph && block.level > 0
            val compact = block is Block.Paragraph && block.indent > 0
            val top = when {
                position == 0 -> 10
                heading && position > 1 -> 18
                compact -> 4
                else -> 7
            }
            view.setPaddingRelative(margin, host.dp(top), margin, host.dp(if (compact) 4 else 7))
            when (block) {
                is Block.Paragraph -> paragraph(block)
                is Block.Code -> code(block)
                is Block.Table -> table(block)
                is Block.Images -> gallery(block)
                is Block.Equation -> equation(block)
                Block.Rule -> view.place(View(host).apply { setBackgroundColor(divider) }, height = host.dp(1))
            }
        }

        private fun rich(element: Element, size: Int) = host.label("", size).apply {
            text = RichText(host, textSize, host::openLink).render(element, query)
            if (element.selectFirst("a[href]") != null) {
                movementMethod = LinkMovementMethod.getInstance()
                linksClickable = true
            } else {
                setTextIsSelectable(true)
            }
            setLineSpacing(0f, 1.24f)
        }

        private fun paragraph(block: Block.Paragraph) = with(host) {
            val size = bodySize + when (block.level) { 1 -> 12; 2 -> 6; 3 -> 3; else -> 0 }
            val line = row().apply { gravity = Gravity.TOP }
            if (block.quoted) {
                line.place(View(host).apply { background = rounded(accent, 2) }, dp(3), MATCH_PARENT, end = 12)
            }
            val indent = (block.indent - 1).coerceIn(0, 4) * 14
            if (block.marker != null) line.place(label(block.marker, bodySize, muted).apply {
                gravity = Gravity.END or Gravity.TOP
            }, start = indent, end = 8)
            val content = rich(block.element, size).apply {
                if (block.level > 0) {
                    typeface = Typeface.DEFAULT_BOLD
                    setLineSpacing(0f, 1.1f)
                    ViewCompat.setAccessibilityHeading(this, true)
                }
                if (block.quoted) setTextColor(muted)
                if (block.centered) gravity = Gravity.CENTER
            }
            line.place(content, 0, weight = 1f, start = if (block.indent > 0 && block.marker == null) indent + 20 else 0)
            view.place(line)
            Unit
        }

        private fun code(block: Block.Code) = with(host) {
            val box = column().apply {
                background = rounded(chip, 16)
                clipToOutline = true
            }
            box.place(row().apply {
                place(label(block.language.ifBlank { getString(R.string.code) }, 13, muted, true).single(),
                    0, weight = 1f, start = 16)
                place(iconAction(Icons.drawable.ic_oui_copy_outline, R.string.copy_code, muted) {
                    copyText(block.text)
                }, touch, touch, end = 4)
            })
            box.place(HorizontalScrollView(host).apply {
                addView(label(highlight(block.text, query), bodySize - 2).apply {
                    typeface = Typeface.MONOSPACE
                    setTextIsSelectable(true)
                    setLineSpacing(0f, 1.18f)
                    setPaddingRelative(dp(16), 0, dp(16), dp(16))
                })
            })
            view.place(box)
            Unit
        }

        private fun equation(block: Block.Equation) = with(host) {
            val drawable = equation(block.formula, label("", bodySize).textSize)
            val element = if (drawable == null) label(block.formula, bodySize).apply { typeface = Typeface.MONOSPACE }
            else ImageView(host).apply {
                setImageDrawable(drawable)
                contentDescription = block.formula
                pad(6, 8)
            }
            view.place(HorizontalScrollView(host).apply {
                isFillViewport = true
                addView(element)
            })
            Unit
        }

        private fun table(block: Block.Table) = with(host) {
            val grid = TableLayout(host)
            grid.setBackgroundColor(divider)
            grid.setPadding(1, 1, 1, 1)
            block.rows.forEachIndexed { index, cells ->
                val row = TableRow(host)
                for (cell in cells) {
                    val artwork = cell.select("img").mapNotNull { it.picture(darkMode) }
                    val box = column().apply {
                        pad(12, 10)
                        setBackgroundColor(if (index % 2 == 0) chip else getColor(R.color.paper))
                    }
                    if (cell.text().isNotBlank() || artwork.isEmpty()) {
                        val node = if (artwork.isEmpty()) cell else cell.clone().apply { select("img").remove() }
                        val text = rich(node, bodySize - 1)
                        text.maxWidth = min(dp(272), availableWidth.coerceAtLeast(dp(120)))
                        if (cell.tagName() == "th") text.typeface = Typeface.DEFAULT_BOLD
                        box.place(text, WRAP_CONTENT)
                    }
                    for (picture in artwork) {
                        val width = dp(picture.width.removeSuffix("px").toIntOrNull()?.coerceIn(24, 210) ?: 152)
                        val tile = box.place(FrameLayout(host), width, top = if (box.isNotEmpty()) 8 else 0)
                        if (images) load(tile, picture, width)
                        else fallback(tile, picture, R.string.image_on_demand) { load(tile, picture, width) }
                    }
                    row.addView(box, TableRow.LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply {
                        setMargins(0, 0, 1, 1)
                    })
                }
                grid.addView(row)
            }
            view.place(HorizontalScrollView(host).apply {
                background = rounded(chip, 12)
                clipToOutline = true
                addView(grid)
            })
            Unit
        }

        private fun gallery(block: Block.Images) = with(host) {
            var line = row()
            var space = availableWidth
            fun finishLine() {
                if (line.isNotEmpty()) {
                    line.gravity = if (block.centered) Gravity.CENTER else Gravity.START or Gravity.CENTER_VERTICAL
                    view.place(line, top = if (view.isNotEmpty()) 6 else 0)
                    line = row()
                    space = availableWidth
                }
            }
            for (picture in block.items) {
                val declared = picture.width.trim().removeSuffix("px")
                val value = declared.removeSuffix("%").toFloatOrNull()?.takeIf { it.isFinite() && it > 0 }
                val width = when {
                    value == null -> availableWidth
                    declared.endsWith('%') -> (availableWidth * value / 100).toInt()
                    else -> dp(value.coerceAtMost(4096f).roundToInt())
                }.coerceIn(1, availableWidth.coerceAtLeast(1))
                if (line.isNotEmpty() && space < width + dp(3)) finishLine()
                val gap = if (line.isNotEmpty()) 3 else 0
                val tile = FrameLayout(host)
                line.place(tile, width, start = gap)
                space -= width + dp(gap)
                if (!images) fallback(tile, picture, R.string.image_on_demand) { load(tile, picture, width) }
                else load(tile, picture, width)
            }
            finishLine()
        }

        private fun load(tile: FrameLayout, picture: Picture, width: Int) {
            val target = file?.resolve(picture.source, image = true)
            if (target == null || !target.isHttps) {
                fallback(tile, picture, R.string.image_failed)
                return
            }
            fun show(bitmap: Bitmap) {
                val pictureView = ImageView(host).apply {
                    adjustViewBounds = true
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = picture.alt.ifEmpty { host.getString(R.string.image_preview) }
                    setImageBitmap(bitmap)
                    action(8) {
                        if (picture.linked != null) host.openLink(picture.linked)
                        else host.startActivity(Intent(host, PictureActivity::class.java)
                            .putExtra("url", target.toString()).putExtra("alt", picture.alt))
                    }
                }
                val height = (width * bitmap.height.toDouble() / bitmap.width).roundToInt()
                    .coerceIn(host.dp(18), host.dp(960))
                tile.removeAllViews()
                tile.addView(pictureView, MATCH_PARENT, height)
            }
            host.app.pictures.cached(target)?.let { show(it); return }
            tile.removeAllViews()
            tile.addView(View(host).apply {
                background = host.rounded(chip, 10)
                contentDescription = host.getString(R.string.image_loading)
            }, MATCH_PARENT, min(width, host.dp(120)))
            val job = host.lifecycleScope.launch {
                try {
                    show(host.app.pictures.load(host.github, target))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    fallback(tile, picture, R.string.image_failed) { load(tile, picture, width) }
                }
            }
            loads.add(job)
            jobs.add(job)
            job.invokeOnCompletion { jobs.remove(job) }
        }

        private fun fallback(tile: FrameLayout, picture: Picture, reason: Int, retry: (() -> Unit)? = null) {
            tile.removeAllViews()
            val description = listOf(host.getString(reason), picture.alt).filter { it.isNotBlank() }.joinToString("\n")
            tile.addView(host.label(description, 13, muted).apply {
                background = host.rounded(chip, 12)
                gravity = Gravity.CENTER
                minimumHeight = host.touch
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                pad(8, 12)
                if (retry != null) action(12, retry)
            }, MATCH_PARENT, WRAP_CONTENT)
        }
    }
}

package com.snaix.gitmark

import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons

internal class FileAdapter(
    private val entries: List<Entry>,
    private val showPath: Boolean = false,
    private val open: (Entry) -> Unit,
) : RecyclerView.Adapter<FileAdapter.Holder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = Holder(parent.context.column().apply {
        layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
    })

    override fun getItemCount() = entries.size
    override fun onBindViewHolder(holder: Holder, position: Int) =
        holder.bind(entries[position], position == 0, position == itemCount - 1)

    inner class Holder(private val container: LinearLayout) : RecyclerView.ViewHolder(container) {
        private val context = container.context
        private val row = container.place(context.row().apply {
            minimumHeight = context.dp(66)
            pad(18, 10)
        })
        private val fileIcon = with(context) { row.place(icon(R.drawable.markdown, null), dp(37), dp(37), end = 14) }
        private val details = row.place(context.column(), 0, weight = 1f)
        private val name = details.place(context.label("").single(middle = true))
        private val path = details.place(context.label("", 13, context.muted).single(middle = true), top = 2)
        private val size = row.place(context.label("", 13, context.muted).single(), start = 10)
        private val chevron = row.place(context.chevron(), context.dp(17), context.dp(17), start = 10)
        private val separator = container.place(View(context).apply {
            setBackgroundColor(context.getColor(R.color.separator))
        }, height = 1, start = 69, end = 20)

        fun bind(entry: Entry, top: Boolean, bottom: Boolean) {
            container.background = context.rounded(context.surface, top = top, bottom = bottom)
            separator.isVisible = !bottom
            name.text = entry.name
            name.typeface = android.graphics.Typeface.create(
                if (entry.readme) "sans-serif-medium" else "sans-serif", android.graphics.Typeface.NORMAL)
            path.isVisible = showPath && '/' in entry.path
            path.text = entry.path.substringBeforeLast('/', "")
            val showSize = entry.markdown && entry.size != null && context.resources.configuration.fontScale <= 1.4f
            size.isVisible = showSize
            size.text = if (showSize) Formatter.formatShortFileSize(context, entry.size) else ""
            chevron.isVisible = !entry.markdown
            chevron.setImageResource(if (entry.folder) Icons.drawable.ic_oui_keyboard_arrow_right else R.drawable.external)
            fileIcon.setImageResource(when {
                entry.folder -> R.drawable.folder
                entry.markdown -> R.drawable.markdown
                else -> Icons.drawable.ic_oui_document_outline
            })
            fileIcon.imageTintList = if (entry.markdown || entry.folder) null
                else android.content.res.ColorStateList.valueOf(context.muted)
            val padding = if (entry.folder || entry.markdown) 0 else 4
            fileIcon.pad(padding, padding)
            container.action(0) { open(entry) }
        }
    }
}

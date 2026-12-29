package com.snaix.gitmark

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.app.SemBottomSheetDialogFragment

class ContentsSheet : SemBottomSheetDialogFragment() {
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val host = requireActivity() as ReaderActivity
        val layout = host.column().apply { pad(16, 18) }
        layout.place(host.label(getString(R.string.toc), 21, bold = true), start = 12, top = 6, bottom = 16)
        val headings = host.headings
        val selected = headings.indexOfLast { it.block <= host.firstVisible }.coerceAtLeast(0)
        val list = host.listView()
        list.setPadding(0, 0, 0, 0)
        val base = headings.minOfOrNull { it.level } ?: 1
        list.adapter = object : RecyclerView.Adapter<HeadingHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = HeadingHolder(host.label("").apply {
                layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
                minimumHeight = host.dp(52)
            })
            override fun getItemCount() = headings.size
            override fun onBindViewHolder(holder: HeadingHolder, position: Int) {
                val heading = headings[position]
                val current = position == selected
                holder.name.apply {
                    text = heading.title
                    isSelected = current
                    ViewCompat.setStateDescription(this, if (current) getString(R.string.current_chapter) else null)
                    setTextColor(if (current) host.accent else host.ink)
                    textSize = if (heading.level <= 2) 17f else 15f
                    val start = 12 + (heading.level - base) * 16
                    setPaddingRelative(host.dp(start), host.dp(10), host.dp(12), host.dp(10))
                    background = if (current) host.rounded(host.getColor(R.color.inset), 16) else null
                    action { host.goTo(heading.block); dismiss() }
                }
            }
        }
        val height = minOf((resources.displayMetrics.heightPixels * .56f).toInt(),
            host.dp(56) * headings.size.coerceAtLeast(1))
        layout.place(list, height = height)
        list.scrollToPosition(selected)
        if (headings.isEmpty()) layout.post { dismissAllowingStateLoss() }
        return layout
    }

    private class HeadingHolder(val name: TextView) : RecyclerView.ViewHolder(name)
}

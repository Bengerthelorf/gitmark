package com.snaix.gitmark

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons

internal fun Context.readingProgress(value: Int) =
    ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        isIndeterminate = false
        max = 100
        progress = value
        progressTintList = ColorStateList.valueOf(accent)
        progressBackgroundTintList = ColorStateList.valueOf(getColor(R.color.separator))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        background = rounded(getColor(R.color.separator), 4)
        clipToOutline = true
    }

class LibraryActivity : PageActivity() {
    private val bookmarks by lazy { intent.getBooleanExtra("bookmarks", true) }
    private val list by lazy { listView() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle(getString(if (bookmarks) R.string.bookmarks else R.string.history))
        if (bookmarks) actions(Command(R.string.history, Icons.drawable.ic_oui_recent_outline) {
            openLibrary(false)
        })
        body.display(list)
    }

    override fun onResume() {
        super.onResume()
        val items = if (bookmarks) library.bookmarks else library.history
        if (items.isEmpty()) {
            body.display(
                if (bookmarks) notice(R.string.no_bookmarks, getString(R.string.bookmark_tip), R.string.start_reading,
                    Icons.drawable.ic_oui_bookmark_outline) { read() }
                else notice(R.string.no_history, button = R.string.start_reading,
                    artwork = Icons.drawable.ic_oui_recent_outline) { read() },
            )
            return
        }
        if (list.parent == null) body.display(list)
        val position = list.layoutManager?.onSaveInstanceState()
        list.adapter = ReadingAdapter(items)
        if (position != null) list.layoutManager?.onRestoreInstanceState(position)
    }

    private inner class ReadingAdapter(private val readings: List<Reading>) : RecyclerView.Adapter<ReadingHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ReadingHolder(column().apply {
            layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        })
        override fun getItemCount() = readings.size
        override fun onBindViewHolder(holder: ReadingHolder, position: Int) = holder.bind(readings[position])
    }

    private inner class ReadingHolder(private val item: LinearLayout) : RecyclerView.ViewHolder(item) {
        private val tile = item.place(group(), bottom = 10)
        private val head = tile.place(row(), start = 18, end = 8, top = 14)
        private val details = head.place(column(), 0, weight = 1f, end = 6)
        private val name = details.place(label("", 17, bold = true).single(true))
        private val path = details.place(label("", 14, muted).single(true), top = 3)
        private val star = head.place(iconAction(Icons.drawable.ic_oui_bookmark_outline, R.string.add_bookmark,
            accent) {}, touch, touch)
        private val info = tile.place(row(), start = 18, end = 18, top = 10, bottom = 14)
        private val branch = info.place(label("", 13, muted).single(), 0, weight = 1f, end = 12)
        private val progress = info.place(readingProgress(0), dp(72), dp(5), end = 12)
        private val percent = info.place(label("", 13, accent, true).apply { gravity = Gravity.END })

        fun bind(reading: Reading) {
            val file = reading.file
            name.text = file.name
            path.text = if (file.parent.isEmpty()) file.repo else "${file.repo}/${file.parent}"
            branch.text = file.ref
            progress.progress = reading.position.percent
            percent.text = getString(R.string.percent, reading.position.percent)
            tile.action(24) { read(file) }
            fun update(saved: Boolean) {
                star.setImageResource(if (saved) Icons.drawable.ic_oui_bookmark else Icons.drawable.ic_oui_bookmark_outline)
                star.contentDescription = getString(if (saved) R.string.remove_bookmark else R.string.add_bookmark)
                star.tooltipText = star.contentDescription
            }
            update(library.bookmarked(file))
            star.setOnClickListener {
                val saved = library.toggleBookmark(file)
                toast(if (saved) R.string.bookmarked else R.string.unbookmarked)
                if (bookmarks && !saved) refreshAfterRemoval() else update(saved)
            }
        }
    }

    private fun refreshAfterRemoval() {
        if (library.bookmarks.isEmpty()) {
            body.display(notice(R.string.no_bookmarks, getString(R.string.bookmark_tip), R.string.start_reading,
                Icons.drawable.ic_oui_bookmark_outline) { read() })
        } else {
            val state = list.layoutManager?.onSaveInstanceState()
            list.adapter = ReadingAdapter(library.bookmarks)
            list.layoutManager?.onRestoreInstanceState(state)
        }
    }
}

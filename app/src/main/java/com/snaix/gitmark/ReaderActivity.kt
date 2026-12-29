package com.snaix.gitmark

import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.isEmpty
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons
import dev.oneuiproject.oneui.layout.ToolbarLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale
import kotlin.math.roundToInt

internal class ReadingState : ViewModel() {
    var raw: String? = null
    var rendered: Document? = null
    var dark: Boolean? = null
    var position: Progress? = null
    var source = false
}

class ReaderActivity : PageActivity() {
    private val file by lazy { intent.location() }
    private val state by viewModels<ReadingState>()
    private val list by lazy {
        RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(context)
            itemAnimator = null
            setPadding(0, 0, 0, dp(38))
            clipToPadding = false
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) = showPercent()
                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) savePosition()
                }
            })
        }
    }
    private val manager get() = list.layoutManager as LinearLayoutManager
    private lateinit var content: FrameLayout
    private lateinit var footer: View
    private lateinit var percent: TextView
    private lateinit var find: LinearLayout
    private lateinit var field: AppCompatEditText
    private lateinit var count: TextView
    private lateinit var previous: View
    private lateinit var next: View
    private var filter: Job? = null
    private var query = ""
    private var results: List<Int> = emptyList()
    private var match = 0
    private var anchor = ""
    private val documentTitle get() = file?.name ?: getString(
        if (resources.configuration.let { it.screenWidthDp / it.fontScale < 310 }) R.string.guide_short
        else R.string.guide_title,
    )
    internal val headings get() = state.rendered?.headings.orEmpty()
    internal val firstVisible get() = manager.findFirstVisibleItemPosition().coerceAtLeast(0)
    private val closeMode by lazy {
        onBackPressedDispatcher.addCallback(this, false) {
            if (find.isVisible) closeSearch() else if (state.source) toggleSource()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val paper = getColor(R.color.paper)
        bar.isExpandable = false
        bar.mainRoundedCorners = ToolbarLayout.MainRoundedCorners.NONE
        bar.setBackgroundColor(paper)
        bar.appBarLayout.setBackgroundColor(paper)
        bar.toolbar.setBackgroundColor(paper)
        bar.setTitle(documentTitle)
        file?.let { bar.setSubtitle(getString(R.string.branch_info, it.repo.substringAfter('/'), it.ref)) }
        val page = column().apply { setBackgroundColor(paper) }
        find = page.place(searchRow())
        content = page.place(FrameLayout(this), height = 0, weight = 1f)
        footer = page.place(footer())
        footer.isVisible = false
        body.display(page)
        if (savedInstanceState != null && savedInstanceState.containsKey("block")) {
            state.position = Progress(savedInstanceState.getInt("block"), savedInstanceState.getInt("offset"),
                savedInstanceState.getInt("percent"))
            state.source = savedInstanceState.getBoolean("source")
        }
        anchor = if (savedInstanceState != null) savedInstanceState.getString("anchor").orEmpty()
            else intent.getStringExtra("anchor").orEmpty()
        load()
    }

    override fun onResume() {
        super.onResume()
        // A linked document can change the shared reading preferences.
        if ((list.adapter as? DocumentAdapter)?.usesCurrentSettings() == false) applyReadingStyle()
    }

    private fun load() {
        content.display(loading())
        val dark = darkMode
        lifecycleScope.launch {
            try {
                val raw = state.raw ?: (file?.let { github.markdown(it) } ?: resources
                    .openRawResource(R.raw.guide).bufferedReader().use { it.readText() })
                state.raw = raw
                val doc = state.rendered?.takeIf { state.dark == dark }
                    ?: withContext(Dispatchers.Default) { Document.parse(raw, dark) }
                state.rendered = doc
                state.dark = dark
                content.display(list)
                showMenu()
                if (doc.blocks.isEmpty()) {
                    content.display(notice(R.string.empty_document, button = R.string.go_back) { finish() })
                    return@launch
                }
                val start = state.position ?: file?.let(library::position) ?: Progress()
                state.position = start
                render(start)
                if (anchor.isNotEmpty()) {
                    jumpToAnchor(anchor)
                    anchor = ""
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                content.display(retryNotice(error, ::load))
            }
        }
    }

    private fun showMenu() {
        val document = file
        val commands = mutableListOf<Command>()
        if (document != null) {
            val saved = library.bookmarked(document)
            commands += Command(
                if (saved) R.string.remove_bookmark else R.string.add_bookmark,
                if (saved) Icons.drawable.ic_oui_bookmark else Icons.drawable.ic_oui_bookmark_outline,
            ) {
                savePosition()
                toast(if (library.toggleBookmark(document)) R.string.bookmarked else R.string.unbookmarked)
                showMenu()
            }
        }
        if (!state.source) {
            commands += Command(R.string.find_in_page, if (document == null) Icons.drawable.ic_oui_search else 0) {
                find.isVisible = true
                closeMode.isEnabled = true
                keyboard(field)
            }
        }
        commands += Command(R.string.read_from_start) { goTo(0) }
        commands += Command(if (state.source) R.string.read_mode else R.string.source) { toggleSource() }
        if (document != null) {
            commands += Command(R.string.show_folder) {
                browse(GitLink(document.repo, Destination.FOLDER,
                    listOf(document.ref, document.parent).filter(String::isNotEmpty).flatMap { it.split('/') }))
            }
            commands += Command(R.string.copy_link) { copyText(document.web().toString()) }
            commands += Command(R.string.share) { share(document.web()) }
            commands += Command(R.string.open_git_hub) { visit(document.web()) }
        }
        actions(*commands.toTypedArray())
    }

    private fun footer() = column().apply {
        place(View(context).apply { setBackgroundColor(getColor(R.color.separator)) }, height = 1)
        val controls = FrameLayout(context)
        val contents = row().apply {
            minimumHeight = touch
            pad(16, 6)
            val short = resources.configuration.let { it.screenWidthDp / it.fontScale < 310 }
            place(icon(Icons.drawable.ic_oui_list, ink), dp(22), dp(22), end = if (short) 0 else 8)
            place(label(getString(R.string.toc), 16, bold = true).single().apply {
                maxWidth = (resources.displayMetrics.widthPixels * .26f).roundToInt()
                isVisible = !short
            })
            contentDescription = getString(R.string.toc)
            tooltipText = contentDescription
            action(26) {
                if (headings.isEmpty()) toast(R.string.no_headings)
                else ContentsSheet().show(supportFragmentManager, "contents")
            }
        }
        controls.addView(contents, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        percent = label(getString(R.string.percent, 0), 13, muted).apply {
            gravity = Gravity.CENTER
            minimumWidth = touch
            minimumHeight = touch
            tooltipText = getString(R.string.back_to_top)
            action(24) { goTo(0) }
        }
        controls.addView(percent, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        val options = label("Aa", 22).apply {
            gravity = Gravity.CENTER
            minimumHeight = touch
            minimumWidth = touch
            pad(16, 4)
            contentDescription = getString(R.string.reader_settings)
            tooltipText = contentDescription
            action(24) { ReadingOptionsSheet.show(this@ReaderActivity) }
        }
        controls.addView(options, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        place(controls, start = 6, end = 6, top = 4, bottom = 4)
    }

    private fun render(position: Progress) {
        val doc = state.rendered ?: return
        val name = documentTitle
        val blocks = if (state.source) {
            bar.setTitle(getString(R.string.source_title, name))
            state.raw.orEmpty().lineSequence().chunked(100).map {
                Block.Code(it.joinToString("\n"), "Markdown")
            }.toList()
        } else {
            bar.setTitle(name)
            doc.blocks
        }
        footer.isVisible = !state.source && !find.isVisible
        closeMode.isEnabled = state.source || find.isVisible
        list.adapter = DocumentAdapter(this, file, blocks, query)
        val start = if (state.source) Progress() else position
        manager.scrollToPositionWithOffset(start.block.coerceIn(0, (blocks.size - 1).coerceAtLeast(0)), start.offset)
        list.post { showPercent() }
    }

    private fun toggleSource() {
        if (find.isVisible) closeSearch()
        savePosition()
        state.source = !state.source
        render(state.position ?: Progress())
        showMenu()
    }

    internal fun applyReadingStyle() {
        savePosition()
        render(state.position ?: Progress())
    }

    private fun searchRow() = row().apply {
        isVisible = false
        pad(6, 4)
        field = place(input(R.string.search_hint).apply {
            pad(12)
            background = rounded(getColor(R.color.inset), 24)
        }, 0, weight = 1f, start = 6)
        count = place(label("", 13, muted).single(), start = 8)
        previous = place(iconAction(Icons.drawable.ic_oui_keyboard_arrow_up, R.string.prev_match) { step(-1) }, touch, touch)
        next = place(iconAction(Icons.drawable.ic_oui_keyboard_arrow_down, R.string.next_match) { step(1) }, touch, touch)
        place(iconAction(Icons.drawable.ic_oui_close, R.string.close) { closeSearch() }, touch, touch)
        field.doAfterTextChanged { search(it.toString().trim()) }
        field.setOnEditorActionListener { _, _, _ -> keyboard(); step(1); true }
    }

    private fun search(term: String) {
        filter?.cancel()
        val doc = state.rendered ?: return
        filter = lifecycleScope.launch {
            if (term.isNotEmpty()) delay(120)
            results = withContext(Dispatchers.Default) { doc.matches(term) }
            match = 0
            val previousPosition = currentPosition()
            query = term
            render(previousPosition)
            step(0)
        }
    }

    private fun step(by: Int) {
        previous.isEnabled = results.isNotEmpty()
        next.isEnabled = results.isNotEmpty()
        if (query.isEmpty()) {
            count.text = ""
            return
        }
        if (results.isNotEmpty()) {
            match = (match + by + results.size) % results.size
            goTo(results[match])
        }
        count.text = getString(R.string.match_count, if (results.isEmpty()) 0 else match + 1, results.size)
    }

    private fun closeSearch() {
        val at = currentPosition()
        keyboard()
        find.isVisible = false
        field.text?.clear()
        filter?.cancel()
        query = ""
        results = emptyList()
        count.text = ""
        render(at)
    }

    internal fun goTo(block: Int) {
        list.stopScroll()
        manager.scrollToPositionWithOffset(block, 0)
        list.post { showPercent() }
    }

    private fun jumpToAnchor(value: String) {
        val key = value.lowercase(Locale.ROOT)
        val block = state.rendered?.anchors?.get(key)
        when {
            block != null -> goTo(block)
            key.isEmpty() || key == "top" -> goTo(0)
            else -> toast(R.string.anchor_not_found)
        }
    }

    internal fun openLink(href: String) {
        if (href.startsWith('#')) {
            jumpToAnchor(Uri.decode(href.drop(1)))
            return
        }
        val url = file?.resolve(href) ?: href.toHttpUrlOrNull()
        if (url == null || url.username.isNotEmpty() || url.password.isNotEmpty()) {
            toast(R.string.no_browser)
            return
        }
        val link = GitLink.parse(url.toString())
        val current = file
        if (link == null) {
            visit(url)
        } else if (current != null && link.destination == Destination.DOCUMENT &&
            link.repo.equals(current.repo, true) && link.value.startsWith("${current.ref}/")) {
            val target = link.location(current.ref, listOf(current.ref))
            if (target == current) jumpToAnchor(link.anchor) else read(target, link.anchor)
        } else browse(link)
    }

    private fun percentage(): Int {
        if (!list.canScrollVertically(-1)) return 0
        if (!list.canScrollVertically(1)) return 100
        val first = manager.findFirstVisibleItemPosition()
        val child = manager.findViewByPosition(first) ?: return 0
        val part = (-child.top.toFloat() / child.height.coerceAtLeast(1)).coerceIn(0f, 1f)
        return (100 * (first + part) / manager.itemCount.coerceAtLeast(1)).roundToInt().coerceIn(0, 99)
    }

    private fun showPercent() {
        if (state.source) return
        val value = percentage()
        percent.text = getString(R.string.percent, value)
        percent.contentDescription = getString(R.string.read_percent, value) + ", " + getString(R.string.back_to_top)
    }

    private fun currentPosition(): Progress {
        if (list.isEmpty() || state.source) return state.position ?: Progress()
        val first = firstVisible
        val offset = manager.findViewByPosition(first)?.top ?: 0
        return Progress(first, offset, percentage())
    }

    private fun savePosition() {
        if (state.source || list.isEmpty() || list.isComputingLayout) return
        val position = currentPosition()
        state.position = position
        file?.let { library.update(it, position) }
    }

    override fun onPause() {
        savePosition()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("anchor", anchor)
        if (state.rendered == null) return
        val position = currentPosition()
        state.position = position
        outState.putInt("block", position.block)
        outState.putInt("offset", position.offset)
        outState.putInt("percent", position.percent)
        outState.putBoolean("source", state.source)
    }
}

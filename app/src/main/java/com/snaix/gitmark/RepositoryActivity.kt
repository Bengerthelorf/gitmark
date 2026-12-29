package com.snaix.gitmark

import android.content.Intent
import android.os.Bundle
import android.os.Parcelable
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class BrowserState : ViewModel() {
    var repo: Repository? = null
    var current: Location? = null
    var expanded = true
    val positions = mutableMapOf<Location, Parcelable>()
    val pages = object : LinkedHashMap<Location, List<Entry>>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Location, List<Entry>>): Boolean {
            if (size <= 30) return false
            positions.remove(eldest.key)
            return true
        }
    }
}

class RepositoryActivity : PageActivity() {
    private val state by viewModels<BrowserState>()
    private lateinit var header: LinearLayout
    private lateinit var busy: ProgressBar
    private lateinit var content: FrameLayout
    private var request: Job? = null
    private var pending: Location? = null
    private val link by lazy {
        GitLink(intent.getStringExtra("repo").orEmpty(),
            Destination.valueOf(intent.getStringExtra("destination") ?: Destination.REPOSITORY.name),
            intent.getStringArrayExtra("tail").orEmpty().toList(),
            intent.getStringExtra("anchor").orEmpty())
    }
    private val up by lazy {
        onBackPressedDispatcher.addCallback(this, false) {
            val folder = state.current ?: return@addCallback
            if (pending != null && pending != folder) {
                request?.cancel()
                pending = null
                busy.visibility = View.INVISIBLE
                isEnabled = folder.path.isNotEmpty()
            } else if (folder.path.isNotEmpty()) {
                load(folder.copy(path = folder.parent))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        titleFor(link.repo)
        val layout = column()
        header = layout.place(column())
        busy = layout.place(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            isVisible = false
        }, height = dp(3), start = 16, end = 16)
        content = layout.place(FrameLayout(this), height = 0, weight = 1f)
        body.display(layout)
        if (savedInstanceState != null && state.current == null && savedInstanceState.containsKey("path")) {
            val name = savedInstanceState.getString("full_name")!!
            state.repo = Repository(name, savedInstanceState.getString("default")!!, savedInstanceState.getLong("owner"))
            state.current = Location(name, savedInstanceState.getString("ref")!!, savedInstanceState.getString("path")!!)
            state.expanded = savedInstanceState.getBoolean("expanded", true)
            @Suppress("DEPRECATION")
            savedInstanceState.getParcelable<Parcelable>("scroll")?.let { state.positions[state.current!!] = it }
        }
        bar.setExpanded(expandTitle && state.expanded, false)
        val current = state.current
        if (current != null) {
            titleFor(current.repo)
            load(current)
        } else resolve()
    }

    private fun titleFor(repo: String) {
        bar.setTitle(repo.substringAfter('/'))
        bar.setSubtitle(repo.substringBefore('/'))
    }

    private fun resolve() {
        content.display(loading())
        request = lifecycleScope.launch {
            try {
                val (repo, target) = github.open(link, library::branch)
                state.repo = repo
                titleFor(repo.name)
                if (link.destination == Destination.DOCUMENT) {
                    library.remember(repo)
                    read(target, link.anchor)
                    finish()
                } else {
                    load(target, fallback = link.destination == Destination.REPOSITORY && target.ref != repo.defaultBranch)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                content.display(retryNotice(error, ::resolve))
            }
        }
    }

    internal fun switchBranch(ref: String) {
        val folder = state.current ?: return
        if (folder.ref != ref) load(folder.copy(ref = ref, path = ""))
    }

    private fun saveScroll() {
        val key = state.current ?: return
        val list = content.getChildAt(0) as? RecyclerView ?: return
        list.layoutManager?.onSaveInstanceState()?.let { state.positions[key] = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        saveScroll()
        val folder = state.current ?: return
        val repo = state.repo ?: return
        state.expanded = bar.isExpanded
        outState.putBoolean("expanded", state.expanded)
        outState.putString("full_name", repo.name)
        outState.putString("default", repo.defaultBranch)
        outState.putLong("owner", repo.ownerId)
        outState.putString("ref", folder.ref)
        outState.putString("path", folder.path)
        outState.putParcelable("scroll", state.positions[folder])
    }

    private fun load(folder: Location, refresh: Boolean = false, fallback: Boolean = false) {
        request?.cancel()
        val old = state.current
        val cached = state.pages[folder]
        val keepVisible = old != null && state.pages.containsKey(old)
        pending = folder
        up.isEnabled = keepVisible && (old != folder || old.path.isNotBlank())
        if (!refresh && cached != null) {
            present(folder, cached)
            return
        }
        if (keepVisible) busy.visibility = View.VISIBLE else content.display(loading())
        request = lifecycleScope.launch {
            try {
                val entries = github.contents(folder)
                state.pages[folder] = entries
                present(folder, entries)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                pending = null
                busy.visibility = View.INVISIBLE
                up.isEnabled = keepVisible && old.path.isNotBlank()
                if (fallback && (error as? GitHubException)?.problem == Problem.MISSING) {
                    load(folder.copy(ref = state.repo!!.defaultBranch))
                } else if (!keepVisible) {
                    content.display(retryNotice(error) { load(folder, true, fallback) })
                } else {
                    androidx.appcompat.app.AlertDialog.Builder(this@RepositoryActivity)
                        .apply { if (folder.ref != old.ref) setTitle(R.string.branch_failure) }
                        .setMessage(error.description())
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.retry) { _, _ -> load(folder, true) }
                        .show()
                }
            }
        }
    }

    private fun present(folder: Location, entries: List<Entry>) {
        saveScroll()
        val repo = state.repo ?: return
        pending = null
        state.current = folder
        busy.visibility = View.INVISIBLE
        up.isEnabled = folder.path.isNotEmpty()
        library.remember(repo)
        library.rememberBranch(repo.name, folder.ref)
        actions(
            Command(R.string.find_documents, Icons.drawable.ic_oui_search) {
                startActivity(Intent(this, SearchActivity::class.java).putLocation(folder))
            },
            Command(R.string.refresh) { load(folder, refresh = true) },
            Command(R.string.copy_link) { copyText(folder.web(true).toString()) },
            Command(R.string.share) { share(folder.web(true)) },
            Command(R.string.open_git_hub) { visit(folder.web(true)) },
        )
        header.removeAllViews()
        header.place(branchRow(repo, folder, entries.size))
        if (folder.path.isNotEmpty()) header.place(breadcrumbs(folder))
        if (entries.size >= 1000) {
            header.place(label(getString(R.string.label_limited), 14, muted), start = 24, end = 24, bottom = 8)
        }
        if (entries.isEmpty()) {
            content.display(notice(R.string.empty_folder, button = R.string.go_back,
                artwork = Icons.drawable.ic_oui_folder_open) { onBackPressedDispatcher.onBackPressed() })
            return
        }
        val list = listView()
        list.adapter = FileAdapter(entries) { file ->
            val target = folder.copy(path = file.path)
            when {
                file.folder -> load(target)
                file.markdown -> read(target)
                else -> visit(target.web())
            }
        }
        state.positions[folder]?.let { list.layoutManager?.onRestoreInstanceState(it) }
        content.display(list)
        // Keep the repository in the back stack. Never reopen the README on
        // rotation or after navigating back from a folder.
        val section = intent.getStringExtra("anchor").orEmpty()
        if (section.isNotBlank()) {
            intent.removeExtra("anchor")
            entries.firstOrNull { it.readme }?.let { file ->
                val anchor = if (section.lowercase() in setOf("readme", "readme-ov-file")) "top" else section
                read(folder.copy(path = file.path), anchor)
            }
        }
    }

    private fun branchRow(repo: Repository, folder: Location, count: Int) = row().apply {
        pad(16)
        val branch = row().apply {
            minimumHeight = touch
            pad(10, 4)
            contentDescription = getString(R.string.select_branch, folder.ref)
            place(icon(R.drawable.git_branch, accent), dp(21), dp(21), end = 6)
            place(label(folder.ref, 16, accent, true).single(true).apply {
                maxWidth = (resources.displayMetrics.widthPixels * .43f).toInt()
            })
            place(icon(Icons.drawable.ic_oui_keyboard_arrow_down, accent), dp(16), dp(16), start = 6)
            action(24) { BranchSheet.open(this@RepositoryActivity, repo, folder.ref) }
        }
        place(branch)
        place(View(context), 0, 0, weight = 1f)
        place(label(resources.getQuantityString(R.plurals.file_count, count, count), 14, muted).single(), end = 10)
    }

    private fun breadcrumbs(folder: Location): View {
        val crumbs = row()
        var current = ""
        for (part in folder.path.split('/')) {
            current = if (current.isEmpty()) part else "$current/$part"
            val path = current
            crumbs.place(icon(Icons.drawable.ic_oui_keyboard_arrow_right, muted), dp(16), dp(16))
            val label = label(part, 15, if (path == folder.path) accent else ink, path == folder.path).apply {
                minimumWidth = touch
                minimumHeight = touch
                pad(10)
                gravity = android.view.Gravity.CENTER
            }
            if (path != folder.path) label.action(24) { load(folder.copy(path = path)) }
            crumbs.place(label)
        }
        val frame = FrameLayout(this)
        frame.addView(View(this).apply { background = rounded(surface, 18) },
            FrameLayout.LayoutParams(MATCH_PARENT, dp(36), android.view.Gravity.CENTER_VERTICAL))
        val line = row()
        line.place(iconAction(Icons.drawable.ic_oui_home, R.string.root) { load(folder.copy(path = "")) },
            touch, touch)
        line.place(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(crumbs)
            post { fullScroll(View.FOCUS_RIGHT) }
        }, 0, weight = 1f, end = 8)
        frame.addView(line)
        return row().apply { place(frame, 0, weight = 1f, start = 16, end = 16) }
    }
}

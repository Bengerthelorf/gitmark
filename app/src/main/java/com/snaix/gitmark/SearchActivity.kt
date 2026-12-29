package com.snaix.gitmark

import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import dev.oneuiproject.oneui.R as Icons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class IndexState : ViewModel() {
    var index: FileIndex? = null
}

class SearchActivity : PageActivity() {
    private val state by viewModels<IndexState>()
    private val field by lazy { input(R.string.filter_documents) }
    private lateinit var result: FrameLayout
    private lateinit var partial: View
    private var search: Job? = null
    private val folder by lazy { requireNotNull(intent.location()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.isExpandable = false
        bar.setTitle(getString(R.string.find_documents))
        bar.setSubtitle(getString(R.string.branch_info, folder.repo, folder.ref))
        val page = column()
        val input = page.place(row().apply {
            background = rounded(surface, 30)
            pad(6, 2)
        }, start = 16, end = 16, top = 10, bottom = 10)
        input.place(icon(Icons.drawable.ic_oui_search, muted), dp(23), dp(23), start = 12, end = 10)
        input.place(field, 0, weight = 1f)
        val clear = input.place(iconAction(Icons.drawable.ic_oui_close, R.string.clear_query) {
            field.text?.clear()
            keyboard(field)
        }, touch, touch)
        clear.isVisible = false
        partial = page.place(label(getString(R.string.partial_index), 14, muted), start = 26, end = 26, bottom = 8)
        partial.isVisible = false
        result = page.place(FrameLayout(this), height = 0, weight = 1f)
        body.display(page)
        field.doAfterTextChanged {
            clear.isVisible = !it.isNullOrEmpty()
            applyFilter()
        }
        field.setOnEditorActionListener { _, _, _ -> keyboard(); true }
        field.setText(savedInstanceState?.getString("query"))
        field.setSelection(field.length())
        if (state.index == null) load()
        keyboard(field)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", field.text.toString())
    }

    private fun load() {
        result.display(loading())
        lifecycleScope.launch {
            try {
                state.index = github.documents(folder)
                applyFilter()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                result.display(retryNotice(error, ::load))
            }
        }
    }

    private fun applyFilter() {
        val index = state.index ?: return
        partial.isVisible = index.truncated
        val query = field.text.toString().trim()
        search?.cancel()
        search = lifecycleScope.launch {
            val matches = if (query.isEmpty()) index.entries else {
                delay(100)
                withContext(Dispatchers.Default) {
                    index.entries.filter { it.path.contains(query, ignoreCase = true) }
                }
            }
            when {
                index.entries.isEmpty() -> result.display(notice(R.string.no_documents,
                    button = R.string.go_back, artwork = Icons.drawable.ic_oui_document_outline) { finish() })
                matches.isEmpty() -> result.display(notice(R.string.no_matches, button = R.string.clear_query) {
                    field.text?.clear()
                    keyboard(field)
                })
                else -> result.display(listView().apply {
                    adapter = FileAdapter(matches, showPath = true) {
                        keyboard()
                        read(folder.copy(path = it.path))
                    }
                })
            }
        }
    }
}

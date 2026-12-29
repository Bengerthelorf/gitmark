package com.snaix.gitmark

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import dev.oneuiproject.oneui.R as Icons
import dev.oneuiproject.oneui.app.SemBottomSheetDialogFragment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class BranchSheet : SemBottomSheetDialogFragment() {
    private val names = linkedSetOf<String>()
    private val selected get() = requireArguments().getString("selected")!!
    private val default get() = requireArguments().getString("default")!!
    private lateinit var content: FrameLayout
    private lateinit var field: EditText
    private lateinit var next: View
    private var page = 1
    private var more = false
    private var filter = ""

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val context = requireContext()
        val layout = context.column().apply { pad(16, 16) }
        layout.place(context.label(getString(R.string.switch_branch), 21, bold = true),
            start = 12, top = 8, bottom = 16)
        field = layout.place(context.input(R.string.filter_branches).apply {
            pad(16, 6)
            background = context.rounded(context.getColor(R.color.inset))
            isVisible = false
        }, bottom = 10)
        content = layout.place(FrameLayout(context), height = context.dp(108))
        next = layout.place(context.textAction(R.string.load_more) { load() })
        next.isVisible = false
        field.doAfterTextChanged {
            filter = it.toString().trim()
            display()
        }
        field.setText(savedInstanceState?.getString("query"))
        return layout
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (names.isEmpty()) load() else display()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("query", filter)
    }

    private fun load() {
        val host = requireActivity() as RepositoryActivity
        next.isEnabled = false
        if (names.isEmpty()) content.display(host.loading())
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val result = host.github.branches(requireArguments().getString("repo")!!, page)
                names.addAll(result)
                more = result.size == 100
                page++
                next.isEnabled = true
                display()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                next.isEnabled = true
                if (names.isEmpty()) content.display(host.notice(error.description(),
                    button = R.string.retry, click = ::load))
                else host.toast(error.description())
            }
        }
    }

    private fun display() {
        if (names.isEmpty() && page == 1) return
        val items = names.filter { it.contains(filter, ignoreCase = true) }.sortedBy {
            when (it) { selected -> 0; default -> 1; else -> 2 }
        }
        val context = requireContext()
        next.isVisible = more
        // Keep the search field and the sheet still while filtering a long list.
        val searchable = more || names.size > 5 || filter.isNotEmpty()
        field.isVisible = searchable
        content.layoutParams = content.layoutParams.apply {
            height = if (searchable) (resources.displayMetrics.heightPixels * .36).toInt() else WRAP_CONTENT
        }
        if (items.isEmpty()) content.display(context.notice(R.string.no_branches))
        else content.display(context.listView().apply {
            setPadding(0, 0, 0, 0)
            adapter = BranchAdapter(items)
        })
    }

    private inner class BranchAdapter(private val items: List<String>) : RecyclerView.Adapter<BranchHolder>() {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            BranchHolder(parent.context.row().apply { layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT) })
        override fun getItemCount() = items.size
        override fun onBindViewHolder(holder: BranchHolder, position: Int) = holder.bind(items[position])
    }

    private inner class BranchHolder(private val tile: LinearLayout) : RecyclerView.ViewHolder(tile) {
        private val context = tile.context
        private val name = tile.place(context.label(""), 0, weight = 1f)
        private val label = tile.place(context.label(getString(R.string.default_branch), 14, context.muted), start = 8)
        private val check = tile.place(context.icon(Icons.drawable.ic_oui_text_check_on, context.accent),
            context.dp(20), context.dp(20), start = 10)

        fun bind(ref: String) {
            tile.minimumHeight = context.dp(56)
            tile.pad(12, 8)
            name.text = ref
            name.setTextColor(if (ref == selected) context.accent else context.ink)
            label.isVisible = ref == default
            check.isVisible = ref == selected
            tile.isSelected = ref == selected
            tile.action {
                (requireActivity() as RepositoryActivity).switchBranch(ref)
                dismiss()
            }
        }
    }

    companion object {
        fun open(host: RepositoryActivity, repo: Repository, current: String) {
            val dialog = BranchSheet().apply {
                arguments = bundleOf("repo" to repo.name, "selected" to current, "default" to repo.defaultBranch)
            }
            dialog.show(host.supportFragmentManager, "branches")
        }
    }
}

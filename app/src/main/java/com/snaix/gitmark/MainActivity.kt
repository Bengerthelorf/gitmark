package com.snaix.gitmark

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.addCallback
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import dev.oneuiproject.oneui.R as Icons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : PageActivity() {
    private lateinit var address: AppCompatEditText
    private lateinit var error: View
    private lateinit var sections: LinearLayout
    private val requests = mutableListOf<Job>()
    private val editing by lazy {
        onBackPressedDispatcher.addCallback(this, false) {
            isEnabled = false
            refreshSections()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.setTitle(getString(R.string.title))
        actions(
            Command(R.string.bookmarks, Icons.drawable.ic_oui_bookmark_outline) { openLibrary(true) },
            Command(R.string.settings, Icons.drawable.ic_oui_settings_outline) {
                startActivity(Intent(this, SettingsActivity::class.java))
            },
        )
        val page = pageColumn()
        page.place(linkBox(), top = 4)
        error = page.place(label(getString(R.string.invalid_link), 14, getColor(R.color.danger)).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            isVisible = false
        }, start = 18, top = 6, end = 18)
        sections = page.place(column())
        body.display(scrolling(page))
        if (savedInstanceState == null) handleShare(intent)
        else {
            address.setText(savedInstanceState.getString("address"))
            error.isVisible = savedInstanceState.getBoolean("invalid")
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("address", address.text.toString())
        outState.putBoolean("invalid", error.isVisible)
    }

    override fun onResume() {
        super.onResume()
        refreshSections()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(source: Intent) {
        if (source.action != Intent.ACTION_SEND) return
        val text = source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        source.removeExtra(Intent.EXTRA_TEXT)
        source.action = Intent.ACTION_MAIN
        if (text.isNotBlank()) openText(text)
    }

    private fun openText(text: String) {
        val input = text.trim()
        val link = GitLink.shared(input)
        if (link == null) {
            address.setText(input)
            address.setSelection(address.length())
            error.isVisible = true
            return
        }
        keyboard()
        address.text?.clear()
        address.clearFocus()
        editing.isEnabled = false
        browse(link)
    }

    private fun paste() {
        val text = try {
            val clip = getSystemService(ClipboardManager::class.java)?.primaryClip
            if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
        } catch (_: SecurityException) {
            toast(R.string.clipboard_denied)
            return
        }
        if (text.isNullOrBlank()) toast(R.string.clipboard_empty) else openText(text)
    }

    private fun linkBox() = row().apply {
        background = rounded(surface, 36)
        minimumHeight = dp(60)
        place(icon(R.drawable.git_link, muted), dp(24), dp(24), start = 18, end = 10)
        address = place(input(R.string.link_hint, isUrl = true), 0, weight = 1f)
        val config = resources.configuration
        if (config.screenWidthDp / config.fontScale < 345) address.setHint(R.string.link_short)
        address.setOnFocusChangeListener { _, focused ->
            if (focused && bar.isExpanded) bar.setExpanded(false, true)
        }
        val clear = place(iconAction(Icons.drawable.ic_oui_close, R.string.clear, muted) {
            address.text?.clear()
            keyboard(address)
        }, touch, touch)
        val rule = place(View(context).apply { setBackgroundColor(getColor(R.color.separator)) },
            1, dp(20), start = 6)
        val paste = place(textAction(R.string.paste, ::paste), end = 6)
        val submit = place(iconAction(Icons.drawable.ic_oui_arrow_right, R.string.open_repository, accent) {
            openText(address.text.toString())
        }, touch, touch, end = 6)
        fun updateButtons() {
            val empty = address.text.isNullOrEmpty()
            rule.isVisible = empty
            paste.isVisible = empty
            submit.isVisible = !empty
            clear.isVisible = !empty
        }
        updateButtons()
        address.doAfterTextChanged {
            if (::error.isInitialized) error.isVisible = false
            updateButtons()
        }
        address.setOnEditorActionListener { _, action, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_UP
            if (action == EditorInfo.IME_ACTION_GO || enter) {
                openText(address.text.toString())
                true
            } else false
        }
    }

    private fun refreshSections() {
        requests.forEach { it.cancel() }
        requests.clear()
        val previous = library.history.firstOrNull()
        val recent = library.recent
        if (recent.isEmpty()) editing.isEnabled = false
        sections.apply {
            removeAllViews()
            if (previous == null) {
                section(R.string.featured)
                place(guide())
            } else {
                section(R.string.continue_reading, R.string.history) { openLibrary(false) }
                place(readingCard(previous))
            }
            if (recent.isNotEmpty()) {
                section(R.string.recent, if (editing.isEnabled) R.string.done else R.string.manage) {
                    editing.isEnabled = !editing.isEnabled
                    refreshSections()
                }
                place(repositories(recent, editing.isEnabled))
            } else {
                section(R.string.examples)
                place(repositories(examples, false))
            }
        }
    }

    private fun guide() = row().apply {
        background = rounded(surface)
        minimumHeight = dp(134)
        pad(0, 12)
        action(24) { read() }
        place(column().apply {
            place(label(getString(R.string.guide_title), 20, bold = true))
            place(label(getString(R.string.guide_intro), 14, muted), top = 4)
            place(row().apply {
                place(label(getString(R.string.open), 15, accent, true))
                place(icon(Icons.drawable.ic_oui_keyboard_arrow_right, accent), dp(16), dp(16), start = 2)
            }, top = 14)
        }, 0, weight = 1f, start = 20)
        val size = if (resources.configuration.screenWidthDp < 360 ||
            resources.configuration.fontScale > 1.3f) 92 else 126
        place(ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(app.pictures.guide(context))
        }, dp(size), dp((size * 0.92f).toInt()), end = 10)
    }

    private fun readingCard(reading: Reading) = group().apply {
        action(24) { read(reading.file) }
        val file = reading.file
        place(row().apply {
            place(icon(R.drawable.markdown, null), dp(40), dp(40), end = 14)
            place(column().apply {
                place(label(file.name, 18, bold = true).single(true))
                place(label(getString(R.string.branch_info, file.repo, file.ref), 14, muted).single(), top = 3)
            }, 0, weight = 1f)
            place(chevron(), dp(18), dp(18), start = 6)
        }, top = 20, start = 18, end = 18)
        place(row().apply {
            place(readingProgress(reading.position.percent), 0, dp(5), weight = 1f, end = 14)
            place(label(getString(R.string.percent, reading.position.percent), 14, accent, true))
        }, top = 14, start = 22, end = 22, bottom = 16)
    }

    private fun repositories(items: List<Repository>, edit: Boolean) = group().apply {
        items.forEachIndexed { index, repo ->
            if (index > 0) divider(74)
            place(row().apply {
                minimumHeight = dp(72)
                pad(0, 6)
                val avatar = icon(Icons.drawable.ic_oui_folder_outline, accent).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
                place(avatar, dp(38), dp(38), start = 20, end = 16)
                if (repo.ownerId > 0 && library.images) fetchAvatar(repo.ownerId, avatar)
                place(column().apply {
                    place(label(repo.title, 17, bold = true).single())
                    place(label(repo.owner, 14, muted).single(), top = 3)
                }, 0, weight = 1f)
                if (edit) {
                    place(iconAction(Icons.drawable.ic_oui_remove, R.string.remove,
                        getColor(R.color.danger)) {
                        library.forget(repo)
                        refreshSections()
                    }.apply {
                        contentDescription = getString(R.string.remove, repo.name)
                        tooltipText = contentDescription
                    }, touch, touch, end = 8)
                } else {
                    action(0) { browse(GitLink(repo.name, Destination.REPOSITORY)) }
                    place(chevron(), dp(18), dp(18), start = 8, end = 20)
                }
            })
        }
    }

    private fun fetchAvatar(id: Long, target: ImageView) {
        val url = githubUrl("avatars.githubusercontent.com", "u", id.toString())
            .addQueryParameter("size", "96").build()
        requests += lifecycleScope.launch {
            try {
                val image = app.pictures.load(github, url)
                target.imageTintList = null
                target.setImageDrawable(RoundedBitmapDrawableFactory.create(resources, image).apply {
                    cornerRadius = image.width * .26f
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Retain the local folder symbol when offline or the organization has no avatar.
            }
        }
    }

    companion object {
        private val examples = listOf(
            Repository("flutter/flutter", "master", 14101776),
            Repository("microsoft/vscode", "main", 6154722),
            Repository("vuejs/core", "main", 6128107),
            Repository("github/docs", "main", 9919),
        )
    }
}

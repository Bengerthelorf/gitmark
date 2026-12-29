package com.snaix.gitmark

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.MenuProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.oneuiproject.oneui.layout.ToolbarLayout
import okhttp3.HttpUrl

internal data class Command(@StringRes val title: Int, @DrawableRes val icon: Int = 0, val action: () -> Unit)

/** ToolbarLayout resets its height when a background activity gets a new configuration. */
class GitMarkToolbar(context: Context, attrs: AttributeSet?) : ToolbarLayout(context, attrs) {
    override fun onFinishInflate() {
        super.onFinishInflate()
        sizeTitle(resources.configuration)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        sizeTitle(newConfig)
    }

    private fun sizeTitle(config: Configuration) {
        if (!isExpandable) return
        val height = config.screenHeightDp.coerceAtLeast(1)
        val fullHeight = (.21f * height).coerceIn(162f, 240f)
        appBarLayout.seslSetCustomHeightProportion(true, (fullHeight / height).coerceAtMost(1f))
    }
}

abstract class PageActivity : AppCompatActivity() {
    internal val app get() = application as GitMark
    internal val library get() = app.library
    internal val github get() = app.github
    internal lateinit var bar: ToolbarLayout
    internal lateinit var body: FrameLayout
    internal val expandTitle get() = resources.configuration.let {
        it.screenHeightDp >= 600 && it.fontScale <= 1.3f && it.screenHeightDp >= it.screenWidthDp
    }
    private var palette = false
    private var commands: List<Command> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        palette = library.usePalette
        if (hasSamsungPalette()) setTheme(R.style.AppTheme_Samsung)
        else if (palette && Build.VERSION.SDK_INT >= 31) setTheme(R.style.AppTheme_System)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.page)
        body = findViewById(R.id.page_content)
        bar = findViewById(R.id.page_toolbar)
        if (!expandTitle) bar.setExpanded(false, false)
        if (this !is MainActivity) {
            bar.showNavigationButtonAsBack = true
            bar.showNavigationButton = true
            bar.setNavigationButtonTooltip(getString(R.string.back))
            bar.setNavigationButtonOnClickListener { onBackPressedDispatcher.onBackPressed() }
        }
        addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                for ((index, command) in commands.withIndex()) {
                    menu.add(Menu.NONE, command.title, index, command.title).apply {
                        if (command.icon != 0) {
                            setIcon(command.icon)
                            icon?.mutate()?.setTint(ink)
                            setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
                        } else setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
                    }
                }
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                val command = commands.firstOrNull { it.title == menuItem.itemId } ?: return false
                command.action()
                return true
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (palette != library.usePalette) recreate()
    }

    internal fun actions(vararg items: Command) {
        commands = items.toList()
        invalidateOptionsMenu()
    }

    internal fun keyboard(target: View? = null) {
        val control = WindowInsetsControllerCompat(window, target ?: body)
        if (target == null) control.hide(WindowInsetsCompat.Type.ime())
        else target.post {
            if (target.isAttachedToWindow && target.requestFocus()) control.show(WindowInsetsCompat.Type.ime())
        }
    }

    internal fun browse(link: GitLink) {
        startActivity(Intent(this, RepositoryActivity::class.java)
            .putExtra("repo", link.repo).putExtra("destination", link.destination.name)
            .putExtra("tail", link.tail.toTypedArray()).putExtra("anchor", link.anchor))
    }

    internal fun read(file: Location? = null, anchor: String = "") {
        startActivity(Intent(this, ReaderActivity::class.java).apply {
            if (file != null) putLocation(file)
            putExtra("anchor", anchor)
        })
    }

    internal fun openLibrary(bookmarks: Boolean) {
        startActivity(Intent(this, LibraryActivity::class.java).putExtra("bookmarks", bookmarks))
    }
}

internal fun Intent.putLocation(file: Location): Intent = putExtra("repo", file.repo)
    .putExtra("ref", file.ref).putExtra("path", file.path)

internal fun Intent.location(): Location? = getStringExtra("repo")?.let { name ->
    Location(name, getStringExtra("ref") ?: return null, getStringExtra("path").orEmpty())
}

internal fun Context.toast(@StringRes message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

internal fun Context.copyText(value: String) {
    getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("GitMark", value))
    if (Build.VERSION.SDK_INT < 33) toast(R.string.copied)
}

internal fun Context.visit(url: HttpUrl) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, url.toString().toUri())) }
        .onFailure { toast(R.string.no_browser) }
}

internal fun Context.share(url: HttpUrl) {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url.toString())
    startActivity(Intent.createChooser(intent, getString(R.string.share)))
}

@StringRes internal fun Throwable.description() = when ((this as? GitHubException)?.problem) {
    Problem.MISSING -> R.string.not_found
    Problem.OFFLINE -> R.string.offline
    Problem.TIMEOUT -> R.string.timeout
    Problem.LIMITED -> R.string.limited
    Problem.FORBIDDEN -> R.string.forbidden
    Problem.EMPTY -> R.string.empty_folder
    Problem.TOO_LARGE -> R.string.too_large
    Problem.UNAVAILABLE -> R.string.unavailable
    null -> R.string.invalid_content
}

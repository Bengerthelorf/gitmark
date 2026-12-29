package com.snaix.gitmark

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.drawable.RoundedBitmapDrawable
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w400dp-h860dp-port-notnight-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiTest {
    private val app get() = RuntimeEnvironment.getApplication() as GitMark
    private val main get() = shadowOf(Looper.getMainLooper())
    private val sample = Location("Bengerthelorf/pikpak-droid", "master", "README.md")
    private val assets = System.getProperty("gitmark.fixtures")?.let(::File)
    private var overrideResponse: (HttpUrl) -> Pair<Int, String>? = { null }

    @Before fun setup() {
        // Robolectric does not start the library's manifest ContentProvider.
        ru.noties.jlatexmath.JLatexMathAndroid.init(app)
        // Keep all tests offline. The optional recording directory comes from
        // tools/prepare-preview.sh and is not included in the application.
        app.github = GitHub(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val url = request.url
            overrideResponse(url)?.let { (code, body) ->
                return@addInterceptor Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(code).message("test response").body(body.toResponseBody()).build()
            }
            val path = url.pathSegments.joinToString("/")
            val recorded = when (url.host) {
                "avatars.githubusercontent.com" -> "avatars/${url.pathSegments.last()}.png"
                "api.github.com" -> when (path.substringAfter("repos/${sample.repo}", "")) {
                    "" -> "repo.json"
                    "/contents" -> "root.json"
                    "/contents/docs" -> "docs.json"
                    "/git/trees/master" -> "files.json"
                    "/branches" -> "branches.json"
                    else -> null
                }
                "raw.githubusercontent.com" -> "data/" + path.substringAfter("${sample.repo}/master/")
                else -> null
            }
            val data = if (assets != null && recorded != null) File(assets, recorded).takeIf { it.isFile }?.readBytes()
                else null
            val fallback = when {
                path == "repos/${sample.repo}" ->
                    """{"full_name":"${sample.repo}","default_branch":"master","owner":{"id":92011459}}"""
                path.endsWith("/contents") -> """[
                    {"type":"file","path":"README.md","size":1234},
                    {"type":"dir","path":"docs"},{"type":"file","path":"build.gradle.kts"}]"""
                path.endsWith("/contents/docs") -> """[{"type":"file","path":"docs/design.md","size":77}]"""
                path.endsWith("/git/trees/master") -> """{"tree":[
                    {"type":"blob","path":"README.md"},{"type":"blob","path":"docs/design.md"}]}"""
                path.endsWith("/branches") -> """[{"name":"master"},{"name":"feature/reader"}]"""
                path.endsWith("/README.md") -> "# PikPak-Droid\n\nAndroid\n\n## 快速上手\n\nWelcome!"
                else -> null
            }
            val bytes = data ?: fallback?.toByteArray()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (bytes == null) 404 else 200).message("test fixture")
                .body((bytes ?: ByteArray(0)).toResponseBody()).build()
        }.build())
    }

    private fun View.text(value: String): TextView? = (this as ViewGroup).descendants
        .filterIsInstance<TextView>().firstOrNull { it.text.toString() == value && it.isShown }

    private fun settle(ms: Long = 340) = main.idleFor(ms, TimeUnit.MILLISECONDS)

    private fun await(label: String, ready: () -> Boolean) {
        repeat(400) {
            settle(25)
            if (ready()) return
            // OkHttp dispatches the local interceptor and image decoders on worker threads.
            Thread.sleep(10)
        }
        fail("Timed out waiting for $label")
    }

    private fun capture(name: String, root: View, dialog: Window? = null) {
        val directory = System.getProperty("gitmark.screens")?.let(::File) ?: return
        directory.mkdirs()
        settle()
        val display = root.resources.displayMetrics
        if (root.width == 0 || root.height == 0) {
            root.measure(View.MeasureSpec.makeMeasureSpec(display.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(display.heightPixels, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, display.widthPixels, display.heightPixels)
        }
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        // Robolectric exposes Activity and dialog as separate windows. Apply the
        // dimming and clipping from their Android window and view properties.
        if (dialog != null) {
            val attributes = dialog.attributes
            if (attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) {
                canvas.drawARGB((attributes.dimAmount * 255).toInt(), 0, 0, 0)
            }
            val sheet = dialog.decorView.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            val outline = Outline()
            sheet.outlineProvider?.getOutline(sheet, outline)
            val area = Rect()
            if (sheet.clipToOutline && outline.getRect(area)) {
                val origin = IntArray(2)
                sheet.getLocationInWindow(origin)
                area.offset(origin[0], origin[1])
                canvas.clipPath(Path().apply {
                    addRoundRect(android.graphics.RectF(area), outline.radius, outline.radius, Path.Direction.CW)
                })
            }
            dialog.decorView.draw(canvas)
        }
        File(directory, "$name.png").outputStream().use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
        }
        bitmap.recycle()
    }

    private inline fun <reified T : PageActivity> visit(
        intent: Intent = Intent(app, T::class.java),
        block: (T) -> Unit,
    ) {
        Robolectric.buildActivity(T::class.java, intent).use { controller ->
            val page = controller.setup().get()
            settle()
            block(page)
        }
    }

    @Test fun sharedTextAndInputValidation() {
        visit<MainActivity> { home ->
            val address = home.body.descendants.filterIsInstance<EditText>().single()
            address.setText("invalid")
            address.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO)
            settle()
            assertNotNull(home.body.text(home.getString(R.string.invalid_link)))
            assertNull(shadowOf(home).nextStartedActivity)
            address.setText(sample.web().toString())
            address.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_GO)
            val sent = shadowOf(home).nextStartedActivity
            assertEquals(RepositoryActivity::class.java.name, sent.component!!.className)
            assertEquals(Destination.DOCUMENT.name, sent.getStringExtra("destination"))
        }
        val share = Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND)
            .setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Read this\n${sample.web()}#快速上手")
        visit<MainActivity>(share) { home ->
            assertEquals("快速上手", shadowOf(home).nextStartedActivity.getStringExtra("anchor"))
            assertNull(shadowOf(home).nextStartedActivity)
        }
    }

    @Test @Config(sdk = [26, 36])
    fun adaptiveIconWorksWithAndWithoutMonochromeSupport() {
        val icon = app.getDrawable(app.applicationInfo.icon) as android.graphics.drawable.AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        if (android.os.Build.VERSION.SDK_INT >= 33) assertNotNull(icon.monochrome)
    }

    @Test fun configurationRefreshRetainsTheHomepageTitleHeight() {
        visit<MainActivity> { home ->
            settle()
            val height = home.bar.appBarLayout.height
            assertTrue(height in home.dp(155)..home.dp(245))
            home.bar.dispatchConfigurationChanged(android.content.res.Configuration(home.resources.configuration))
            settle()
            assertEquals(height, home.bar.appBarLayout.height)
        }
    }

    @Test @Config(sdk = [26], qualifiers = "zh-rTW-w360dp-h740dp-port-notnight-xhdpi")
    fun minimumSdkInTraditionalChinese() {
        visit<MainActivity> { home ->
            assertNotNull(home.body.text("貼上"))
            assertNotNull(home.body.text("範例儲存庫"))
        }
        visit<ReaderActivity> { reader ->
            await("Traditional Chinese guide") { reader.body.text("目錄") != null }
            assertEquals("GitMark 使用指南", reader.headings.first().title)
            capture("guide-hant", reader.window.decorView)
        }
    }

    @Test @Config(qualifiers = "en-rUS-w780dp-h360dp-land-notnight-xhdpi")
    fun landscapeHasRoomForContent() {
        visit<RepositoryActivity>(Intent(app, RepositoryActivity::class.java).putExtra("repo", sample.repo)) { page ->
            await("landscape file list") { page.body.text("README.md") != null }
            assertFalse(page.bar.isExpanded)
            val items = page.body.descendants.filterIsInstance<RecyclerView>().first()
            assertTrue(items.height >= page.dp(160))
            capture("landscape", page.window.decorView)
        }
    }

    @Test fun rateLimitCanBeRetriedWithoutSavingAnInvalidRepository() {
        var fail = true
        overrideResponse = { if (fail) 429 to """{"message":"rate limit exceeded"}""" else null }
        visit<RepositoryActivity>(Intent(app, RepositoryActivity::class.java).putExtra("repo", sample.repo)) { page ->
            await("rate limit") { page.body.text(page.getString(R.string.limited)) != null }
            assertTrue(app.library.recent.isEmpty())
            capture("limit", page.window.decorView)
            fail = false
            page.body.text(page.getString(R.string.retry))!!.performClick()
            await("retried request") { page.body.text("README.md") != null }
            assertEquals(sample.repo, app.library.recent.single().name)
        }
    }

    @Test fun recoversFromDeletedBranchAndSwitchesByFilteredName() {
        app.library.rememberBranch(sample.repo, "removed")
        overrideResponse = { url ->
            when {
                url.queryParameter("ref") == "removed" -> 404 to "{}"
                url.encodedPath.endsWith("/branches") ->
                    200 to """[{"name":"master"},{"name":"dev"},{"name":"v1"},{"name":"v2"},
                               {"name":"feature/ui"},{"name":"docs/translation"}]"""
                url.queryParameter("ref") == "docs/translation" ->
                    200 to """[{"type":"file","path":"Translated.md","size":4086}]"""
                else -> null
            }
        }
        visit<RepositoryActivity>(Intent(app, RepositoryActivity::class.java).putExtra("repo", sample.repo)) { page ->
            await("fallback to default") { page.body.text("README.md") != null }
            assertEquals("master", app.library.branch(sample.repo))
            (page.body.text("master")!!.parent as View).performClick()
            settle()
            val chooser = page.supportFragmentManager.findFragmentByTag("branches") as BranchSheet
            val sheet = chooser.requireView() as ViewGroup
            await("branches") { sheet.text("master") != null }
            sheet.descendants.filterIsInstance<EditText>().single().setText("TRANS")
            settle()
            assertNull(sheet.text("master"))
            (sheet.text("docs/translation")!!.parent as View).performClick()
            await("changed branch") { page.body.text("Translated.md") != null }
            assertEquals("docs/translation", app.library.branch(sample.repo))
            val files = page.body.descendants.filterIsInstance<RecyclerView>().first()
            files.findViewHolderForAdapterPosition(0)!!.itemView.performClick()
            assertEquals(sample.copy(ref = "docs/translation", path = "Translated.md"),
                shadowOf(page).nextStartedActivity.location())
        }
    }

    @Test fun emptyLibraryOpensTheGuide() {
        visit<LibraryActivity> { page ->
            assertNotNull(page.body.text(page.getString(R.string.no_bookmarks)))
            capture("empty", page.window.decorView)
            page.body.text(page.getString(R.string.start_reading))!!.performClick()
            val intent = shadowOf(page).nextStartedActivity
            assertEquals(ReaderActivity::class.java.name, intent.component!!.className)
            assertNull(intent.location())
        }
    }

    @Test fun repositoryFragmentOpensReadmeOnceOnItsDefaultBranch() {
        app.library.rememberBranch(sample.repo, "feature/old")
        val intent = Intent(app, RepositoryActivity::class.java).putExtra("repo", sample.repo)
            .putExtra("anchor", "快速上手")
        visit<RepositoryActivity>(intent) { page ->
            await("README link") { shadowOf(page).peekNextStartedActivity() != null }
            val reader = shadowOf(page).nextStartedActivity
            assertEquals(sample, reader.location())
            assertEquals("快速上手", reader.getStringExtra("anchor"))
            assertNull(page.intent.getStringExtra("anchor"))
            assertFalse(page.isFinishing)
        }
    }

    @Test fun light() = screens("")

    @Test @Config(qualifiers = "zh-rCN-w400dp-h860dp-port-night-xhdpi")
    fun dark() = screens("-dark")

    private fun screens(suffix: String) {
        visit<MainActivity> { home ->
            assertEquals(suffix.isNotEmpty(), home.darkMode)
            assertNotNull(home.body.text(home.getString(R.string.guide_title)))
            assertNotNull(home.body.text("vscode"))
            if (assets != null) await("avatars") {
                home.body.descendants.filterIsInstance<ImageView>()
                    .count { it.drawable is RoundedBitmapDrawable } == 4
            }
            capture("home$suffix", home.window.decorView)
        }
        val intent = Intent(app, RepositoryActivity::class.java).putExtra("repo", sample.repo)
        visit<RepositoryActivity>(intent) { browser ->
            await("repository") { browser.body.text(sample.name) != null }
            assertNotNull(browser.body.text("master"))
            capture("repository$suffix", browser.window.decorView)
            (browser.body.text("master")!!.parent as View).performClick()
            settle()
            val chooser = browser.supportFragmentManager.findFragmentByTag("branches") as BranchSheet
            await("branch list") { chooser.requireView().text("master") != null }
            capture("branches$suffix", browser.window.decorView, chooser.requireDialog().window)
            chooser.dismiss()
            settle()
            val list = browser.body.descendants.filterIsInstance<RecyclerView>().first()
            val folderIndex = if (assets == null) 1 else 4
            list.scrollToPosition(folderIndex)
            settle()
            val row = list.findViewHolderForAdapterPosition(folderIndex)!!.itemView
            assertNotNull(row.text("docs"))
            row.performClick()
            await("subdirectory") { browser.body.text("design.md") != null }
            capture("folder$suffix", browser.window.decorView)
            browser.onBackPressedDispatcher.onBackPressed()
            await("return") { browser.body.text(sample.name) != null }
        }
        visit<ReaderActivity>(Intent(app, ReaderActivity::class.java).putLocation(sample)) { reader ->
            await("document") { reader.headings.isNotEmpty() && reader.body.text("PikPak-Droid") != null }
            assertTrue(reader.headings.any { it.title == "快速上手" })
            if (assets != null) await("README artwork") {
                reader.body.descendants.filterIsInstance<ImageView>().count {
                    it.drawable is android.graphics.drawable.BitmapDrawable
                } >= 4
            }
            capture("reader$suffix", reader.window.decorView)
            reader.body.text(reader.getString(R.string.toc))!!.let { (it.parent as View).performClick() }
            settle()
            val toc = reader.supportFragmentManager.findFragmentByTag("contents") as ContentsSheet
            assertTrue(toc.requireView().text("快速上手") != null)
            capture("contents$suffix", reader.window.decorView, toc.requireDialog().window)
            toc.dismiss()
            settle()
            reader.body.text("Aa")!!.performClick()
            settle()
            val options = reader.supportFragmentManager.findFragmentByTag("reading-settings") as ReadingOptionsSheet
            capture("options$suffix", reader.window.decorView, options.requireDialog().window)
            val larger = (options.requireView() as ViewGroup).descendants
                .first { it.contentDescription == reader.getString(R.string.larger) }
            larger.performClick()
            assertEquals(18, app.library.fontSize)
            options.dismiss()
            settle()
            reader.openLink("#快速上手")
            settle()
            if (assets != null) assertTrue(reader.firstVisible > 0)
            assertTrue(reader.bar.toolbar.menu.performIdentifierAction(R.string.add_bookmark, 0))
            assertTrue(app.library.bookmarked(sample))
            settle()
        }
        assertEquals(sample, app.library.history.first().file)
        visit<MainActivity> {
            assertNotNull(it.body.text(it.getString(R.string.continue_reading)))
            capture("continue$suffix", it.window.decorView)
        }
        visit<LibraryActivity> {
            assertNotNull(it.body.text("README.md"))
            val list = it.body.descendants.filterIsInstance<RecyclerView>().first()
            assertEquals(list.width - list.paddingStart - list.paddingEnd, list.getChildAt(0).width)
            capture("bookmarks$suffix", it.window.decorView)
        }
        visit<SettingsActivity> { settings ->
            assertNotNull(settings.body.text(settings.getString(R.string.theme)))
            capture("settings$suffix", settings.window.decorView)
        }
    }

    @Test @Config(qualifiers = "en-rUS-w320dp-h680dp-port-notnight-xhdpi", fontScale = 1.35f)
    fun narrowWithLargeText() {
        visit<MainActivity> { home ->
            val field = home.body.descendants.filterIsInstance<EditText>().single()
            assertTrue(field.measuredWidth >= home.dp(100))
            capture("home-narrow", home.window.decorView)
        }
        visit<ReaderActivity> { reader ->
            await("offline guide") { reader.headings.isNotEmpty() }
            assertTrue(reader.body.descendants.any { it.isShown && it.contentDescription == "Contents" })
            capture("guide-narrow", reader.window.decorView)
        }
    }

    @Test fun searchesTheSelectedBranch() {
        visit<SearchActivity>(Intent(app, SearchActivity::class.java).putLocation(sample)) { page ->
            val field = page.body.descendants.filterIsInstance<EditText>().single()
            field.setText("design.md")
            await("search") {
                page.body.descendants.filterIsInstance<RecyclerView>().any {
                    it.text("design.md") != null && it.adapter?.itemCount == 1
                }
            }
            capture("search", page.window.decorView)
            field.setText("nonexistent-markdown-file.md")
            await("no matches") { page.body.text(page.getString(R.string.no_matches)) != null }
        }
    }

    @Test fun closesFindAndSourceBeforeLeavingReader() {
        visit<ReaderActivity> { reader ->
            await("guide menu") { reader.bar.toolbar.menu.findItem(R.string.find_in_page) != null }
            val menu = reader.bar.toolbar.menu
            assertTrue(menu.performIdentifierAction(R.string.find_in_page, 0))
            settle()
            val field = reader.body.descendants.filterIsInstance<EditText>().single()
            assertTrue(field.isShown)
            field.setText("Markdown")
            await("match count") {
                reader.body.descendants.filterIsInstance<TextView>().any { it.text.contains("1/") || it.text.contains("1 /") }
            }
            capture("find", reader.window.decorView)
            reader.onBackPressedDispatcher.onBackPressed()
            settle()
            assertFalse(field.isShown)
            assertTrue(menu.performIdentifierAction(R.string.source, 0))
            settle()
            assertFalse(reader.isFinishing)
            assertNotNull(reader.bar.toolbar.menu.findItem(R.string.read_mode))
            capture("source", reader.window.decorView)
            reader.onBackPressedDispatcher.onBackPressed()
            settle()
            assertNotNull(reader.body.text(reader.getString(R.string.toc)))
            assertFalse(reader.isFinishing)
            assertTrue(app.library.history.isEmpty())
        }
    }

    @Test fun keepsImagesOffUntilRequested() {
        app.library.images = false
        visit<MainActivity> { home ->
            assertNotNull(home.body.text("vscode"))
            assertFalse(home.body.descendants.filterIsInstance<ImageView>().any { it.drawable is RoundedBitmapDrawable })
        }
    }

    @Test fun onDemandPictureAndZoom() {
        val file = sample.copy(path = "docs/picture-test.md")
        val image = file.copy(path = "assets/example.png")
        val bitmap = app.pictures.guide(app)
        val png = java.io.ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        val calls = java.util.concurrent.atomic.AtomicInteger()
        app.github = GitHub(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url) {
                file.raw -> "# Images\n\n![Example](../assets/example.png)".toResponseBody()
                image.raw -> { calls.incrementAndGet(); png.toResponseBody() }
                else -> error("Unexpected resource")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("test image").body(body).build()
        }.build())
        app.library.images = false
        val preview = Intent()
        visit<ReaderActivity>(Intent(app, ReaderActivity::class.java).putLocation(file)) { page ->
            val message = page.getString(R.string.image_on_demand) + "\nExample"
            await("on-demand image") { page.body.text(message) != null }
            assertEquals(0, calls.get())
            page.body.text(message)!!.performClick()
            await("downloaded image") { page.body.descendants.any { it.contentDescription == "Example" } }
            page.body.descendants.single { it.contentDescription == "Example" }.performClick()
            val sent = shadowOf(page).nextStartedActivity
            assertEquals(PictureActivity::class.java.name, sent.component!!.className)
            assertEquals(image.raw.toString(), sent.getStringExtra("url"))
            preview.setClass(app, PictureActivity::class.java).putExtras(sent)
        }
        visit<PictureActivity>(preview) { viewer ->
            await("zoom menu") { viewer.bar.toolbar.menu.findItem(R.string.zoom_in) != null }
            val photo = viewer.body.descendants.filterIsInstance<ImageView>().single()
            val initial = android.graphics.Matrix(photo.imageMatrix)
            assertTrue(viewer.bar.toolbar.menu.performIdentifierAction(R.string.zoom_in, 0))
            assertNotEquals(initial, photo.imageMatrix)
            assertTrue(viewer.bar.toolbar.menu.performIdentifierAction(R.string.fit_image, 0))
            assertEquals(initial, photo.imageMatrix)
            assertTrue(photo.performClick())
            assertNotEquals(initial, photo.imageMatrix)
            assertTrue(photo.performClick())
            assertEquals(initial, photo.imageMatrix)
        }
        assertFalse(app.library.images)
        assertEquals(1, calls.get())
    }

    @Test fun rendersInlineAndDisplayMath() {
        visit<ReaderActivity> { reader ->
            val drawable = reader.equation("\\sum_{i=1}^n i", reader.dp(18).toFloat())
            assertNotNull(drawable)
            assertTrue(drawable!!.intrinsicWidth > 0)
            val line = org.jsoup.nodes.Element("p").text("a \$x^2\$ b")
            val rendered = RichText(reader, 32f) {}.render(line, "") as android.text.Spanned
            val formulas = rendered.getSpans(0, rendered.length, android.text.style.ImageSpan::class.java)
            assertEquals(1, formulas.size)
            await("guide headings") { reader.headings.isNotEmpty() }
            reader.goTo(reader.headings.last().block)
            await("formula in document") { reader.body.descendants.filterIsInstance<ImageView>().any {
                it.contentDescription?.contains("\\sum") == true && it.drawable != null
            } }
            capture("formula", reader.window.decorView)
        }
    }
}

package com.snaix.gitmark

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LibraryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val file = Location("test/app", "main", "docs/how.md")

    @Test fun eachRefHasItsOwnBookmarksAndPosition() {
        val first = Library(context)
        val preview = file.copy(ref = "new/reader")
        val mainPosition = Progress(2, -62, 18)
        first.update(file, mainPosition)
        first.update(preview, Progress(5, -90, 30))
        assertTrue(first.toggleBookmark(preview))
        assertFalse(first.bookmarked(file))
        first.update(preview, Progress(9, -100, 54))
        val reopened = Library(context)
        assertEquals(mainPosition, reopened.position(file))
        assertEquals(Progress(9, -100, 54), reopened.position(preview))
        assertEquals(preview, reopened.history.first().file)
        assertEquals(2, reopened.history.size)
        assertEquals(54, reopened.bookmarks.single().position.percent)
        assertFalse(reopened.toggleBookmark(preview))
        assertEquals(54, reopened.position(preview).percent)
    }

    @Test fun clearingHistoryPreservesSavedDocumentsAndPreferences() {
        val library = Library(context)
        library.update(file, Progress(4, -208, 20))
        library.toggleBookmark(file)
        library.remember(Repository(file.repo, file.ref))
        library.rememberBranch(file.repo, file.ref)
        library.images = false
        library.fontSize = 21
        library.clearHistory()
        val reopened = Library(context)
        assertEquals(20, reopened.position(file).percent)
        assertTrue(reopened.bookmarked(file))
        assertTrue(reopened.history.isEmpty())
        assertTrue(reopened.recent.isEmpty())
        assertFalse(reopened.images)
        assertEquals(21, reopened.fontSize)
        assertNull(reopened.branch(file.repo))
    }

    @Test fun boundedRecentListsPromoteAlreadyVisitedItems() {
        val library = Library(context)
        repeat(40) {
            library.remember(Repository("test/app$it", "main"))
            library.update(file.copy(path = "$it.md"), Progress())
        }
        library.remember(Repository("TEST/APP36", "main"))
        assertEquals(10, library.recent.size)
        assertEquals("TEST/APP36", library.recent.first().name)
        assertEquals(30, library.history.size)
        assertEquals("10.md", library.history.last().file.name)
        library.forget(library.recent.first())
        assertEquals("test/app39", library.recent.first().name)
        assertEquals(9, library.recent.size)
    }

    @Test fun importsTheOriginalFlutterKeysOnce() {
        context.getSharedPreferences("gitmark", Context.MODE_PRIVATE).edit().clear().commit()
        val old = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val prefix = "VGhpcyBpcyB0aGUgcHJlZml4IGZvciBhIGxpc3Qu!"
        old.edit().putString("flutter.recent_repos",
            prefix + """["https://github.com/Test/app","https://github.com/test/App/","bad","owner/other"]""")
            .putString("flutter.branch_https://github.com/Test/app", "feature/some-work")
            .commit()
        val library = Library(context)
        assertEquals(listOf("Test/app", "owner/other"), library.recent.map { it.name })
        assertEquals("feature/some-work", library.branch("test/app"))
        library.clearHistory()
        assertTrue(Library(context).recent.isEmpty())
        assertTrue(old.contains("flutter.recent_repos"))
    }

    @Test fun discardsMalformedDataButPreservesOtherRows() {
        context.getSharedPreferences("gitmark", Context.MODE_PRIVATE).edit()
            .putString("recent", """["oops",null,{"repo":"a/b"},{"repo":"@@@"}]""")
            .putString("history", "[broken")
            .putInt("size", Int.MAX_VALUE).commit()
        val library = Library(context)
        assertEquals(listOf("a/b"), library.recent.map { it.name })
        assertTrue(library.history.isEmpty())
        assertEquals(Library.MAX_FONT, library.fontSize)
    }
}

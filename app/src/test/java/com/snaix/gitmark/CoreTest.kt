package com.snaix.gitmark

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val file = Location("owner/repo", "fix/画面", "docs/how to.md")

    @Test fun acceptsShortcutsAndCloneLinks() {
        val key = GitLink("owner/repo", Destination.REPOSITORY)
        for (url in listOf("owner/repo", " github.com/owner/repo/ ", "https://www.github.com/owner/repo.git?tab=readme"))
            assertEquals(key, GitLink.parse(url))
        assertEquals(key, GitLink.shared("owner's project\nhttps://github.com/owner/repo"))
        assertEquals(key.copy(anchor = "快速上手"), GitLink.parse("owner/repo#快速上手"))
    }

    @Test fun preservesUnicodePathsAndRefs() {
        for (url in listOf(file.web(), file.raw)) {
            val parsed = GitLink.parse(url.toString())!!
            assertEquals(file, parsed.location("main", listOf("fix", "fix/画面")))
            assertEquals(Destination.DOCUMENT, parsed.destination)
        }
        val nested = GitLink.parse("github.com/owner/repo/tree/fix/画面/docs#目录")!!
        assertEquals(file.copy(path = "docs"), nested.location("main", listOf("fix/画面")))
        assertEquals("目录", nested.anchor)
    }

    @Test fun opensSharedUrlsSurroundedByProseOrPunctuation() {
        val target = "https://github.com/owner/repo/blob/fix%2F画面/docs/how%20to.md"
        assertEquals(file, GitLink.shared("Read [$target]")?.location("main", listOf("fix/画面")))
        assertEquals(file, GitLink.shared("请阅读（$target）。")?.location("main", listOf("fix/画面")))
        assertEquals("v2", GitLink.parse("https://raw.githubusercontent.com/owner/repo/refs/tags/v2/docs/how.md")
            ?.location("main")?.ref)
    }

    @Test fun preservesNestedTaskListHierarchy() {
        val blocks = Document.parse("- Parent\n  - [x] Task\n  - [ ] Open", false)
            .blocks.filterIsInstance<Block.Paragraph>()
        assertEquals(listOf("•", "☑", "☐"), blocks.map { it.marker })
        assertEquals(listOf(1, 2, 2), blocks.map { it.indent })
    }

    @Test fun rejectsMalformedAndUnrelatedDestinations() {
        for (url in listOf("a", "owner/b/c", "https://gitlab.com/a/b", "github.com/a/b/commits/main",
            "github.com/a/b/blob/main/secret.txt", "https://github.com.evil.tld/a/b",
            "https://a@github.com/a/b", "https://github.com:9000/a/b", "https://github.com/a/%2Fb",
            "raw.githubusercontent.com/a/b", "github.com/a/b/tree", "github.com/owner/repo/issues/1"))
            assertNull(url, GitLink.parse(url))
    }

    @Test fun relativeResourcesStayAttachedToTheRef() {
        assertEquals(file.copy(path = "assets/my file.png").raw, file.resolve("../../assets/my%20file.png", true))
        assertEquals(file.copy(path = "docs/另一篇.md").web().newBuilder().fragment("一").build(),
            file.resolve("另一篇.md#一"))
        assertEquals(file.copy(path = "icon.svg").raw, file.resolve("/icon.svg", true))
        assertEquals("raw.githubusercontent.com", file.resolve("https://github.com/o/r/blob/main/a.png", true)?.host)
        assertNull(file.resolve("javascript:alert(1)"))
        assertNull(file.resolve("file:///sdcard/name.jpg", true))
        assertNull(file.resolve("content://other/name.jpg", true))
    }

    @Test fun namesAndGroupsFollowReaderOrder() {
        val entries = listOf(Entry("a.txt"), Entry("b.MD"), Entry("c", true), Entry("README.Markdown"))
        assertEquals(entries.reversed(), entries.sortedWith(Entry.order))
    }

    @Test fun indexesRepeatedAndCustomAnchors() {
        val page = Document.parse("# A **Test**!\n\n[link](#a-test)\n\n## A test\n\n<a id='part'></a>\n\n## 你好，世界", false)
        assertEquals(listOf("a-test", "a-test-1", "你好世界"), page.headings.map { it.anchor })
        assertEquals(listOf(0, 2), page.matches("TesT"))
        assertEquals(3, page.anchors["part"])
        assertEquals(3, page.anchors["你好世界"])
        assertTrue(page.matches(" ").isEmpty())
    }

    @Test fun extractsResponsiveArtworkWithoutExecutingHtml() {
        val html = """<div align="center">
            <picture>
                <source media="(prefers-color-scheme: dark)" srcset="night.webp">
                <img src="day.png" width="32%" alt="预览">
            </picture>
            <picture><img src="day2.png" width="32%"></picture>
            <img src="player.png" width="32%">
            <script>ignore me</script>
            </div>"""
        for (dark in listOf(true, false)) {
            val row = Document.parse(html, dark).blocks.single() as Block.Images
            assertTrue(row.centered)
            assertEquals(3, row.items.size)
            assertEquals(if (dark) "night.webp" else "day.png", row.items.first().source)
            assertEquals("预览", row.items.first().alt)
            assertTrue(row.items.all { it.width == "32%" })
        }
    }

    @Test fun preservesGfmCodeAndMathematics() {
        val body = listOf("- [x] Read", "- [ ] Write", "", "a | b", "--|--", "1 | 2",
            "", "```txt", "$$", "```", "", "$$", "x^2", "$$").joinToString("\n")
        val blocks = Document.parse(body, false).blocks
        assertEquals("☑", (blocks[0] as Block.Paragraph).marker)
        assertEquals("☐", (blocks[1] as Block.Paragraph).marker)
        assertEquals("2", (blocks[2] as Block.Table).rows[1][1].text())
        assertEquals("$$", (blocks[3] as Block.Code).text)
        assertEquals("x^2", (blocks[4] as Block.Equation).formula)
    }

    private fun service(headers: Map<String, String> = emptyMap(), respond: (String) -> Pair<Int, String>): GitHub =
        GitHub(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val (code, body) = respond(request.url.toString())
            Response.Builder().code(code).message("test").protocol(Protocol.HTTP_1_1)
                .apply { headers.forEach { (key, value) -> header(key, value) } }
                .request(request).body(body.toResponseBody()).build()
        }.build())

    @Test fun looksUpOnlyAmbiguousRefsAndUsesCanonicalName() = runBlocking {
        val calls = mutableListOf<String>()
        val api = service {
            calls += it
            if ("matching-refs" in it) 200 to """[{"ref":"refs/heads/fix/画面"}]"""
            else 200 to """{"full_name":"owner/repo","default_branch":"main","owner":{"id":55}}"""
        }
        val link = GitLink.parse(file.web().toString().replace("owner/", "OldOwner/"))!!
        val opened = api.open(link) { null }
        assertEquals(file, opened.location)
        assertEquals(55L, opened.repo.ownerId)
        assertEquals(2, calls.size)
        assertTrue(calls.last().endsWith("/repos/owner/repo/git/matching-refs/heads/fix"))
        assertEquals("dev", api.open(GitLink.parse("owner/repo")!!) { "dev" }.location.ref)
        assertEquals(3, calls.size)
    }

    @Test fun differentiatesErrorsAndEmptyRepositories() = runBlocking {
        assertTrue(service { 404 to "Git Repository is empty." }.contents(file.copy(path = "")).isEmpty())
        val cases = listOf(Triple(403, "Rate limit exceeded", Problem.LIMITED),
            Triple(403, "", Problem.FORBIDDEN), Triple(404, "", Problem.MISSING),
            Triple(502, "", Problem.UNAVAILABLE), Triple(200, "not json", Problem.UNAVAILABLE))
        for ((status, message, problem) in cases) {
            val error = runCatching { service { status to message }.contents(file) }.exceptionOrNull()
            assertEquals(problem, (error as GitHubException).problem)
        }
    }

    @Test fun quotaRecoveryTimeUsesOnlyValidGitHubHeaders() = runBlocking {
        suspend fun retry(headers: Map<String, String>): Long? {
            val api = service(headers) { 429 to "" }
            val error = runCatching { api.contents(file) }.exceptionOrNull() as GitHubException
            assertEquals(Problem.LIMITED, error.problem)
            return error.retryAtMillis
        }
        val now = System.currentTimeMillis()
        val reset = now / 1000L + 3600L
        assertEquals(reset * 1000L, retry(mapOf("X-RateLimit-Reset" to "$reset")))
        val after = retry(mapOf("Retry-After" to "60", "X-RateLimit-Reset" to "$reset"))!!
        assertTrue(after in now + 60000L..System.currentTimeMillis() + 60000L)
        assertNull(retry(mapOf("Retry-After" to "-1", "X-RateLimit-Reset" to "1")))
    }

    @Test fun filtersRecursiveIndexAndInformsWhenTruncated() = runBlocking {
        val api = service { 200 to """{"truncated":true,"tree":[
            {"type":"tree","path":"docs.md"},{"type":"blob","path":"src/Logo.svg"},
            {"type":"blob","path":"docs/setup.MD","size":10}]}""" }
        val index = api.documents(file)
        assertTrue(index.truncated)
        assertEquals(listOf(Entry("docs/setup.MD", size = 10)), index.entries)
    }

    @Test fun readsTreeFieldsInAnyOrderAndSkipsUnneededMetadata() = runBlocking {
        val api = service { url ->
            assertTrue(url.endsWith("/git/trees/fix%2F%E7%94%BB%E9%9D%A2?recursive=1"))
            200 to """{"tree":[{"size":null,"path":"docs/手册.markdown","type":"blob"},
                {"path":"images/icon.png","size":2801,"type":"blob"},
                {"path":"README.md","links":{"other":[1,2]},"type":"blob","size":23}],
                "url":"unneeded","truncated":false}"""
        }
        assertEquals(FileIndex(listOf(Entry("README.md", size = 23), Entry("docs/手册.markdown")), false),
            api.documents(file))
    }

    @Test fun aMissingOrBrokenTreeIsNotAnEmptyIndex() = runBlocking {
        for (invalid in listOf("{}", """{"tree":[]}{}""", """{"tree":{}}""", """{"tree":[""")) {
            val api = service { 200 to invalid }
            val error = runCatching { api.documents(file) }.exceptionOrNull()
            assertEquals(Problem.UNAVAILABLE, (error as GitHubException).problem)
        }
        assertTrue(service { 200 to """{"tree":[]}""" }.documents(file).entries.isEmpty())
    }

    @Test fun enforcesFileSizeBeforeConvertingTextAndRemovesUtf8Bom() = runBlocking {
        assertEquals("# 文档", service { 200 to "\uFEFF# 文档" }.markdown(file))
        val huge = service { 200 to "a".repeat(4 * 1024 * 1024 + 1) }
        val error = runCatching { huge.markdown(file) }.exceptionOrNull()
        assertEquals(Problem.TOO_LARGE, (error as GitHubException).problem)
    }
}

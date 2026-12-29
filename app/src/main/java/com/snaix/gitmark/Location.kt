package com.snaix.gitmark

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val ownerPattern = Regex("[a-zA-Z0-9][a-zA-Z0-9-]{0,38}")
private val repoPattern = Regex("[a-zA-Z0-9_.-]{1,100}")
private val pagePattern = Regex("\\.(md|markdown)$", RegexOption.IGNORE_CASE)
private val shareUrl = Regex("https?://(?:(?:www\\.)?github\\.com|raw\\.githubusercontent\\.com)/[^\\s<>]+", RegexOption.IGNORE_CASE)

fun String.isMarkdown() = pagePattern.containsMatchIn(this)

private fun String.validPathPart() = isNotEmpty() && this != "." && this != ".." &&
    none { it.code < 32 || it == '\\' || it == '/' }

fun validRepository(value: String): Boolean {
    val parts = value.split('/')
    return parts.size == 2 && ownerPattern.matches(parts.first()) &&
        repoPattern.matches(parts.last()) && parts.last().validPathPart()
}

data class Repository(val name: String, val defaultBranch: String, val ownerId: Long = 0) {
    val owner get() = name.substringBefore('/')
    val title get() = name.substringAfter('/')
}

fun githubUrl(host: String, vararg parts: String): HttpUrl.Builder =
    HttpUrl.Builder().scheme("https").host(host).apply {
        for (value in parts) if (value.isNotEmpty()) addPathSegments(value)
    }

data class Location(val repo: String, val ref: String, val path: String = "") {
    val name get() = path.substringAfterLast('/')
    val parent get() = path.substringBeforeLast('/', "")
    val raw get() = githubUrl("raw.githubusercontent.com", repo, ref, path).build()

    fun web(folder: Boolean = false) =
        githubUrl("github.com", repo, if (folder) "tree" else "blob", ref, path).build()

    // Resolve relative resources against a virtual root. Extra "../" segments
    // cannot remove the branch or repository from a root README.
    fun resolve(href: String, image: Boolean = false): HttpUrl? {
        val value = href.trim()
        if (value.isEmpty() || '\\' in value) return null
        if (value.startsWith("//") || Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE).containsMatchIn(value)) {
            val url = (if (value.startsWith("//")) "https:$value" else value).toHttpUrlOrNull()
                ?.takeIf { it.username.isEmpty() && it.password.isEmpty() } ?: return null
            val parts = url.pathSegments
            if (image && url.host == "github.com" && parts.size >= 5 && parts[2] in setOf("blob", "raw")) {
                return githubUrl("raw.githubusercontent.com", *(parts.take(2) + parts.drop(3)).toTypedArray()).build()
            }
            return url
        }
        val url = githubUrl("github.com", path).build().resolve(value) ?: return null
        val parts = url.pathSegments.dropLastWhile { it.isEmpty() }
        if (parts.any { !it.validPathPart() }) return null
        val target = copy(path = parts.joinToString("/"))
        val resolved = if (image) target.raw else target.web(folder = url.encodedPath.endsWith('/'))
        return resolved.newBuilder().encodedQuery(url.encodedQuery).fragment(url.fragment).build()
    }
}

enum class Destination { REPOSITORY, FOLDER, DOCUMENT }

data class GitLink(
    val repo: String,
    val destination: Destination,
    val tail: List<String> = emptyList(),
    val anchor: String = "",
) {
    val value get() = tail.joinToString("/")

    fun location(default: String, known: Iterable<String> = emptyList()): Location {
        if (tail.isEmpty()) return Location(repo, default)
        val joined = value
        val ref = known.filter {
            joined.startsWith("$it/") || (destination == Destination.FOLDER && joined == it)
        }.maxByOrNull(String::length) ?: tail.first()
        return Location(repo, ref, tail.drop(ref.count { it == '/' } + 1).joinToString("/"))
    }

    companion object {
        fun parse(input: String): GitLink? {
            val text = input.trim()
            if (text.startsWith('/') || '\\' in text || text.any { it.code < 32 }) return null
            val full = when {
                "://" in text -> text
                text.startsWith("github.com/", true) || text.startsWith("www.github.com/", true) ||
                    text.startsWith("raw.githubusercontent.com/", true) -> "https://$text"
                else -> "https://github.com/$text"
            }
            val url = full.toHttpUrlOrNull() ?: return null
            if (url.host !in setOf("github.com", "www.github.com", "raw.githubusercontent.com") ||
                url.port != HttpUrl.defaultPort(url.scheme) || url.username.isNotEmpty() ||
                url.password.isNotEmpty()) return null
            val segments = url.pathSegments.dropLastWhile { it.isEmpty() }
            if (segments.size < 2 || segments.take(2).any { !it.validPathPart() }) return null
            val raw = url.host == "raw.githubusercontent.com"
            // GitHub links copied from a branch picker can encode the slash in a ref.
            val refIndex = if (raw) 2 else 3
            val parts = segments.flatMapIndexed { index, value ->
                if (index == refIndex) value.split('/') else listOf(value)
            }
            if (parts.any { !it.validPathPart() || '\uFFFD' in it }) return null
            val repo = "${parts[0]}/${parts[1].removeSuffix(".git")}"
            if (!validRepository(repo)) return null
            if (!raw && parts.size == 2) return GitLink(repo, Destination.REPOSITORY, anchor = url.fragment.orEmpty())
            val type = if (raw) "raw" else parts.getOrNull(2)
            var tail = parts.drop(if (raw) 2 else 3)
            if (tail.firstOrNull() == "refs" && tail.getOrNull(1) in setOf("heads", "tags")) tail = tail.drop(2)
            if (tail.isEmpty()) return null
            val target = when {
                type == "tree" -> Destination.FOLDER
                type in setOf("blob", "raw") && tail.size >= 2 && tail.last().isMarkdown() -> Destination.DOCUMENT
                else -> return null
            }
            return GitLink(repo, target, tail, url.fragment.orEmpty())
        }

        fun shared(text: String): GitLink? {
            parse(text)?.let { return it }
            return shareUrl.findAll(text).mapNotNull { match ->
                val candidate = match.value.trimEnd('。', '，', '！', '）', '】', '}', ']', ',', ';', '>', '"')
                val balanced = if (candidate.endsWith(')') && candidate.count { it == '(' } <
                    candidate.count { it == ')' }) candidate.dropLast(1) else candidate
                parse(balanced) ?: parse(balanced.trimEnd('.'))
            }.firstOrNull()
        }
    }
}

data class Entry(val path: String, val folder: Boolean = false, val size: Long? = null, val html: String? = null) {
    val name = path.substringAfterLast('/')
    val markdown = !folder && name.isMarkdown()
    val readme = markdown && name.substringBeforeLast('.').equals("README", ignoreCase = true)
    private val rank = when {
        readme -> 0
        folder -> 1
        markdown -> 2
        else -> 3
    }
    companion object {
        val order = compareBy<Entry> { it.rank }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.path }
    }
}

package com.snaix.gitmark

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class Problem { OFFLINE, TIMEOUT, MISSING, FORBIDDEN, LIMITED, EMPTY, TOO_LARGE, UNAVAILABLE }
class GitHubException(val problem: Problem, val retryAtMillis: Long? = null) : IOException(problem.name)
data class FileIndex(val entries: List<Entry>, val truncated: Boolean)
data class Opened(val repo: Repository, val location: Location)

/** No access token or cookies are attached to public API, raw or image requests. */
class GitHub(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(38, TimeUnit.SECONDS)
        .build(),
) {
    private fun api(repo: String, vararg parts: String) =
        githubUrl("api.github.com", "repos", repo, *parts)

    private suspend fun <T> request(url: HttpUrl, limit: Long = 24L * 1024 * 1024,
                                    decode: (BufferedSource) -> T): T =
        suspendCancellableCoroutine { result ->
            val request = Request.Builder().url(url)
                .header("User-Agent", "GitMark/Android")
                .apply {
                    if (url.host == "api.github.com") header("Accept", "application/vnd.github+json")
                }.build()
            val call = http.newCall(request)
            result.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (result.isActive) result.resumeWith(Result.failure(GitHubException(
                        when (e) {
                            is UnknownHostException -> Problem.OFFLINE
                            is SocketTimeoutException, is java.io.InterruptedIOException -> Problem.TIMEOUT
                            else -> Problem.UNAVAILABLE
                        }
                    )))
                }

                override fun onResponse(call: Call, response: Response) {
                    val parsed = runCatching {
                        response.use { r ->
                            if (!r.isSuccessful) throw failure(r)
                            val body = r.body ?: throw GitHubException(Problem.UNAVAILABLE)
                            if (body.contentLength() > limit) throw GitHubException(Problem.TOO_LARGE)
                            val source = object : ForwardingSource(body.source()) {
                                var remaining = limit
                                override fun read(sink: Buffer, byteCount: Long): Long {
                                    if (!result.isActive) throw IOException("Cancelled")
                                    val count = super.read(sink, minOf(byteCount, remaining + 1))
                                    if (count > remaining) throw GitHubException(Problem.TOO_LARGE)
                                    if (count > 0) remaining -= count
                                    return count
                                }
                            }
                            decode(source.buffer())
                        }
                    }.recoverCatching { error ->
                        when (error) {
                            is GitHubException -> throw error
                            is SocketTimeoutException, is java.io.InterruptedIOException ->
                                throw GitHubException(Problem.TIMEOUT)
                            is IOException, is JSONException, is IllegalArgumentException, is IllegalStateException ->
                                throw GitHubException(Problem.UNAVAILABLE)
                            else -> throw error
                        }
                    }
                    if (result.isActive) result.resumeWith(parsed)
                }
            })
        }

    private fun failure(response: Response): GitHubException {
        val body = response.peekBody(4096).string()
        val problem = when {
            response.code == 429 || (response.code == 403 &&
                (response.header("X-RateLimit-Remaining") == "0" ||
                    response.header("Retry-After") != null || body.contains("rate limit", true))) -> Problem.LIMITED
            response.code == 401 || response.code == 403 -> Problem.FORBIDDEN
            response.code in listOf(404, 409) && body.contains("repository is empty", true) -> Problem.EMPTY
            response.code == 404 -> Problem.MISSING
            else -> Problem.UNAVAILABLE
        }
        if (problem != Problem.LIMITED) return GitHubException(problem)
        val now = System.currentTimeMillis()
        val seconds = response.header("Retry-After")?.toLongOrNull()?.takeIf { it in 1..86400L }
        val reset = response.header("X-RateLimit-Reset")?.toLongOrNull()
            ?.takeIf { it > now / 1000L && it <= now / 1000L + 86400L }
        return GitHubException(problem, seconds?.let { now + it * 1000L } ?: reset?.times(1000L))
    }

    private suspend fun <T> json(url: HttpUrl.Builder, parse: (String) -> T): T =
        request(url.build()) { parse(it.readUtf8()) }

    suspend fun open(link: GitLink, lastBranch: (String) -> String?): Opened {
        val repository = json(api(link.repo)) { text ->
            val obj = JSONObject(text)
            val name = obj.getString("full_name")
            if (!validRepository(name)) throw GitHubException(Problem.UNAVAILABLE)
            Repository(name, obj.getString("default_branch"), obj.optJSONObject("owner")?.optLong("id") ?: 0)
        }
        val saved = lastBranch(repository.name)
        val known = listOfNotNull(repository.defaultBranch, saved).toMutableSet()
        val tail = link.value
        val ambiguous = link.tail.size > if (link.destination == Destination.DOCUMENT) 2 else 1
        if (ambiguous && known.none { tail == it || tail.startsWith("$it/") } &&
            !Regex("[a-fA-F0-9]{40}").matches(link.tail.first())) {
            // Branches can contain '/'. A prefix lookup avoids fetching every page.
            known += json(api(repository.name, "git", "matching-refs", "heads", link.tail.first())) {
                JSONArray(it).objects().map { ref -> ref.getString("ref").removePrefix("refs/heads/") }
            }
        }
        // A fragment on a project URL points into the default branch README.
        val implicit = if (link.anchor.isEmpty()) saved ?: repository.defaultBranch else repository.defaultBranch
        val target = link.location(implicit, known)
        return Opened(repository, target.copy(repo = repository.name))
    }

    suspend fun branches(repo: String, page: Int): List<String> =
        json(api(repo, "branches").addQueryParameter("per_page", "100")
            .addQueryParameter("page", page.toString())) { text ->
            JSONArray(text).objects().map { it.getString("name") }
        }

    suspend fun contents(folder: Location): List<Entry> {
        try {
            return json(api(folder.repo, "contents", folder.path).addQueryParameter("ref", folder.ref)) { text ->
                JSONArray(text).objects().map { obj ->
                    Entry(obj.getString("path"), obj.getString("type") == "dir",
                        if (obj.has("size")) obj.optLong("size") else null,
                        obj.optString("html_url").takeIf(String::isNotEmpty))
                }.sortedWith(Entry.order)
            }
        } catch (error: GitHubException) {
            if (error.problem == Problem.EMPTY && folder.path.isEmpty()) return emptyList()
            throw error
        }
    }

    suspend fun documents(location: Location): FileIndex {
        val url = api(location.repo, "git", "trees").addPathSegment(location.ref)
            .addQueryParameter("recursive", "1").build()
        return request(url) { source ->
            JsonReader(source.inputStream().reader(Charsets.UTF_8)).use { reader ->
                reader.strictness = Strictness.STRICT
                reader.documentIndex()
            }
        }
    }

    suspend fun markdown(location: Location): String =
        request(location.raw, 4L * 1024 * 1024) { it.readUtf8().removePrefix("\uFEFF") }

    suspend fun image(url: HttpUrl): ByteArray = request(url, 12L * 1024 * 1024) { it.readByteArray() }
}

// A recursive response can contain 100,000 entries. Keep just the documents,
// irrespective of the order of the fields or the position of 'truncated'.
private fun JsonReader.documentIndex(): FileIndex {
    var truncated = false
    var hasTree = false
    val entries = mutableListOf<Entry>()
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "truncated" -> truncated = nextBoolean()
            "tree" -> {
                beginArray()
                hasTree = true
                while (hasNext()) {
                    var path = ""
                    var blob = false
                    var size: Long? = null
                    beginObject()
                    while (hasNext()) {
                        when (nextName()) {
                            "path" -> path = nextString()
                            "type" -> blob = nextString() == "blob"
                            "size" -> if (peek() == JsonToken.NULL) nextNull() else size = nextLong()
                            else -> skipValue()
                        }
                    }
                    endObject()
                    if (blob && path.isMarkdown()) entries.add(Entry(path, size = size))
                }
                endArray()
            }
            else -> skipValue()
        }
    }
    endObject()
    require(hasTree && peek() == JsonToken.END_DOCUMENT)
    entries.sortWith(Entry.order)
    return FileIndex(entries, truncated)
}

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

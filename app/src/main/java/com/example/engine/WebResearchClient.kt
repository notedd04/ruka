package com.example.engine

import com.example.ai.GroundingCitation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WebSearchResult(
    val title: String,
    val url: String,
    val snippet: String
)

data class WebPageExtract(
    val title: String,
    val url: String,
    val host: String,
    val description: String,
    val bodyText: String
)

sealed interface WebToolCall {
    data class Search(val query: String) : WebToolCall
    data class ReadUrl(val url: String) : WebToolCall
}

/**
 * Lightweight, SSRF-hardened web search & readable-page extractor usable by EVERY model
 * provider (Pollinations, DeepSeek, OpenRouter, custom OpenAI endpoints, and Gemini).
 */
object WebResearchClient {

    private const val MAX_BODY_BYTES = 512 * 1024 // 512 KB hard cap

    private const val AIO_USER_AGENT = "AIO-Mobile/2.0 (Android; WebResearch)"

    private const val MAX_REDIRECTS = 4

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val URL_REGEX = Regex(
        """https?://[^\s<>"')\]}]+""",
        RegexOption.IGNORE_CASE
    )

    private val EXPLICIT_SEARCH_REGEX = Regex(
        """\b(search the web|search online|search for|look up|google|latest news|current price|today's|right now|recent release|who won|weather in|check online|browse|inspect (this|the) (site|url|page|link)|read (this|the) (site|url|page|link)|fetch (this|the) (site|url|page|link))\b""",
        RegexOption.IGNORE_CASE
    )

    private val TOOL_SEARCH_REGEX = Regex(
        """\[\[\s*WEB_SEARCH\s*:\s*([^\]]{2,200})\s*\]\]""",
        RegexOption.IGNORE_CASE
    )

    private val TOOL_READ_URL_REGEX = Regex(
        """\[\[\s*READ_URL\s*:\s*(https?://[^\s\]]{4,400})\s*\]\]""",
        RegexOption.IGNORE_CASE
    )

    fun extractUrlsFromPrompt(text: String): List<String> =
        URL_REGEX.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', '!', '?') }
            .filter { isSafePublicUrl(it) }
            .distinct()
            .take(3)
            .toList()

    fun shouldAutoSearch(prompt: String, searchGroundingEnabled: Boolean): Boolean {
        val clean = prompt.trim()
        if (clean.length < 4) return false
        if (EXPLICIT_SEARCH_REGEX.containsMatchIn(clean)) return true
        if (!searchGroundingEnabled) return false
        // Avoid wasting a web search on pure iterative code edit commands
        val lower = clean.lowercase()
        val pureCodeCommand = lower.startsWith("fix ") ||
            lower.startsWith("add weapons") ||
            lower.startsWith("make it ") ||
            lower.startsWith("change the color") ||
            lower.startsWith("revise your last creation")
        return !pureCodeCommand && clean.length in 6..420
    }

    fun extractAgentToolCalls(modelOutput: String): List<WebToolCall> {
        val out = mutableListOf<WebToolCall>()
        TOOL_SEARCH_REGEX.findAll(modelOutput).take(2).forEach { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank()) out += WebToolCall.Search(q)
        }
        TOOL_READ_URL_REGEX.findAll(modelOutput).take(2).forEach { m ->
            val u = m.groupValues[1].trim()
            if (isSafePublicUrl(u)) out += WebToolCall.ReadUrl(u)
        }
        return out
    }

    fun stripAgentToolCalls(text: String): String =
        text.replace(TOOL_SEARCH_REGEX, "")
            .replace(TOOL_READ_URL_REGEX, "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    /** Pure lexical SSRF gate suitable for JVM unit tests and pre-request validation. */
    fun isSafePublicUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host?.trim()?.lowercase()?.trim('[', ']') ?: return false
        if (host.isBlank()) return false
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host == "metadata.google.internal" ||
            host == "metadata"
        ) {
            return false
        }
        // Reject raw private/loopback IPv4 literals
        val ipv4Match = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(host)
        if (ipv4Match != null) {
            val parts = ipv4Match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (parts.size != 4 || parts.any { it !in 0..255 }) return false
            val (a, b, _, _) = parts
            if (a == 0 || a == 10 || a == 127) return false
            if (a == 169 && b == 254) return false
            if (a == 172 && b in 16..31) return false
            if (a == 192 && b == 168) return false
            if (a == 100 && b in 64..127) return false
            if (a >= 224) return false
        }
        // Reject raw IPv6 private/loopback/link-local literals
        if (host.contains(':')) {
            if (host == "::" || host == "::1" || host.startsWith("fe80:") ||
                host.startsWith("fc") || host.startsWith("fd") || host.startsWith("::ffff:127.") ||
                host.startsWith("::ffff:10.") || host.startsWith("::ffff:192.168.") ||
                host.startsWith("::ffff:169.254.")
            ) {
                return false
            }
        }
        return true
    }

    private fun isSafeResolvedHost(host: String): Boolean = runCatching {
        val addresses = InetAddress.getAllByName(host)
        if (addresses.isEmpty()) return false
        addresses.all { addr ->
            !addr.isAnyLocalAddress &&
                !addr.isLoopbackAddress &&
                !addr.isLinkLocalAddress &&
                !addr.isSiteLocalAddress &&
                !addr.isMulticastAddress &&
                when (addr) {
                    is Inet4Address -> {
                        val b0 = addr.address[0].toInt() and 0xFF
                        val b1 = addr.address[1].toInt() and 0xFF
                        !(b0 == 100 && b1 in 64..127) && !(b0 == 169 && b1 == 254) && b0 != 0
                    }
                    is Inet6Address -> {
                        val b0 = addr.address[0].toInt() and 0xFF
                        (b0 and 0xFE) != 0xFC // reject fc00::/7 unique local
                    }
                    else -> false
                }
        }
    }.getOrDefault(false)

    suspend fun searchWeb(query: String, maxResults: Int = 5): List<WebSearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim().take(200)
        if (clean.isBlank()) return@withContext emptyList()
        val limit = maxResults.coerceIn(1, 8)

        val ddg = runCatching { searchDuckDuckGoHtml(clean, limit) }.getOrElse { emptyList() }
        if (ddg.isNotEmpty()) return@withContext ddg

        runCatching { searchWikipedia(clean, limit) }.getOrElse { emptyList() }
    }

    private fun searchDuckDuckGoHtml(query: String, limit: Int): List<WebSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://html.duckduckgo.com/html/?q=$encoded")
            .header("User-Agent", AIO_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        val html = executeBounded(req) ?: return emptyList()
        val linkRegex = Regex(
            """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>([\s\S]*?)</a>""",
            RegexOption.IGNORE_CASE
        )
        val snippetRegex = Regex(
            """<(?:a|div)[^>]*class="[^"]*result__snippet[^"]*"[^>]*>([\s\S]*?)</(?:a|div)>""",
            RegexOption.IGNORE_CASE
        )

        val links = linkRegex.findAll(html).toList()
        val snippets = snippetRegex.findAll(html).toList()
        val results = mutableListOf<WebSearchResult>()
        for (i in links.indices) {
            if (results.size >= limit) break
            val rawHref = unescapeHtml(links[i].groupValues[1].trim())
            val resolvedUrl = unwrapDuckDuckGoUrl(rawHref)
            if (!isSafePublicUrl(resolvedUrl)) continue
            val title = stripTags(links[i].groupValues[2]).trim()
            if (title.isBlank()) continue
            val snippet = snippets.getOrNull(i)?.groupValues?.getOrNull(1)
                ?.let { stripTags(it).trim() }
                .orEmpty()
                .take(260)
            results += WebSearchResult(title = title.take(140), url = resolvedUrl, snippet = snippet)
        }
        return results
    }

    private fun unwrapDuckDuckGoUrl(rawHref: String): String {
        val normalized = when {
            rawHref.startsWith("//") -> "https:$rawHref"
            rawHref.startsWith("/") -> "https://duckduckgo.com$rawHref"
            else -> rawHref
        }
        val uddg = Regex("""[?&]uddg=([^&]+)""").find(normalized)?.groupValues?.getOrNull(1)
        return if (!uddg.isNullOrBlank()) {
            runCatching { URLDecoder.decode(uddg, "UTF-8") }.getOrDefault(normalized)
        } else {
            normalized
        }
    }

    private fun searchWikipedia(query: String, limit: Int): List<WebSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = Request.Builder()
            .url("https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&utf8=1&srlimit=$limit&srsearch=$encoded")
            .header("User-Agent", "AIO-Mobile/2.0 (Android web research helper)")
            .header("Accept", "application/json")
            .build()
        val raw = executeBounded(req) ?: return emptyList()
        val arr = JSONObject(raw).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
        val out = mutableListOf<WebSearchResult>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val title = item.optString("title", "").trim()
            if (title.isBlank()) continue
            val slug = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
            val snippet = stripTags(item.optString("snippet", "")).trim().take(260)
            out += WebSearchResult(
                title = title,
                url = "https://en.wikipedia.org/wiki/$slug",
                snippet = snippet
            )
        }
        return out
    }

    suspend fun fetchAndReadUrl(url: String, maxChars: Int = 4_200): WebPageExtract? = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!isSafePublicUrl(cleanUrl)) return@withContext null
        val host = runCatching { URI(cleanUrl).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isBlank() || !isSafeResolvedHost(host)) return@withContext null

        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", AIO_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,text/plain,application/json;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()

        val raw = executeBounded(req) ?: return@withContext null
        extractReadableHtml(raw, cleanUrl, host, maxChars)
    }

    /** Exposed for unit testing & offline HTML readability extraction. */
    fun extractReadableHtml(rawHtml: String, url: String, host: String, maxChars: Int = 4_200): WebPageExtract {
        val looksLikeHtml = rawHtml.contains("<html", true) ||
            rawHtml.contains("<body", true) ||
            rawHtml.contains("<p", true) ||
            rawHtml.contains("<div", true)

        if (!looksLikeHtml) {
            return WebPageExtract(
                title = host.ifBlank { url },
                url = url,
                host = host,
                description = "",
                bodyText = rawHtml.replace(Regex("[ \t]+"), " ").trim().take(maxChars)
            )
        }

        val title = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
            .find(rawHtml)?.groupValues?.getOrNull(1)
            ?.let { stripTags(it).trim() }
            .orEmpty()
            .ifBlank { host.ifBlank { url } }
            .take(140)

        val description = Regex(
            """<meta[^>]*name=["'](?:description|og:description)["'][^>]*content=["']([^"']+)["']""",
            RegexOption.IGNORE_CASE
        ).find(rawHtml)?.groupValues?.getOrNull(1)
            ?.let { unescapeHtml(it).trim() }
            .orEmpty()
            .take(280)

        val withoutNoise = rawHtml
            .replace(Regex("""<!--[\s\S]*?-->"""), " ")
            .replace(Regex("""<(script|style|noscript|svg|iframe|nav|footer|aside|form)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""</?(?:p|div|section|article|main|h[1-6]|li|tr|br|hr|blockquote|pre)[^>]*>""", RegexOption.IGNORE_CASE), "\n")

        val plain = stripTags(withoutNoise)
            .lines()
            .map { it.replace(Regex("[ \t\u00A0]+"), " ").trim() }
            .filter { it.length >= 2 }
            .distinct()
            .joinToString("\n")
            .take(maxChars)

        return WebPageExtract(
            title = title,
            url = url,
            host = host,
            description = description,
            bodyText = plain
        )
    }

    fun formatResearchContext(
        searchResults: List<WebSearchResult>,
        pages: List<WebPageExtract>,
        maxTotalChars: Int = 5_500
    ): Pair<String, List<GroundingCitation>> {
        val citations = linkedMapOf<String, GroundingCitation>()
        val sb = StringBuilder()
        if (searchResults.isNotEmpty()) {
            sb.append("[LIVE WEB SEARCH RESULTS]\n")
            searchResults.forEachIndexed { idx, r ->
                citations.putIfAbsent(r.url, GroundingCitation(title = r.title, url = r.url))
                sb.append("${idx + 1}. ${r.title} — ${r.url}\n")
                if (r.snippet.isNotBlank()) sb.append("   ${r.snippet}\n")
            }
            sb.append("\n")
        }
        if (pages.isNotEmpty()) {
            sb.append("[FETCHED WEB PAGE CONTENT]\n")
            pages.forEach { p ->
                citations.putIfAbsent(p.url, GroundingCitation(title = p.title, url = p.url))
                sb.append("### ${p.title} (${p.url})\n")
                if (p.description.isNotBlank()) sb.append("Summary: ${p.description}\n")
                sb.append(p.bodyText.take(2_400)).append("\n\n")
            }
        }
        return sb.toString().trim().take(maxTotalChars) to citations.values.toList()
    }

    /** Exposed for unit tests: verifies redirect Location resolves to a public host. */
    fun resolveSafeRedirectUrl(baseUrl: String, locationHeader: String?): String? {
        val rawLoc = locationHeader?.trim().orEmpty()
        if (rawLoc.isEmpty()) return null
        val resolved = runCatching { URI(baseUrl).resolve(rawLoc).toString() }.getOrNull() ?: return null
        return resolved.takeIf { isSafePublicUrl(it) }
    }

    private fun executeBounded(req: Request): String? = runCatching {
        var currentReq = req
        for (hop in 0..MAX_REDIRECTS) {
            val currentUrl = currentReq.url.toString()
            val currentHost = currentReq.url.host.lowercase()
            if (!isSafePublicUrl(currentUrl) || !isSafeResolvedHost(currentHost)) {
                return@runCatching null
            }
            client.newCall(currentReq).execute().use { resp ->
                if (resp.code in 300..399) {
                    val loc = resp.header("Location")
                    val nextUrl = resolveSafeRedirectUrl(currentUrl, loc) ?: return@runCatching null
                    val nextHost = runCatching { URI(nextUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                    if (nextHost.isBlank() || !isSafeResolvedHost(nextHost)) return@runCatching null
                    currentReq = currentReq.newBuilder().url(nextUrl).build()
                    return@use
                }
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body ?: return@runCatching null
                val stream = body.byteStream()
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (total < MAX_BODY_BYTES) {
                    val read = stream.read(buffer, 0, minOf(buffer.size, MAX_BODY_BYTES - total))
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
                return@runCatching out.toString("UTF-8")
            }
        }
        null
    }.getOrNull()

    private fun stripTags(html: String): String =
        unescapeHtml(html.replace(Regex("""<[^>]+>"""), " "))
            .replace(Regex("""[ \t]+"""), " ")

    private fun unescapeHtml(text: String): String =
        text.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("""&#(\d+);""")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
            .replace(Regex("""&#x([0-9a-fA-F]+);""")) { m ->
                m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
            }
}

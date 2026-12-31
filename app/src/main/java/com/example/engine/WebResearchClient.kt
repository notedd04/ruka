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

data class WebFetchOutcome(
    val url: String,
    val extract: WebPageExtract? = null,
    val failureReason: String? = null,
    val statusCode: Int = 0
) {
    val isSuccess: Boolean get() = extract != null && failureReason == null
}

sealed interface WebToolCall {
    data class Search(val query: String) : WebToolCall
    data class ReadUrl(val url: String) : WebToolCall
}

/**
 * Lightweight, SSRF-hardened web search & readable-page extractor usable by EVERY model
 * provider (Pollinations, DeepSeek, OpenRouter, custom OpenAI endpoints, and Gemini).
 */
object WebResearchClient {

    private const val MAX_BODY_BYTES = 1024 * 1024 // 1 MB cap

    private const val BROWSER_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"

    private const val MAX_REDIRECTS = 4

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val FULL_URL_REGEX = Regex(
        """https?://[^\s<>"')\]}]+""",
        RegexOption.IGNORE_CASE
    )

    private val BARE_DOMAIN_REGEX = Regex(
        """(?<![@\w/.:-])((?:www\.)?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+(?::\d{2,5})?(?:/[^\s<>"')\]}]*)?)""",
        RegexOption.IGNORE_CASE
    )

    private val FILE_EXT_TLD_EXCLUSIONS = setOf(
        "html", "htm", "css", "js", "mjs", "cjs", "ts", "tsx", "jsx",
        "kt", "kts", "java", "py", "json", "xml", "md", "txt", "png",
        "jpg", "jpeg", "webp", "svg", "gif", "mp3", "wav", "m4a", "ogg",
        "apk", "aab", "zip", "tar", "gz", "gradle", "properties", "yml",
        "yaml", "aio", "log", "sh", "bat", "ps1", "c", "cpp", "h", "rs",
        "go", "php", "rb", "sql", "csv", "pdf", "doc", "docx"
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
        """\[\[\s*READ_URL\s*:\s*([^\s\]]{4,400})\s*\]\]""",
        RegexOption.IGNORE_CASE
    )

    /** Normalizes bare domains and `www.` links (e.g., `github.com/org/repo`) to `https://...` when safe. */
    fun normalizeCandidateUrl(raw: String): String? {
        var trimmed = raw.trim().trim('<', '>', '"', '\'')
            .trimEnd('.', ',', ';', '!', '?')
        // Balance trailing ')' only if unmatched
        while (trimmed.endsWith(')') && trimmed.count { it == '(' } < trimmed.count { it == ')' }) {
            trimmed = trimmed.dropLast(1).trimEnd('.', ',', ';', '!', '?')
        }
        if (trimmed.isBlank() || trimmed.contains('@') && !trimmed.contains("://")) return null
        val lower = trimmed.lowercase()
        val withScheme = when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            lower.startsWith("//") -> "https:$trimmed"
            lower.contains("://") -> return null
            else -> {
                val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
                val tld = hostPart.substringAfterLast('.', "").lowercase()
                val hasPath = trimmed.contains('/')
                val isWww = lower.startsWith("www.")
                if (tld.length < 2 || tld.all { it.isDigit() }) return null
                if (!isWww && !hasPath && tld in FILE_EXT_TLD_EXCLUSIONS) return null
                if (!hasPath && tld !in setOf("com", "org", "net", "io", "ai", "dev", "app", "co", "edu", "gov", "me", "tv", "gg", "xyz", "info", "biz", "uk", "de", "fr", "jp", "ca", "au", "in", "sh", "to", "ly", "fm", "so", "us", "ca", "eu", "ru", "cn", "br", "nl", "se", "no", "ch", "it", "es", "pl", "kr", "tw", "hk", "sg", "nz", "za") && !isWww) {
                    // Reject ambiguous foo.bar unless it has a path or www. or well-known TLD
                    if (hostPart.count { it == '.' } < 2) return null
                }
                "https://$trimmed"
            }
        }
        return withScheme.takeIf { isSafePublicUrl(it) }
    }

    fun extractUrlsFromPrompt(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val found = linkedSetOf<String>()
        val occupiedRanges = mutableListOf<IntRange>()
        FULL_URL_REGEX.findAll(text).forEach { m ->
            occupiedRanges += m.range
            normalizeCandidateUrl(m.value)?.let { found += it }
        }
        BARE_DOMAIN_REGEX.findAll(text).forEach { m ->
            val overlap = occupiedRanges.any { r -> m.range.first <= r.last && m.range.last >= r.first }
            if (!overlap) {
                normalizeCandidateUrl(m.groupValues[1])?.let { found += it }
            }
        }
        return found.take(3).toList()
    }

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
            normalizeCandidateUrl(m.groupValues[1])?.let { out += WebToolCall.ReadUrl(it) }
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

        val ddgHtml = runCatching { searchDuckDuckGoHtml(clean, limit) }.getOrElse { emptyList() }
        if (ddgHtml.isNotEmpty()) return@withContext ddgHtml

        val ddgLite = runCatching { searchDuckDuckGoLite(clean, limit) }.getOrElse { emptyList() }
        if (ddgLite.isNotEmpty()) return@withContext ddgLite

        runCatching { searchWikipedia(clean, limit) }.getOrElse { emptyList() }
    }

    private fun buildBrowserRequest(url: String, accept: String): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", accept)
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Upgrade-Insecure-Requests", "1")
            .build()

    private fun searchDuckDuckGoHtml(query: String, limit: Int): List<WebSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = buildBrowserRequest(
            "https://html.duckduckgo.com/html/?q=$encoded",
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        )
        val res = executeBoundedDetailed(req)
        val html = res.body ?: return emptyList()
        if (looksLikeBotChallenge(html)) return emptyList()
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

    private fun searchDuckDuckGoLite(query: String, limit: Int): List<WebSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val req = buildBrowserRequest(
            "https://lite.duckduckgo.com/lite/?q=$encoded",
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        )
        val html = executeBoundedDetailed(req).body ?: return emptyList()
        if (looksLikeBotChallenge(html)) return emptyList()
        val linkRegex = Regex(
            """<a[^>]*class=["'][^"']*result-link[^"']*["'][^>]*href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
            RegexOption.IGNORE_CASE
        )
        val snippetRegex = Regex(
            """<td[^>]*class=["'][^"']*result-snippet[^"']*["'][^>]*>([\s\S]*?)</td>""",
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

    private fun looksLikeBotChallenge(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("anomaly-modal") ||
            lower.contains("cf-browser-verification") ||
            lower.contains("just a moment...") ||
            lower.contains("enable javascript and cookies to continue") ||
            lower.contains("attention required! | cloudflare") ||
            (lower.contains("captcha") && lower.contains("verify you are human"))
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
            .header("User-Agent", BROWSER_USER_AGENT)
            .header("Accept", "application/json")
            .build()
        val raw = executeBoundedDetailed(req).body ?: return emptyList()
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

    suspend fun fetchUrlDetailed(url: String, maxChars: Int = 4_200): WebFetchOutcome = withContext(Dispatchers.IO) {
        val normalized = normalizeCandidateUrl(url)
            ?: return@withContext WebFetchOutcome(
                url = url.trim(),
                failureReason = "Invalid or restricted URL (must be a public http/https address)."
            )
        val host = runCatching { URI(normalized).host?.lowercase().orEmpty() }.getOrDefault("")
        if (host.isBlank() || !isSafeResolvedHost(host)) {
            return@withContext WebFetchOutcome(
                url = normalized,
                failureReason = "Host could not be safely resolved or points to a private network."
            )
        }

        val req = buildBrowserRequest(
            normalized,
            "text/html,application/xhtml+xml,text/plain,application/json;q=0.9,*/*;q=0.8"
        )
        val res = executeBoundedDetailed(req)
        val raw = res.body
        if (raw == null) {
            return@withContext WebFetchOutcome(
                url = res.finalUrl.ifBlank { normalized },
                failureReason = res.errorReason ?: "Could not fetch page.",
                statusCode = res.statusCode
            )
        }
        if (looksLikeBotChallenge(raw)) {
            return@withContext WebFetchOutcome(
                url = res.finalUrl.ifBlank { normalized },
                failureReason = "Blocked by site anti-bot / Cloudflare verification.",
                statusCode = res.statusCode
            )
        }
        val extract = extractReadableHtml(raw, res.finalUrl.ifBlank { normalized }, host, maxChars)
        if (extract.bodyText.isBlank() && extract.description.isBlank()) {
            val isJsApp = raw.contains("<script", ignoreCase = true) && raw.contains("root", ignoreCase = true)
            return@withContext WebFetchOutcome(
                url = extract.url,
                failureReason = if (isJsApp) {
                    "Page requires client-side JavaScript rendering and returned no readable static text."
                } else {
                    "Page returned empty readable text."
                },
                statusCode = res.statusCode
            )
        }
        WebFetchOutcome(
            url = extract.url,
            extract = extract,
            statusCode = res.statusCode
        )
    }

    suspend fun fetchAndReadUrl(url: String, maxChars: Int = 4_200): WebPageExtract? =
        fetchUrlDetailed(url, maxChars).extract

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
        maxTotalChars: Int = 5_500,
        failedLinks: List<WebFetchOutcome> = emptyList()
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
        if (failedLinks.isNotEmpty()) {
            sb.append("[FETCH_FAILED LINKS — REPORT HONESTLY TO USER]\n")
            failedLinks.forEach { f ->
                val reason = f.failureReason ?: "Request failed"
                sb.append("- ${f.url}: $reason (do NOT guess or fabricate page contents)\n")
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

    private data class BoundedHttpResult(
        val body: String? = null,
        val statusCode: Int = 0,
        val finalUrl: String = "",
        val errorReason: String? = null
    )

    private fun executeBoundedDetailed(req: Request): BoundedHttpResult {
        return try {
            var currentReq = req
            for (hop in 0..MAX_REDIRECTS) {
                val currentUrl = currentReq.url.toString()
                val currentHost = currentReq.url.host.lowercase()
                if (!isSafePublicUrl(currentUrl) || !isSafeResolvedHost(currentHost)) {
                    return BoundedHttpResult(finalUrl = currentUrl, errorReason = "Restricted or unresolvable host.")
                }
                client.newCall(currentReq).execute().use { resp ->
                    if (resp.code in 300..399) {
                        val loc = resp.header("Location")
                        val nextUrl = resolveSafeRedirectUrl(currentUrl, loc)
                            ?: return BoundedHttpResult(statusCode = resp.code, finalUrl = currentUrl, errorReason = "Unsafe or invalid redirect target.")
                        val nextHost = runCatching { URI(nextUrl).host?.lowercase().orEmpty() }.getOrDefault("")
                        if (nextHost.isBlank() || !isSafeResolvedHost(nextHost)) {
                            return BoundedHttpResult(statusCode = resp.code, finalUrl = currentUrl, errorReason = "Redirect resolves to private/restricted host.")
                        }
                        currentReq = currentReq.newBuilder().url(nextUrl).build()
                        return@use
                    }
                    if (!resp.isSuccessful) {
                        val errMsg = when (resp.code) {
                            401, 403 -> "Access blocked by site or Cloudflare (HTTP ${resp.code})."
                            404 -> "Page not found (HTTP 404)."
                            429 -> "Rate limited by target server (HTTP 429)."
                            in 500..599 -> "Target server error (HTTP ${resp.code})."
                            else -> "HTTP error ${resp.code}."
                        }
                        return BoundedHttpResult(statusCode = resp.code, finalUrl = currentUrl, errorReason = errMsg)
                    }
                    val body = resp.body
                        ?: return BoundedHttpResult(statusCode = resp.code, finalUrl = currentUrl, errorReason = "Empty HTTP body.")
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
                    return BoundedHttpResult(body = out.toString("UTF-8"), statusCode = resp.code, finalUrl = currentUrl)
                }
            }
            BoundedHttpResult(finalUrl = currentReq.url.toString(), errorReason = "Too many redirects.")
        } catch (t: Throwable) {
            val msg = t.message?.take(120) ?: t::class.java.simpleName
            val friendly = when {
                t is java.net.SocketTimeoutException -> "Timed out waiting for site response."
                t is java.net.UnknownHostException -> "Domain could not be resolved (DNS lookup failed)."
                else -> "Network error ($msg)."
            }
            BoundedHttpResult(finalUrl = req.url.toString(), errorReason = friendly)
        }
    }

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

package com.example.engine

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory store for HTTP headers (Referer, Cookie, User-Agent)
 * captured from the in-app WebView when opening online video streams, plus
 * media URL heuristics and ad-stream filtering.
 */
object StreamHeaderStore {

    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

    private val headersByUrl = ConcurrentHashMap<String, Map<String, String>>()

    private val AD_KEYWORDS = listOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google",
        "pagead2.",
        "/pagead/",
        "imasdk.googleapis",
        "/vast",
        "vast.xml",
        "/vmap",
        "preroll",
        "midroll",
        "adsystem",
        "adserver",
        "adsrvr",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "exoclick",
        "popads",
        "juicyads",
        "trafficjunky",
        "rubiconproject",
        "pubmatic",
        "openx.net",
        "criteo",
        "/ads/",
        "/ad_break",
        "ad_tag="
    )

    fun putHeaders(url: String, headers: Map<String, String>) {
        if (url.isBlank() || headers.isEmpty()) return
        val clean = headers.filterKeys { it.isNotBlank() }.filterValues { it.isNotBlank() }
        if (clean.isNotEmpty()) {
            headersByUrl[url] = clean
        }
    }

    fun getHeaders(url: String): Map<String, String> {
        val stored = headersByUrl[url]
        val base = LinkedHashMap<String, String>()
        base["User-Agent"] = DEFAULT_USER_AGENT
        if (stored != null) {
            base.putAll(stored)
        }
        return base
    }

    fun isLikelyAdUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return AD_KEYWORDS.any { keyword -> lower.contains(keyword) }
    }

    fun isLikelyVideoStreamUrl(url: String, mimeHint: String? = null): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return false
        }

        if (isLikelyAdUrl(trimmed)) return false

        val lower = trimmed.lowercase(Locale.US)
        val pathPart = lower.substringBefore('?').substringBefore('#')

        val ignoredExts = listOf(
            ".js", ".css", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg",
            ".ico", ".woff", ".woff2", ".ttf", ".json", ".xml", ".html", ".htm", ".vtt", ".srt"
        )
        if (ignoredExts.any { pathPart.endsWith(it) }) return false

        if (pathPart.endsWith(".ts") || pathPart.endsWith(".m4s")) return false

        val videoExts = listOf(".mp4", ".m3u8", ".mpd", ".webm", ".mkv", ".mov", ".m4v")
        if (videoExts.any { pathPart.endsWith(it) }) return true

        if (mimeHint != null && mimeHint.lowercase(Locale.US).startsWith("video/")) return true

        if (lower.contains(".mp4?") || lower.contains(".m3u8?") || lower.contains(".mpd?") ||
            lower.contains(".webm?") || lower.contains("mime=video") ||
            lower.contains("type=video")
        ) {
            return true
        }

        return false
    }

    fun isHlsUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        val path = lower.substringBefore('?').substringBefore('#')
        return path.endsWith(".m3u8") || lower.contains(".m3u8?") || lower.contains("format=m3u8")
    }
}

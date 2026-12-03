package com.ardy.zerotrace

import android.util.Patterns
import java.net.URLEncoder

enum class SearchEngine(
    val displayName: String,
    val badgeText: String,
    val searchTemplate: String,
    val homeUrl: String
) {
    GOOGLE(
        displayName = "Google",
        badgeText = "G",
        searchTemplate = "https://www.google.com/search?q=",
        homeUrl = "https://www.google.com"
    ),
    DUCKDUCKGO(
        displayName = "DuckDuckGo",
        badgeText = "DDG",
        searchTemplate = "https://duckduckgo.com/?q=",
        homeUrl = "https://duckduckgo.com"
    );

    fun next(): SearchEngine {
        return if (this == GOOGLE) DUCKDUCKGO else GOOGLE
    }

    companion object {
        fun resolveInput(rawInput: String, engine: SearchEngine): String {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return ""

            val lower = trimmed.lowercase()
            if (lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("about:") ||
                lower.startsWith("file://")
            ) {
                return PrivacyCleaner.stripTrackingParams(trimmed)
            }

            if (!trimmed.contains(" ") && trimmed.contains(".")) {
                val isLocal = lower.startsWith("localhost") ||
                    lower.startsWith("127.") ||
                    lower.startsWith("192.168.") ||
                    lower.startsWith("10.")
                val prefix = if (isLocal) "http://" else "https://"
                val candidate = prefix + trimmed
                if (Patterns.WEB_URL.matcher(candidate).matches() || isLocal) {
                    return PrivacyCleaner.stripTrackingParams(candidate)
                }
            }

            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            return engine.searchTemplate + encoded
        }
    }
}

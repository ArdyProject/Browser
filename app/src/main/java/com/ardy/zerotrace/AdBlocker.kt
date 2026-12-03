package com.ardy.zerotrace

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicInteger

object AdBlocker {

    private val blockedHosts = HashSet<String>(512)
    private val blockedCounter = AtomicInteger(0)

    @Volatile
    var isEnabled: Boolean = true

    fun init(context: Context) {
        if (blockedHosts.isNotEmpty()) return
        try {
            context.assets.open("adblock_hosts.txt").use { input ->
                BufferedReader(InputStreamReader(input)).useLines { lines ->
                    lines.map { it.trim().lowercase() }
                        .filter { it.isNotEmpty() && !it.startsWith("#") }
                        .forEach { blockedHosts.add(it) }
                }
            }
        } catch (_: Exception) {
        }
    }

    fun isAdRequest(url: String?): Boolean {
        if (!isEnabled || url.isNullOrBlank()) return false
        val host = try {
            Uri.parse(url).host?.lowercase()
        } catch (_: Exception) {
            null
        } ?: return false

        var candidate = host
        while (candidate.contains(".")) {
            if (blockedHosts.contains(candidate)) {
                blockedCounter.incrementAndGet()
                return true
            }
            val dotIndex = candidate.indexOf('.')
            if (dotIndex == -1 || dotIndex + 1 >= candidate.length) break
            candidate = candidate.substring(dotIndex + 1)
        }
        return false
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    fun getBlockedCount(): Int = blockedCounter.get()

    fun resetCounter() {
        blockedCounter.set(0)
    }

    const val COSMETIC_FILTER_JS = """
        (function() {
            try {
                var styleId = 'zerotrace-adblock-css';
                if (!document.getElementById(styleId)) {
                    var style = document.createElement('style');
                    style.id = styleId;
                    style.innerHTML = 'ins.adsbygoogle, [id^="google_ads_"], [id^="div-gpt-ad"], .adsbygoogle, .ad-banner, .ad-container, .popup-ad, iframe[src*="doubleclick"], iframe[src*="googlesyndication"] { display: none !important; height: 0 !important; visibility: hidden !important; }';
                    (document.head || document.documentElement).appendChild(style);
                }
            } catch(e) {}
        })();
    """
}

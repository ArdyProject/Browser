package com.ardy.zerotrace

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import java.io.File

object PrivacyCleaner {

    private val TRACKING_PARAMS = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content",
        "utm_id", "fbclid", "gclid", "dclid", "yclid", "msclkid", "mc_eid",
        "igshid", "si", "ref_src", "ref_url", "_hsenc", "_hsmi"
    )

    fun wipeAll(context: Context, webView: WebView?) {
        try {
            webView?.apply {
                stopLoading()
                clearHistory()
                clearCache(true)
                clearFormData()
                clearSslPreferences()
                loadUrl("about:blank")
            }
        } catch (_: Exception) {
        }

        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies(null)
            cookieManager.flush()
        } catch (_: Exception) {
        }

        try {
            WebStorage.getInstance().deleteAllData()
        } catch (_: Exception) {
        }

        try {
            val db = WebViewDatabase.getInstance(context)
            db.clearFormData()
            db.clearHttpAuthUsernamePassword()
        } catch (_: Exception) {
        }

        try {
            deleteDirContents(context.cacheDir)
            context.externalCacheDir?.let { deleteDirContents(it) }
            val webViewDir = File(context.applicationInfo.dataDir, "app_webview")
            if (webViewDir.exists()) {
                deleteDirContents(webViewDir)
            }
        } catch (_: Exception) {
        }
    }

    fun stripTrackingParams(rawUrl: String): String {
        return try {
            val uri = Uri.parse(rawUrl)
            val scheme = uri.scheme?.lowercase() ?: return rawUrl
            if (scheme != "http" && scheme != "https") return rawUrl
            val queryNames = uri.queryParameterNames
            if (queryNames.isNullOrEmpty()) return rawUrl

            val hasTracking = queryNames.any { it.lowercase() in TRACKING_PARAMS }
            if (!hasTracking) return rawUrl

            val builder = uri.buildUpon().clearQuery()
            for (param in queryNames) {
                if (param.lowercase() !in TRACKING_PARAMS) {
                    for (value in uri.getQueryParameters(param)) {
                        builder.appendQueryParameter(param, value)
                    }
                }
            }
            builder.build().toString()
        } catch (_: Exception) {
            rawUrl
        }
    }

    private fun deleteDirContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                deleteDirContents(child)
            }
            child.delete()
        }
    }
}

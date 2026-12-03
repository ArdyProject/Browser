package com.ardy.zerotrace

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.webkit.WebView
import android.widget.Toast
import com.ardy.zerotrace.databinding.BottomSheetContextMenuBinding
import com.ardy.zerotrace.databinding.ItemContextActionBinding
import com.google.android.material.bottomsheet.BottomSheetDialog

object ContextMenuHelper {

    data class Callbacks(
        val onOpenUrl: (String) -> Unit,
        val onDownloadUrl: (url: String, mimeType: String?) -> Unit
    )

    private data class ActionItem(
        val iconRes: Int,
        val label: String,
        val onClick: () -> Unit
    )

    fun attach(webView: WebView, callbacks: Callbacks) {
        webView.setOnLongClickListener { view ->
            val hitResult = webView.hitTestResult ?: return@setOnLongClickListener false
            val type = hitResult.type
            val extra = hitResult.extra

            when (type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    resolveAnchorAndShow(webView, type, extra, callbacks)
                    true
                }

                WebView.HitTestResult.IMAGE_TYPE -> {
                    if (extra.isNullOrBlank()) return@setOnLongClickListener false
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    showSheet(
                        context = webView.context,
                        badge = "GAMBAR",
                        primaryTarget = formatTargetDisplay(extra),
                        secondaryTarget = null,
                        actions = buildImageActions(webView.context, extra, callbacks)
                    )
                    true
                }

                WebView.HitTestResult.PHONE_TYPE -> {
                    if (extra.isNullOrBlank()) return@setOnLongClickListener false
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val cleanNumber = Uri.decode(extra).removePrefix("tel:")
                    showSheet(
                        context = webView.context,
                        badge = "NOMOR TELEPON",
                        primaryTarget = cleanNumber,
                        secondaryTarget = null,
                        actions = buildPhoneActions(webView.context, cleanNumber)
                    )
                    true
                }

                WebView.HitTestResult.EMAIL_TYPE -> {
                    if (extra.isNullOrBlank()) return@setOnLongClickListener false
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val cleanEmail = Uri.decode(extra).removePrefix("mailto:")
                    showSheet(
                        context = webView.context,
                        badge = "ALAMAT EMAIL",
                        primaryTarget = cleanEmail,
                        secondaryTarget = null,
                        actions = buildEmailActions(webView.context, cleanEmail)
                    )
                    true
                }

                WebView.HitTestResult.GEO_TYPE -> {
                    if (extra.isNullOrBlank()) return@setOnLongClickListener false
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    val cleanGeo = Uri.decode(extra).removePrefix("geo:")
                    showSheet(
                        context = webView.context,
                        badge = "LOKASI / PETA",
                        primaryTarget = cleanGeo,
                        secondaryTarget = null,
                        actions = buildGeoActions(webView.context, cleanGeo)
                    )
                    true
                }

                else -> false
            }
        }
    }

    private fun resolveAnchorAndShow(
        webView: WebView,
        hitType: Int,
        hitExtra: String?,
        callbacks: Callbacks
    ) {
        val handler = Handler(Looper.getMainLooper()) { msg ->
            val data = msg.data
            val linkUrl = data.getString("url").orEmpty()
            val imageSrc = data.getString("src").orEmpty().ifBlank {
                if (hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) hitExtra.orEmpty() else ""
            }
            val linkTitle = data.getString("title").orEmpty().trim()

            val effectiveLink = linkUrl.ifBlank {
                if (hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE) hitExtra.orEmpty() else ""
            }

            webView.evaluateJavascript(
                """
                (function() {
                    var el = document.activeElement;
                    if (el && el.tagName !== 'A') {
                        el = el.closest ? el.closest('a') : null;
                    }
                    if (!el) {
                        var hovered = document.querySelectorAll('a:hover');
                        if (hovered.length > 0) el = hovered[hovered.length - 1];
                    }
                    return el ? (el.innerText || el.textContent || '').trim() : '';
                })();
                """.trimIndent()
            ) { rawJsText ->
                val extractedText = decodeJsString(rawJsText).ifBlank { linkTitle }
                val context = webView.context

                if (imageSrc.isNotBlank() && effectiveLink.isNotBlank()) {
                    val actions = mutableListOf<ActionItem>()
                    actions.addAll(buildLinkActions(context, effectiveLink, extractedText, callbacks))
                    actions.addAll(buildImageActions(context, imageSrc, callbacks))
                    showSheet(
                        context = context,
                        badge = "GAMBAR & TAUTAN",
                        primaryTarget = effectiveLink,
                        secondaryTarget = "Gambar: ${formatTargetDisplay(imageSrc)}",
                        actions = actions
                    )
                } else if (effectiveLink.isNotBlank()) {
                    showSheet(
                        context = context,
                        badge = "TAUTAN",
                        primaryTarget = effectiveLink,
                        secondaryTarget = if (extractedText.isNotBlank()) "Teks: $extractedText" else null,
                        actions = buildLinkActions(context, effectiveLink, extractedText, callbacks)
                    )
                } else if (imageSrc.isNotBlank()) {
                    showSheet(
                        context = context,
                        badge = "GAMBAR",
                        primaryTarget = formatTargetDisplay(imageSrc),
                        secondaryTarget = null,
                        actions = buildImageActions(context, imageSrc, callbacks)
                    )
                }
            }
            true
        }

        val message = Message.obtain(handler)
        webView.requestFocusNodeHref(message)
    }

    private fun buildLinkActions(
        context: Context,
        linkUrl: String,
        anchorText: String,
        callbacks: Callbacks
    ): List<ActionItem> {
        val list = mutableListOf<ActionItem>()
        list.add(
            ActionItem(R.drawable.ic_open_in_new, "Buka Tautan") {
                callbacks.onOpenUrl(linkUrl)
            }
        )
        list.add(
            ActionItem(R.drawable.ic_copy, "Salin URL Tautan") {
                copyToClipboard(context, "URL Tautan", linkUrl)
            }
        )
        if (anchorText.isNotBlank()) {
            list.add(
                ActionItem(R.drawable.ic_text_fields, "Salin Teks Tautan") {
                    copyToClipboard(context, "Teks Tautan", anchorText)
                }
            )
        }
        list.add(
            ActionItem(R.drawable.ic_share, "Bagikan Tautan") {
                shareText(context, linkUrl, "Bagikan Tautan")
            }
        )
        list.add(
            ActionItem(R.drawable.ic_open_in_new, "Buka di Aplikasi Lain") {
                openExternal(context, Intent(Intent.ACTION_VIEW, Uri.parse(linkUrl)))
            }
        )
        return list
    }

    private fun buildImageActions(
        context: Context,
        imageUrl: String,
        callbacks: Callbacks
    ): List<ActionItem> {
        val list = mutableListOf<ActionItem>()
        list.add(
            ActionItem(R.drawable.ic_download, "Unduh Gambar ke Folder Download") {
                val guessedMime = if (imageUrl.startsWith("data:")) {
                    imageUrl.substringAfter("data:", "").substringBefore(";").ifBlank { "image/png" }
                } else {
                    "image/*"
                }
                callbacks.onDownloadUrl(imageUrl, guessedMime)
            }
        )
        list.add(
            ActionItem(R.drawable.ic_image, "Lihat Gambar Layar Penuh") {
                callbacks.onOpenUrl(imageUrl)
            }
        )
        if (!imageUrl.startsWith("data:")) {
            list.add(
                ActionItem(R.drawable.ic_copy, "Salin URL Gambar") {
                    copyToClipboard(context, "URL Gambar", imageUrl)
                }
            )
            list.add(
                ActionItem(R.drawable.ic_share, "Bagikan URL Gambar") {
                    shareText(context, imageUrl, "Bagikan Gambar")
                }
            )
        }
        return list
    }

    private fun buildPhoneActions(context: Context, phone: String): List<ActionItem> = listOf(
        ActionItem(R.drawable.ic_phone, "Hubungi Nomor") {
            openExternal(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
        },
        ActionItem(R.drawable.ic_copy, "Salin Nomor Telepon") {
            copyToClipboard(context, "Nomor Telepon", phone)
        }
    )

    private fun buildEmailActions(context: Context, email: String): List<ActionItem> = listOf(
        ActionItem(R.drawable.ic_email, "Kirim Email") {
            openExternal(context, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")))
        },
        ActionItem(R.drawable.ic_copy, "Salin Alamat Email") {
            copyToClipboard(context, "Alamat Email", email)
        }
    )

    private fun buildGeoActions(context: Context, location: String): List<ActionItem> = listOf(
        ActionItem(R.drawable.ic_location, "Buka di Aplikasi Peta") {
            openExternal(
                context,
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(location)}"))
            )
        },
        ActionItem(R.drawable.ic_copy, "Salin Lokasi") {
            copyToClipboard(context, "Lokasi", location)
        }
    )

    private fun showSheet(
        context: Context,
        badge: String,
        primaryTarget: String,
        secondaryTarget: String?,
        actions: List<ActionItem>
    ) {
        val dialog = BottomSheetDialog(context, R.style.Theme_ZeroTrace_BottomSheet)
        val binding = BottomSheetContextMenuBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)

        binding.tvContextTypeBadge.text = badge
        binding.tvContextPrimaryTarget.text = primaryTarget
        if (!secondaryTarget.isNullOrBlank()) {
            binding.tvContextSecondaryTarget.text = secondaryTarget
            binding.tvContextSecondaryTarget.visibility = View.VISIBLE
        } else {
            binding.tvContextSecondaryTarget.visibility = View.GONE
        }

        val inflater = LayoutInflater.from(context)
        for (action in actions) {
            val row = ItemContextActionBinding.inflate(inflater, binding.contextActionList, false)
            row.ivActionIcon.setImageResource(action.iconRes)
            row.tvActionLabel.text = action.label
            row.root.setOnClickListener {
                dialog.dismiss()
                action.onClick()
            }
            binding.contextActionList.addView(row.root)
        }

        dialog.show()
    }

    private fun formatTargetDisplay(rawUrl: String): String {
        return if (rawUrl.startsWith("data:")) {
            val mime = rawUrl.substringAfter("data:", "").substringBefore(";").ifBlank { "image" }
            "Gambar tertanam ($mime)"
        } else {
            rawUrl
        }
    }

    private fun decodeJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        var text = raw.trim()
        if (text.startsWith("\"") && text.endsWith("\"") && text.length >= 2) {
            text = text.substring(1, text.length - 1)
        }
        return text
            .replace("\\n", " ")
            .replace("\\t", " ")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun copyToClipboard(context: Context, label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label disalin ke clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun shareText(context: Context, text: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    private fun openExternal(context: Context, intent: Intent) {
        try {
            context.startActivity(Intent.createChooser(intent, "Buka dengan"))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "Tidak ada aplikasi yang mendukung tautan ini", Toast.LENGTH_SHORT).show()
        }
    }
}

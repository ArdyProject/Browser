package com.ardy.zerotrace

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

object DownloadHelper {

    fun enqueueDownload(
        context: Context,
        url: String,
        userAgent: String,
        contentDisposition: String?,
        mimeType: String?
    ): String? {
        if (url.startsWith("blob:")) {
            return buildBlobFetchScript(url, contentDisposition, mimeType)
        }

        if (url.startsWith("data:")) {
            saveDataUrl(context, url, mimeType)
            return null
        }

        try {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setDescription("Mengunduh lewat ZeroTrace Browser")
                if (!mimeType.isNullOrBlank()) {
                    setMimeType(mimeType)
                }
                val cookies = CookieManager.getInstance().getCookie(url)
                if (!cookies.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookies)
                }
                addRequestHeader("User-Agent", userAgent)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
            }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(
                context,
                "Mengunduh: $fileName (Folder Download)",
                Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Gagal memulai unduhan: ${e.localizedMessage ?: "Error"}",
                Toast.LENGTH_SHORT
            ).show()
        }
        return null
    }

    private fun buildBlobFetchScript(
        blobUrl: String,
        contentDisposition: String?,
        mimeType: String?
    ): String {
        val guessedName = URLUtil.guessFileName(blobUrl, contentDisposition, mimeType)
            .replace("'", "_")
        val safeMime = (mimeType ?: "application/octet-stream").replace("'", "")
        return """
            (function() {
                fetch('$blobUrl')
                    .then(function(res) { return res.blob(); })
                    .then(function(blob) {
                        var reader = new FileReader();
                        reader.onloadend = function() {
                            if (window.ZeroTraceBlobDownloader && reader.result) {
                                window.ZeroTraceBlobDownloader.saveBlobData(
                                    reader.result,
                                    '$guessedName',
                                    blob.type || '$safeMime'
                                );
                            }
                        };
                        reader.readAsDataURL(blob);
                    })
                    .catch(function(err) {
                        console.error('Blob download error', err);
                    });
            })();
        """.trimIndent()
    }

    fun saveDataUrl(context: Context, dataUrl: String, fallbackMime: String?, customFileName: String? = null) {
        try {
            val commaIndex = dataUrl.indexOf(',')
            if (commaIndex == -1) return
            val header = dataUrl.substring(0, commaIndex)
            val base64Part = dataUrl.substring(commaIndex + 1)
            val detectedMime = header.substringAfter("data:", "")
                .substringBefore(";", fallbackMime ?: "application/octet-stream")
                .ifBlank { "application/octet-stream" }

            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(detectedMime) ?: "bin"
            val fileName = if (!customFileName.isNullOrBlank() && customFileName != "downloadfile.bin") {
                customFileName
            } else {
                "ZeroTrace_${System.currentTimeMillis()}.$ext"
            }

            val bytes = Base64.decode(base64Part, Base64.DEFAULT)
            writeBytesToPublicDownloads(context, fileName, detectedMime, bytes)
            Toast.makeText(
                context,
                "Tersimpan di Download: $fileName",
                Toast.LENGTH_SHORT
            ).show()
        } catch (e: Exception) {
            Toast.makeText(
                context,
                "Gagal menyimpan file: ${e.localizedMessage ?: "Error"}",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun writeBytesToPublicDownloads(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert gagal")

            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val outFile = File(downloadsDir, fileName)
            FileOutputStream(outFile).use { it.write(bytes) }
        }
    }

    class BlobBridge(private val context: Context) {
        @JavascriptInterface
        fun saveBlobData(base64DataUrl: String, fileName: String, mimeType: String) {
            saveDataUrl(context, base64DataUrl, mimeType, fileName)
        }
    }
}

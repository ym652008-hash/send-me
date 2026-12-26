package com.lifeme.sendme.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object Storage {
    private val DOCS = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "csv", "odt", "ods", "odp")
    private val APKS = setOf("apk", "apks", "xapk")
    private val AUDIO = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac", "amr", "3gp")
    private val ARCH = setOf("zip", "rar", "7z", "tar", "gz", "bz2")

    fun extsFor(sub: MediaLib.FileSub): Set<String> = when (sub) {
        MediaLib.FileSub.Docs -> DOCS
        MediaLib.FileSub.Apks -> APKS
        MediaLib.FileSub.Audio -> AUDIO
        MediaLib.FileSub.Archives -> ARCH
    }

    fun hasAllFiles(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else com.lifeme.sendme.Perms.has(ctx, android.Manifest.permission.READ_EXTERNAL_STORAGE)

    fun openAllFilesSettings(ctx: Context) {
        try {
            val i = if (Build.VERSION.SDK_INT >= 30)
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
        } catch (e: Exception) {
            try {
                val i = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            } catch (e2: Exception) {
            }
        }
    }

    private const val PREFS_KEY_TREE = "tree_uri"

    fun treeUri(ctx: Context): Uri? {
        val s = ctx.getSharedPreferences(com.lifeme.sendme.PREFS, Context.MODE_PRIVATE).getString(PREFS_KEY_TREE, null)
        return if (s.isNullOrBlank()) null else Uri.parse(s)
    }

    fun setTreeUri(ctx: Context, uri: Uri) {
        ctx.getSharedPreferences(com.lifeme.sendme.PREFS, Context.MODE_PRIVATE).edit().putString(PREFS_KEY_TREE, uri.toString()).apply()
    }

    private fun itemOf(name: String, size: Long, mime: String, uri: String): SendItem =
        SendItem(
            key = "s:$uri",
            title = name,
            subtitle = MediaLib.labelSize(size),
            size = size,
            parts = listOf(Part(name, size, mime, uri = uri))
        )

    private fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "apk", "apks", "xapk" -> "application/vnd.android.package-archive"
        "pdf" -> "application/pdf"
        "doc", "docx" -> "application/msword"
        "xls", "xlsx" -> "application/vnd.ms-excel"
        "ppt", "pptx" -> "application/vnd.ms-powerpoint"
        "txt" -> "text/plain"
        "csv" -> "text/csv"
        "zip" -> "application/zip"
        "rar" -> "application/x-rar-compressed"
        "7z" -> "application/x-7z-compressed"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        else -> "application/octet-stream"
    }

    private fun roots(): List<File> {
        val ext = Environment.getExternalStorageDirectory() ?: return emptyList()
        val names = listOf(
            "Download", "Downloads", "Documents", "Bluetooth", "Pictures", "DCIM", "Movies", "Music",
            "WhatsApp/Media/WhatsApp Documents", "WhatsApp/Media/WhatsApp Audio",
            "Telegram/Telegram Documents", "Telegram/Telegram Audio", "Android/media"
        )
        val out = ArrayList<File>()
        out.add(ext)
        for (n in names) {
            val f = File(ext, n)
            if (f.exists() && f.isDirectory) out.add(f)
        }
        return out
    }

    suspend fun scanShared(ctx: Context, sub: MediaLib.FileSub): List<SendItem> = withContext(Dispatchers.IO) {
        val exts = extsFor(sub)
        val found = ArrayList<SendItem>()
        var examined = 0
        val seen = HashSet<String>()

        fun walk(dir: File, depth: Int) {
            if (depth > 5 || found.size >= 400 || examined > 40000) return
            val list = try {
                dir.listFiles()
            } catch (e: Exception) {
                null
            } ?: return
            for (f in list) {
                if (found.size >= 400 || examined > 40000) return
                if (f.name.startsWith(".")) continue
                examined++
                if (f.isDirectory) {
                    val n = f.name
                    if (n == "Android" && depth > 0) continue
                    if (n == "obb") continue
                    walk(f, depth + 1)
                } else {
                    val ext = f.name.substringAfterLast('.', "").lowercase()
                    if (ext.isEmpty() || !exts.contains(ext)) continue
                    val len = try {
                        f.length()
                    } catch (e: Exception) {
                        0L
                    }
                    if (len <= 0) continue
                    if (!seen.add(f.absolutePath)) continue
                    val mime = mimeFor(f.name)
                    found.add(
                        SendItem(
                            key = "p:" + f.absolutePath,
                            title = f.name,
                            subtitle = MediaLib.labelSize(len),
                            size = len,
                            parts = listOf(Part(f.name, len, mime, path = f.absolutePath))
                        )
                    )
                }
            }
        }

        for (r in roots()) walk(r, 0)
        found.sortByDescending { try { File(it.key.removePrefix("p:")).lastModified() } catch (e: Exception) { 0L } }
        found
    }

    suspend fun scanTree(ctx: Context, sub: MediaLib.FileSub, tree: Uri): List<SendItem> = withContext(Dispatchers.IO) {
        val exts = extsFor(sub)
        val out = ArrayList<SendItem>()
        val resolver = ctx.contentResolver

        fun walk(parent: Uri, depth: Int) {
            if (depth > 3 || out.size >= 400) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree, DocumentsContract.getDocumentId(parent)
            )
            try {
                resolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null, null, null
                )?.use { c ->
                    while (c.moveToNext() && out.size < 400) {
                        val id = c.getString(0)
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2) ?: ""
                        val size = if (c.isNull(3)) 0L else c.getLong(3)
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            walk(docUri, depth + 1)
                        } else {
                            val ext = name.substringAfterLast('.', "").lowercase()
                            if (!exts.contains(ext)) continue
                            out.add(itemOf(name, size, if (mime.isBlank()) mimeFor(name) else mime, docUri.toString()))
                        }
                    }
                }
            } catch (e: Exception) {
            }
        }

        walk(tree, 0)
        out
    }
}

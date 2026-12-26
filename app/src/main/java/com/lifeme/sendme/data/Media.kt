package com.lifeme.sendme.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.LruCache
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class Part(
    val name: String,
    val size: Long,
    val mime: String,
    val uri: String? = null,
    val path: String? = null
)

data class SendItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val size: Long,
    val parts: List<Part>,
    val icon: ImageBitmap? = null,
    val thumbUri: String? = null,
    val isApp: Boolean = false
)

object MediaLib {
    private const val LIMIT = 400

    private fun sizeText(b: Long) = com.lifeme.sendme.formatSize(b)

    suspend fun apps(ctx: Context): List<SendItem> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (e: Exception) {
            emptyList()
        }
        val byPkg = LinkedHashMap<String, MutableList<android.content.pm.ResolveInfo>>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == ctx.packageName) continue
            byPkg.getOrPut(pkg) { mutableListOf() }.add(ri)
        }
        val out = ArrayList<SendItem>(byPkg.size)
        for ((pkg, list) in byPkg) {
            val ai = list.first().activityInfo?.applicationInfo ?: continue
            val label = try {
                pm.getApplicationLabel(ai).toString()
            } catch (e: Exception) {
                pkg
            }
            val icon: ImageBitmap? = try {
                pm.getApplicationIcon(ai).toBitmap(96, 96).asImageBitmap()
            } catch (e: Throwable) {
                null
            }
            val paths = ArrayList<String>()
            ai.sourceDir?.let { paths.add(it) }
            ai.splitSourceDirs?.let { arr -> arr.forEach { if (it != null) paths.add(it) } }
            if (paths.isEmpty()) continue
            val parts = paths.mapIndexed { idx, p ->
                val f = File(p)
                val nm = if (idx == 0) "${label}.apk" else "${label}_${idx}.apk"
                Part(name = nm, size = f.length(), mime = "application/vnd.android.package-archive", path = p)
            }
            val total = parts.sumOf { it.size }
            out.add(
                SendItem(
                    key = pkg,
                    title = label,
                    subtitle = sizeText(total),
                    size = total,
                    parts = parts,
                    icon = icon,
                    isApp = true
                )
            )
        }
        out.sortBy { it.title.lowercase() }
        out
    }

    private data class Row(val id: Long, val name: String, val size: Long, val mime: String, val uri: Uri, val dur: Long)

    private fun query(ctx: Context, uri: Uri, projection: Array<String>, selection: String?, sort: String): List<Row> {
        val out = ArrayList<Row>()
        try {
            ctx.contentResolver.query(uri, projection, selection, null, sort)?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val iName = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val iSize = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val iMime = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val iDur = c.getColumnIndex(MediaStore.Video.Media.DURATION)
                while (c.moveToNext() && out.size < LIMIT) {
                    val id = c.getLong(iId)
                    val name = if (iName >= 0) c.getString(iName) else null
                    val size = if (iSize >= 0) c.getLong(iSize) else 0L
                    val mime = if (iMime >= 0) c.getString(iMime) else null
                    val dur = if (iDur >= 0) c.getLong(iDur) else 0L
                    val itemUri = Uri.withAppendedPath(uri, id.toString())
                    out.add(
                        Row(
                            id = id,
                            name = name ?: "file_$id",
                            size = size,
                            mime = mime ?: "application/octet-stream",
                            uri = itemUri,
                            dur = dur
                        )
                    )
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    suspend fun photos(ctx: Context): List<SendItem> = withContext(Dispatchers.IO) {
        val proj = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE
        )
        query(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, proj, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
            .map { r ->
                SendItem(
                    key = "img:${r.uri}",
                    title = r.name,
                    subtitle = sizeText(r.size),
                    size = r.size,
                    parts = listOf(Part(r.name, r.size, r.mime, uri = r.uri.toString())),
                    thumbUri = r.uri.toString()
                )
            }
    }

    suspend fun videos(ctx: Context): List<SendItem> = withContext(Dispatchers.IO) {
        val proj = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE, MediaStore.Video.Media.DURATION
        )
        query(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")
            .map { r ->
                SendItem(
                    key = "vid:${r.uri}",
                    title = r.name,
                    subtitle = if (r.dur > 0) "${com.lifeme.sendme.formatDuration(r.dur)} · ${sizeText(r.size)}" else sizeText(r.size),
                    size = r.size,
                    parts = listOf(Part(r.name, r.size, r.mime, uri = r.uri.toString())),
                    thumbUri = r.uri.toString()
                )
            }
    }

    suspend fun files(ctx: Context): List<SendItem> = withContext(Dispatchers.IO) {
        val proj = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE
        )
        val uri = MediaStore.Files.getContentUri("external")
        val sel = "(${MediaStore.Files.FileColumns.MEDIA_TYPE} IS NULL OR ${MediaStore.Files.FileColumns.MEDIA_TYPE} = 0) AND ${MediaStore.MediaColumns.SIZE} > 0"
        query(ctx, uri, proj, sel, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")
            .map { r ->
                SendItem(
                    key = "file:${r.uri}",
                    title = r.name,
                    subtitle = sizeText(r.size),
                    size = r.size,
                    parts = listOf(Part(r.name, r.size, r.mime, uri = r.uri.toString()))
                )
            }
    }

    enum class FileSub { Docs, Apks, Audio, Archives }

    private fun toItems(rows: List<Row>): List<SendItem> = rows.map { r ->
        SendItem(
            key = "f:${r.uri}",
            title = r.name,
            subtitle = sizeText(r.size),
            size = r.size,
            parts = listOf(Part(r.name, r.size, r.mime, uri = r.uri.toString()))
        )
    }

    suspend fun fileSub(ctx: Context, sub: FileSub): List<SendItem> = withContext(Dispatchers.IO) {
        val merged = LinkedHashMap<String, SendItem>()
        val fromStore = fileSubStore(ctx, sub)
        fromStore.forEach { merged[it.key] = it }
        if (Storage.hasAllFiles(ctx)) {
            Storage.scanShared(ctx, sub).forEach { item ->
                val path = item.parts.firstOrNull()?.path
                if (path != null) {
                    val already = merged.values.any { it.title == item.title && it.size == item.size }
                    if (!already) merged["p:$path"] = item
                }
            }
        } else {
            val tree = Storage.treeUri(ctx)
            if (tree != null) {
                Storage.scanTree(ctx, sub, tree).forEach { merged[it.key] = it }
            }
        }
        merged.values.sortedByDescending { it.size }
    }

    private suspend fun fileSubStore(ctx: Context, sub: FileSub): List<SendItem> = withContext(Dispatchers.IO) {
        val proj = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE
        )
        val sort = "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
        when (sub) {
            FileSub.Audio -> {
                val aProj = arrayOf(
                    MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.MIME_TYPE,
                    MediaStore.Audio.Media.DURATION
                )
                query(ctx, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, aProj, null, sort).map { r ->
                    SendItem(
                        key = "aud:${r.uri}",
                        title = r.name,
                        subtitle = if (r.dur > 0) "${com.lifeme.sendme.formatDuration(r.dur)} · ${sizeText(r.size)}" else sizeText(r.size),
                        size = r.size,
                        parts = listOf(Part(r.name, r.size, r.mime, uri = r.uri.toString()))
                    )
                }
            }

            FileSub.Docs -> {
                val sel = "(" +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/pdf' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/msword%' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/vnd.openxmlformats-officedocument%' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/vnd.ms-%' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'text/%' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/rtf%' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.pdf' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.docx' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.doc' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.xlsx' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.xls' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.pptx' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.ppt' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.txt'" +
                    ") AND ${MediaStore.MediaColumns.SIZE} > 0"
                toItems(query(ctx, MediaStore.Files.getContentUri("external"), proj, sel, sort))
            }

            FileSub.Apks -> {
                val sel = "(" +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.apk' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/vnd.android.package-archive'" +
                    ") AND ${MediaStore.MediaColumns.SIZE} > 0"
                val fromStore = toItems(query(ctx, MediaStore.Files.getContentUri("external"), proj, sel, sort))
                val fromStoreDownloads = toItems(query(ctx, MediaStore.Downloads.EXTERNAL_CONTENT_URI, proj, sel, sort))
                val seen = HashSet<String>()
                (fromStore + fromStoreDownloads).filter { seen.add(it.key) }
            }

            FileSub.Archives -> {
                val sel = "(" +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.zip' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.rar' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.7z' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.tar' OR " +
                    "lower(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE '%.gz' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/zip%' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/x-rar%' OR " +
                    "lower(${MediaStore.MediaColumns.MIME_TYPE}) LIKE 'application/x-7z%'" +
                    ") AND ${MediaStore.MediaColumns.SIZE} > 0"
                toItems(query(ctx, MediaStore.Files.getContentUri("external"), proj, sel, sort))
            }
        }
    }

    fun fromUri(ctx: Context, uri: Uri): SendItem? {
        var name = "file"
        var size = 0L
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val iN = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val iS = c.getColumnIndex(OpenableColumns.SIZE)
                    if (iN >= 0) c.getString(iN)?.let { name = it }
                    if (iS >= 0 && !c.isNull(iS)) size = c.getLong(iS)
                }
            }
        } catch (e: Exception) {
        }
        if (size <= 0) {
            size = try {
                ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
            } catch (e: Exception) {
                0L
            }
        }
        val mime = ctx.contentResolver.getType(uri) ?: "application/octet-stream"
        return SendItem(
            key = "pick:$uri",
            title = name,
            subtitle = sizeText(size),
            size = size,
            parts = listOf(Part(name, size, mime, uri = uri.toString()))
        )
    }

    private val thumbCache = object : LruCache<String, Bitmap>(60) {}

    suspend fun thumb(ctx: Context, uriString: String): ImageBitmap? = withContext(Dispatchers.IO) {
        thumbCache.get(uriString)?.let { return@withContext it.asImageBitmap() }
        if (Build.VERSION.SDK_INT < 29) return@withContext null
        val bmp = try {
            ctx.contentResolver.loadThumbnail(Uri.parse(uriString), Size(200, 200), null)
        } catch (e: Throwable) {
            null
        } ?: return@withContext null
        thumbCache.put(uriString, bmp)
        bmp.asImageBitmap()
    }

    fun labelSize(b: Long) = sizeText(b)
}

package com.lifeme.sendme.net

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean

data class RecvFile(
    val name: String,
    val size: Long,
    val group: String,
    val isApk: Boolean,
    val uri: String?,
    val path: String?
)

object ShareServer {
    private var server: ServerSocket? = null
    private var worker: Thread? = null
    private var active: Socket? = null
    private var appCtx: Context? = null
    private val cancelled = AtomicBoolean(false)

    var port: Int = 8080
        private set
    var running: Boolean = false
        private set
    var deviceName: String = "Android"

    var onFileStart: ((name: String, size: Long, group: String) -> Unit)? = null
    var onFileProgress: ((done: Long) -> Unit)? = null
    var onFileDone: ((RecvFile) -> Unit)? = null
    var onFileFailed: ((name: String) -> Unit)? = null
    var onSessionEnd: (() -> Unit)? = null
    var onPeerName: ((String) -> Unit)? = null
    var onPeerAvatar: ((ByteArray) -> Unit)? = null

    fun start(ctx: Context, preferred: Int = 8080): Int {
        stop()
        appCtx = ctx.applicationContext
        cancelled.set(false)
        deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        var p = preferred
        var s: ServerSocket? = null
        while (p < preferred + 12) {
            try {
                s = ServerSocket(p)
                break
            } catch (e: Exception) {
                p++
            }
        }
        if (s == null) {
            running = false
            return -1
        }
        port = p
        server = s
        running = true
        worker = Thread({
            while (running && !cancelled.get()) {
                try {
                    val sock = s.accept() ?: break
                    active = sock
                    handle(sock)
                } catch (e: Exception) {
                    if (!running) break
                }
            }
        }, "share-server").apply { isDaemon = true; start() }
        return port
    }

    fun stop() {
        running = false
        cancelled.set(true)
        try {
            active?.close()
        } catch (e: Exception) {
        }
        try {
            server?.close()
        } catch (e: Exception) {
        }
        active = null
        server = null
        worker = null
    }

    private fun handle(sock: Socket) {
        sock.use { s ->
            s.soTimeout = 120000
            val input = s.getInputStream()
            val reader = BufferedReader(InputStreamReader(input, Charsets.ISO_8859_1))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1]
            var contentLength = -1L
            var mime = "application/octet-stream"
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim().lowercase()
                    val v = line.substring(idx + 1).trim()
                    when (k) {
                        "content-length" -> contentLength = v.toLongOrNull() ?: -1L
                        "content-type" -> mime = v
                    }
                }
            }
            val out = s.getOutputStream()
            when {
                path.startsWith("/ping") -> {
                    val ctx0 = appCtx
                    val nm = if (ctx0 != null) com.lifeme.sendme.Profile.name(ctx0) else deviceName
                    val hasAvatar = if (ctx0 != null) com.lifeme.sendme.Profile.avatarFile(ctx0).exists() else false
                    respond(
                        out, 200,
                        "{\"app\":\"sendme\",\"name\":\"${nm.replace("\"", "")}\",\"avatar\":$hasAvatar}"
                    )
                }
                path.startsWith("/hello") -> {
                    val nm = queryParam(path, "name") ?: ""
                    onPeerName?.invoke(nm)
                    respond(out, 200, "ok")
                }
                path.startsWith("/avatar") && method == "GET" -> sendAvatar(out)
                path.startsWith("/avatar") && method == "POST" -> receivePeerAvatar(input, out, contentLength)
                path.startsWith("/upload") && method == "POST" -> receiveFile(input, out, path, contentLength, mime)
                else -> respond(out, 404, "not found")
            }
        }
    }

    private fun queryParam(path: String, key: String): String? {
        val q = path.substringAfter('?', "")
        if (q.isEmpty()) return null
        for (kv in q.split('&')) {
            val i = kv.indexOf('=')
            if (i > 0 && kv.substring(0, i) == key) {
                return try {
                    URLDecoder.decode(kv.substring(i + 1), "UTF-8")
                } catch (e: Exception) {
                    kv.substring(i + 1)
                }
            }
        }
        return null
    }

    private class Target(val os: OutputStream, val uri: Uri?, val file: File?) {
        var closed = false
        fun close() {
            if (!closed) {
                closed = true
                try {
                    os.flush(); os.close()
                } catch (e: Exception) {
                }
            }
        }
    }

    private fun newTarget(ctx: Context, name: String, mime: String): Target? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, if (mime.isBlank()) "application/octet-stream" else mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Send me")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
                val os = resolver.openOutputStream(uri) ?: return null
                Target(os, uri, null)
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Send me")
                if (!dir.exists()) dir.mkdirs()
                var f = File(dir, name)
                val base = name.substringBeforeLast('.', name)
                val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
                var i = 1
                while (f.exists()) {
                    f = File(dir, "$base($i)$ext")
                    i++
                }
                Target(FileOutputStream(f), null, f)
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun finalize(ctx: Context, t: Target) {
        try {
            if (Build.VERSION.SDK_INT >= 29 && t.uri != null) {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                ctx.contentResolver.update(t.uri, values, null, null)
            }
        } catch (e: Exception) {
        }
    }

    private fun deleteTarget(ctx: Context, t: Target) {
        try {
            if (Build.VERSION.SDK_INT >= 29 && t.uri != null) ctx.contentResolver.delete(t.uri, null, null)
            else t.file?.delete()
        } catch (e: Exception) {
        }
    }

    private fun receiveFile(input: InputStream, out: OutputStream, path: String, length: Long, mime: String) {
        val ctx = appCtx ?: run {
            respond(out, 500, "no ctx"); return
        }
        val name = com.lifeme.sendme.safeName(queryParam(path, "name"))
        val group = queryParam(path, "group") ?: ""
        val declaredSize = queryParam(path, "size")?.toLongOrNull() ?: length
        val isApk = name.endsWith(".apk", true) || mime.contains("android.package")
        if (length <= 0) {
            respond(out, 411, "length required")
            return
        }
        onFileStart?.invoke(name, declaredSize, group)
        val target = newTarget(ctx, name, mime)
        if (target == null) {
            respond(out, 500, "cannot create file")
            onFileFailed?.invoke(name)
            return
        }
        var received = 0L
        val buf = ByteArray(256 * 1024)
        try {
            while (received < length) {
                if (cancelled.get()) throw java.io.IOException("cancelled")
                val toRead = minOf(buf.size.toLong(), length - received).toInt()
                val n = input.read(buf, 0, toRead)
                if (n < 0) throw java.io.IOException("stream ended")
                target.os.write(buf, 0, n)
                received += n
                onFileProgress?.invoke(received)
            }
            target.close()
            finalize(ctx, target)
            val file = RecvFile(
                name = name,
                size = received,
                group = group,
                isApk = isApk,
                uri = target.uri?.toString(),
                path = target.file?.absolutePath
            )
            onFileDone?.invoke(file)
            respond(out, 200, "ok")
        } catch (e: Exception) {
            try {
                target.close()
            } catch (x: Exception) {
            }
            deleteTarget(ctx, target)
            onFileFailed?.invoke(name)
            try {
                respond(out, 500, "error")
            } catch (x: Exception) {
            }
        }
    }

    private fun sendAvatar(out: OutputStream) {
        val ctx = appCtx
        val bytes = if (ctx != null) com.lifeme.sendme.Profile.avatarBytes(ctx) else null
        if (bytes == null || bytes.isEmpty()) {
            respond(out, 404, "no avatar")
            return
        }
        val head = "HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun receivePeerAvatar(input: InputStream, out: OutputStream, length: Long) {
        if (length <= 0 || length > 4L * 1024 * 1024) {
            respond(out, 400, "bad avatar")
            return
        }
        try {
            val data = ByteArray(length.toInt())
            var read = 0
            while (read < data.size) {
                val n = input.read(data, read, data.size - read)
                if (n < 0) break
                read += n
            }
            onPeerAvatar?.invoke(data.copyOf(read))
            respond(out, 200, "ok")
        } catch (e: Exception) {
            try {
                respond(out, 500, "err")
            } catch (x: Exception) {
            }
        }
    }

    private fun respond(out: OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray()
        val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "ERR"}\r\n" +
            "Content-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.toByteArray())
        out.write(bytes)
        out.flush()
    }
}

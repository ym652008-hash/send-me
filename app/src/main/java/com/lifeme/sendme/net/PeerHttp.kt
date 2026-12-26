package com.lifeme.sendme.net

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import com.lifeme.sendme.Profile
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class PeerInfo(val name: String, val avatar: ImageBitmap?)

object PeerHttp {
    private fun open(url: String, method: String, connectMs: Int = 2500, readMs: Int = 2500): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = connectMs
        c.readTimeout = readMs
        c.useCaches = false
        return c
    }

    fun probe(host: String, port: Int): PeerInfo? {
        repeat(8) {
            try {
                val c = open("http://$host:$port/ping", "GET")
                if (c.responseCode == 200) {
                    val body = c.inputStream.bufferedReader().readText()
                    c.disconnect()
                    val name = Regex("\"name\"\\s*:\\s*\"([^\"]*)\"").find(body)?.groupValues?.get(1) ?: "phone"
                    val hasAvatar = Regex("\"avatar\"\\s*:\\s*(true|false)").find(body)?.groupValues?.get(1) == "true"
                    val avatar = if (hasAvatar) getAvatar(host, port) else null
                    return PeerInfo(name, avatar)
                }
                c.disconnect()
            } catch (e: Exception) {
            }
            try {
                Thread.sleep(600)
            } catch (e: Exception) {
            }
        }
        return null
    }

    private fun getAvatar(host: String, port: Int): ImageBitmap? {
        return try {
            val c = open("http://$host:$port/avatar", "GET", 3000, 4000)
            if (c.responseCode == 200) {
                val bytes = c.inputStream.readBytes()
                c.disconnect()
                Profile.bitmapFrom(bytes)
            } else {
                c.disconnect()
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun announce(ctx: Context, host: String, port: Int) {
        try {
            val name = URLEncoder.encode(Profile.name(ctx), "UTF-8")
            val c = open("http://$host:$port/hello?name=$name", "GET", 3000, 3000)
            c.responseCode
            c.disconnect()
        } catch (e: Exception) {
        }
        val bytes = Profile.avatarBytes(ctx) ?: return
        try {
            val c = open("http://$host:$port/avatar", "POST", 3000, 5000)
            c.doOutput = true
            c.setFixedLengthStreamingMode(bytes.size)
            c.setRequestProperty("Content-Type", "image/jpeg")
            c.outputStream.use { it.write(bytes) }
            c.responseCode
            c.disconnect()
        } catch (e: Exception) {
        }
    }
}

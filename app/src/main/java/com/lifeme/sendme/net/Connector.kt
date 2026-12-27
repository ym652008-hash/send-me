package com.lifeme.sendme.net

import android.content.Context
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.coroutines.resume

enum class Fail { WifiOff, NoWifiDirect, PeerNotFound, Unreachable, Refused, NotSendMe, Timeout, BadAddress, Cancelled }

enum class Stage { Searching, DeviceConnect, Reaching, Done }

sealed class Outcome {
    data class Ok(val host: String, val port: Int, val name: String, val avatar: ImageBitmap?) : Outcome()
    data class Err(val fail: Fail) : Outcome()
}

class Canceller {
    @Volatile var cancelled = false
    @Volatile var socket: Socket? = null

    fun cancel() {
        cancelled = true
        try {
            socket?.close()
        } catch (e: Exception) {
        }
    }
}

object Connector {
    private const val CONNECT_MS = 2200
    private const val READ_MS = 2500
    private const val P2P_PHASE_MS = 14000L
    private const val PROBE_PHASE_MS = 16000L

    private fun pingOnce(c: Canceller, host: String, port: Int): Outcome {
        if (c.cancelled) return Outcome.Err(Fail.Cancelled)
        var sock: Socket? = null
        try {
            sock = Socket()
            c.socket = sock
            sock.connect(InetSocketAddress(host, port), CONNECT_MS)
            sock.soTimeout = READ_MS
            val req = "GET /ping HTTP/1.1\r\nHost: $host:$port\r\nUser-Agent: sendme\r\nConnection: close\r\n\r\n"
            sock.getOutputStream().apply {
                write(req.toByteArray())
                flush()
            }
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val status = reader.readLine() ?: return Outcome.Err(Fail.Refused)
            if (!status.contains(" 200")) return Outcome.Err(Fail.Refused)
            val body = StringBuilder()
            while (true) {
                val line = reader.readLine() ?: break
                body.append(line)
                if (body.length > 4096) break
            }
            val name = Regex("\"name\"\\s*:\\s*\"([^\"]*)\"").find(body.toString())?.groupValues?.get(1)
                ?: return Outcome.Err(Fail.NotSendMe)
            return Outcome.Ok(host, port, name, null)
        } catch (e: SocketTimeoutException) {
            return Outcome.Err(if (c.cancelled) Fail.Cancelled else Fail.Timeout)
        } catch (e: ConnectException) {
            return Outcome.Err(if (c.cancelled) Fail.Cancelled else Fail.Refused)
        } catch (e: NoRouteToHostException) {
            return Outcome.Err(if (c.cancelled) Fail.Cancelled else Fail.Unreachable)
        } catch (e: UnknownHostException) {
            return Outcome.Err(Fail.BadAddress)
        } catch (e: Exception) {
            return Outcome.Err(if (c.cancelled) Fail.Cancelled else Fail.Unreachable)
        } finally {
            try {
                sock?.close()
            } catch (e: Exception) {
            }
            c.socket = null
        }
    }

    private fun fetchAvatar(c: Canceller, host: String, port: Int): ImageBitmap? {
        if (c.cancelled) return null
        var sock: Socket? = null
        return try {
            sock = Socket()
            c.socket = sock
            sock.connect(InetSocketAddress(host, port), CONNECT_MS)
            sock.soTimeout = 4000
            val req = "GET /avatar HTTP/1.1\r\nHost: $host:$port\r\nConnection: close\r\n\r\n"
            sock.getOutputStream().apply {
                write(req.toByteArray())
                flush()
            }
            val input = sock.getInputStream()
            val reader = BufferedReader(InputStreamReader(input, Charsets.ISO_8859_1))
            val status = reader.readLine() ?: return null
            if (!status.contains(" 200")) return null
            var length = 0
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.lowercase().startsWith("content-length:")) {
                    length = line.substringAfter(':').trim().toIntOrNull() ?: 0
                }
            }
            if (length <= 0 || length > 4 * 1024 * 1024) return null
            val bytes = ByteArray(length)
            var read = 0
            while (read < length) {
                val n = input.read(bytes, read, length - read)
                if (n < 0) break
                read += n
            }
            if (read <= 0) return null
            com.lifeme.sendme.Profile.bitmapFrom(if (read == length) bytes else bytes.copyOf(read))
        } catch (e: Exception) {
            null
        } finally {
            try {
                sock?.close()
            } catch (e: Exception) {
            }
            c.socket = null
        }
    }

    private suspend fun awaitP2p(c: Canceller, mac: String, ctx: Context): Pair<String?, String> {
        val sender = P2pSender(ctx)
        var reason = "timeout"
        val ip = withTimeoutOrNull(P2P_PHASE_MS) {
            suspendCancellableCoroutine { cont ->
                var resumed = false
                sender.start(
                    mac,
                    onReady = { ip ->
                        if (!resumed) {
                            resumed = true
                            if (cont.isActive) cont.resume(ip)
                        }
                    },
                    onError = { code ->
                        reason = code
                        if (!resumed) {
                            resumed = true
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                )
                cont.invokeOnCancellation { sender.stop() }
            }
        }
        sender.stop()
        if (c.cancelled) return Pair(null, "cancelled")
        return Pair(ip, reason)
    }

    suspend fun connect(ctx: Context, target: Qr.Target, c: Canceller, onStage: (Stage) -> Unit): Outcome =
        withContext(Dispatchers.IO) {
            if (!NetUtil.wifiEnabled(ctx)) return@withContext Outcome.Err(Fail.WifiOff)

            var p2pFail: String? = null
            val hosts = ArrayList<String>()
            val mac = target.mac
            if (!mac.isNullOrBlank()) {
                onStage(Stage.Searching)
                val (ip, reason) = awaitP2p(c, mac, ctx)
                if (c.cancelled) return@withContext Outcome.Err(Fail.Cancelled)
                if (ip != null) {
                    hosts.add(ip)
                } else {
                    p2pFail = reason
                    if (reason == "wifi_off") return@withContext Outcome.Err(Fail.WifiOff)
                    if (reason == "no_p2p") return@withContext Outcome.Err(Fail.NoWifiDirect)
                }
            }
            if (target.ip.isNotBlank()) hosts.add(target.ip)
            if (!target.lan.isNullOrBlank()) hosts.add(target.lan)

            val ports = ArrayList<Int>()
            if (target.explicitPort) {
                ports.add(target.port)
            } else {
                for (p in 8080..8086) ports.add(p)
            }

            onStage(Stage.Reaching)
            var last: Fail = if (p2pFail != null) Fail.PeerNotFound else Fail.Unreachable
            val deadline = System.currentTimeMillis() + PROBE_PHASE_MS
            for (host in hosts.distinct()) {
                for (port in ports) {
                    var attempt = 0
                    while (attempt < 3) {
                        if (c.cancelled) return@withContext Outcome.Err(Fail.Cancelled)
                        if (System.currentTimeMillis() > deadline) break
                        when (val r = pingOnce(c, host, port)) {
                            is Outcome.Ok -> {
                                val avatar = fetchAvatar(c, host, port)
                                onStage(Stage.Done)
                                return@withContext Outcome.Ok(host, port, r.name, avatar)
                            }
                            is Outcome.Err -> {
                                if (r.fail == Fail.Cancelled) return@withContext r
                                if (r.fail != Fail.Timeout) last = r.fail
                            }
                        }
                        attempt++
                        delay(500)
                    }
                    if (System.currentTimeMillis() > deadline) break
                }
            }
            val fail = when {
                p2pFail != null && last == Fail.Unreachable -> Fail.PeerNotFound
                p2pFail == "not_found" || p2pFail == "connect_failed" -> Fail.PeerNotFound
                else -> last
            }
            Outcome.Err(fail)
        }
}

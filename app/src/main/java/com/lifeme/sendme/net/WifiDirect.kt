package com.lifeme.sendme.net

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.net.NetworkInterface

object NetUtil {
    fun ipv4Addresses(): List<String> {
        val out = ArrayList<String>()
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                if (!nif.isUp || nif.isLoopback) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("127.")) continue
                        out.add(ip)
                    }
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    fun p2pIp(): String? {
        try {
            for (nif in NetworkInterface.getNetworkInterfaces()) {
                val n = nif.name ?: continue
                if (!n.startsWith("p2p")) continue
                for (addr in nif.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) return addr.hostAddress
                }
            }
        } catch (e: Exception) {
        }
        return null
    }

    fun wifiIp(): String? = ipv4Addresses().firstOrNull { it.startsWith("192.168.") }

    fun wifiEnabled(ctx: Context): Boolean {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return false
        return wm.isWifiEnabled
    }
}

class P2pHost(private val ctx: Context) {
    private val manager = ctx.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var receiver: BroadcastReceiver? = null
    private val handler = Handler(Looper.getMainLooper())
    private var done = false

    fun start(onReady: (ip: String, mac: String?) -> Unit, onError: (String) -> Unit) {
        val m = manager
        if (m == null) {
            onError("no_p2p")
            return
        }
        if (!NetUtil.wifiEnabled(ctx)) {
            onError("wifi_off")
            return
        }
        channel = m.initialize(ctx, Looper.getMainLooper(), null)
        val ch = channel ?: run { onError("no_channel"); return }
        handler.postDelayed({
            if (!done) {
                done = true
                onError("timeout")
            }
        }, 9000)

        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION) {
                    val dev = deviceFrom(intent)
                    if (dev != null && !done) {
                        done = true
                        val ip = NetUtil.p2pIp() ?: "192.168.49.1"
                        onReady(ip, dev.deviceAddress)
                    }
                }
            }
        }
        try {
            ctx.registerReceiver(receiver, filter)
        } catch (e: Exception) {
        }

        val create = object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                askDevice(onReady, onError)
            }

            override fun onFailure(reason: Int) {
                if (reason == WifiP2pManager.BUSY) {
                    m.removeGroup(ch, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() = retryCreate(onReady, onError)
                        override fun onFailure(r: Int) = retryCreate(onReady, onError)
                    })
                } else {
                    retryCreate(onReady, onError)
                }
            }
        }
        m.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                m.createGroup(ch, create)
            }

            override fun onFailure(reason: Int) {
                m.createGroup(ch, create)
            }
        })
    }

    private fun retryCreate(onReady: (String, String?) -> Unit, onError: (String) -> Unit) {
        val m = manager ?: return
        val ch = channel ?: return
        Handler(Looper.getMainLooper()).postDelayed({
            m.createGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() = askDevice(onReady, onError)
                override fun onFailure(reason: Int) {
                    if (done) return
                    // Even if group creation reports failure the group may exist; try device info anyway.
                    askDevice(onReady, onError, true)
                }
            })
        }, 800)
    }

    private fun askDevice(onReady: (String, String?) -> Unit, onError: (String) -> Unit, final: Boolean = false) {
        val m = manager
        val ch = channel
        if (m == null || ch == null) {
            onError("no_p2p")
            return
        }
        if (Build.VERSION.SDK_INT >= 29) {
            m.requestDeviceInfo(ch, object : WifiP2pManager.DeviceInfoListener {
                override fun onDeviceInfoAvailable(wifiP2pDevice: WifiP2pDevice?) {
                    if (done) return
                    done = true
                    val ip = NetUtil.p2pIp() ?: "192.168.49.1"
                    onReady(ip, wifiP2pDevice?.deviceAddress)
                }
            })
        } else {
            done = true
            val ip = NetUtil.p2pIp() ?: "192.168.49.1"
            onReady(ip, null)
            return
        }
        if (final) {
            Handler(Looper.getMainLooper()).postDelayed({
                if (!done) {
                    done = true
                    val ip = NetUtil.p2pIp() ?: "192.168.49.1"
                    onReady(ip, null)
                }
            }, 1500)
        }
    }

    private fun deviceFrom(intent: Intent): WifiP2pDevice? {
        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE, WifiP2pDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE)
        }
    }

    fun stop() {
        handler.removeCallbacksAndMessages(null)
        done = true
        try {
            receiver?.let { ctx.unregisterReceiver(it) }
        } catch (e: Exception) {
        }
        receiver = null
        channel?.let { ch ->
            try {
                manager?.removeGroup(ch, null)
            } catch (e: Exception) {
            }
        }
        channel = null
    }
}

class P2pSender(private val ctx: Context) {
    private val manager = ctx.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var receiver: BroadcastReceiver? = null
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false
    private var targetMac = ""
    private var onReady: ((String) -> Unit)? = null
    private var onError: ((String) -> Unit)? = null
    private var connectRequested = false
    private var deadline = 0L

    fun start(mac: String, onReady: (String) -> Unit, onError: (String) -> Unit) {
        val m = manager
        if (m == null) {
            onError("no_p2p")
            return
        }
        if (!NetUtil.wifiEnabled(ctx)) {
            onError("wifi_off")
            return
        }
        this.onReady = onReady
        this.onError = onError
        targetMac = mac.lowercase()
        channel = m.initialize(ctx, Looper.getMainLooper(), null)
        val ch = channel ?: run {
            onError("no_p2p")
            return
        }

        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
        }
        receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> checkConnection()
                    WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> discoverOnce()
                }
            }
        }
        try {
            ctx.registerReceiver(receiver, filter)
        } catch (e: Exception) {
        }

        deadline = System.currentTimeMillis() + 13000
        handler.postDelayed({ if (!finished) fail("timeout") }, 13000)
        m.removeGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = beginDiscovery()
            override fun onFailure(reason: Int) = beginDiscovery()
        })
    }

    private fun expired(): Boolean = System.currentTimeMillis() > deadline

    private fun beginDiscovery() {
        if (finished) return
        if (expired()) {
            fail("not_found")
            return
        }
        val m = manager ?: return fail("no_p2p")
        val ch = channel ?: return fail("no_p2p")
        m.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                discoverOnce()
            }

            override fun onFailure(reason: Int) {
                if (reason == WifiP2pManager.P2P_UNSUPPORTED) {
                    fail("no_p2p")
                    return
                }
                handler.postDelayed({
                    if (!finished && !connectRequested) {
                        if (expired()) fail("not_found") else beginDiscovery()
                    }
                }, 1200)
            }
        })
        handler.postDelayed({ if (!finished && !connectRequested) discoverOnce() }, 2000)
    }

    private fun discoverOnce() {
        if (finished || connectRequested) return
        if (expired()) {
            fail("not_found")
            return
        }
        val m = manager ?: return
        val ch = channel ?: return
        m.requestPeers(ch) { peers ->
            if (finished || connectRequested) return@requestPeers
            val match = peers.deviceList.firstOrNull { it.deviceAddress?.lowercase() == targetMac }
            if (match != null) {
                connect(match)
            } else {
                if (expired()) fail("not_found")
                else handler.postDelayed({ if (!finished && !connectRequested) discoverOnce() }, 1000)
            }
        }
    }

    private fun connect(device: WifiP2pDevice) {
        val m = manager ?: return
        val ch = channel ?: return
        connectRequested = true
        val cfg = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = android.net.wifi.WpsInfo.PBC
            groupOwnerIntent = 0
        }
        m.connect(ch, cfg, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                handler.postDelayed({ checkConnection() }, 900)
            }

            override fun onFailure(reason: Int) {
                connectRequested = false
                if (reason == WifiP2pManager.BUSY) {
                    handler.postDelayed({ if (!finished) checkConnection() }, 900)
                } else if (expired()) {
                    fail("connect_failed")
                } else {
                    handler.postDelayed({ if (!finished && !connectRequested) discoverOnce() }, 800)
                }
            }
        })
    }

    private fun checkConnection() {
        if (finished) return
        val m = manager ?: return
        val ch = channel ?: return
        m.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
            if (finished) return@requestConnectionInfo
            val ip = if (info != null && info.groupFormed) info.groupOwnerAddress?.hostAddress else null
            if (ip != null) {
                finished = true
                handler.post { onReady?.invoke(ip) }
                return@requestConnectionInfo
            }
            if (expired()) {
                fail("connect_failed")
            } else {
                handler.postDelayed({ checkConnection() }, 900)
            }
        }
    }

    private fun fail(code: String) {
        if (finished) return
        finished = true
        onError?.invoke(code)
    }

    fun cancel() = stop()

    fun stop() {
        finished = true
        handler.removeCallbacksAndMessages(null)
        try {
            receiver?.let { ctx.unregisterReceiver(it) }
        } catch (e: Exception) {
        }
        receiver = null
        channel = null
    }
}

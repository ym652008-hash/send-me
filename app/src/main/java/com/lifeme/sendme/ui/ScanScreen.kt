package com.lifeme.sendme.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifeme.sendme.AppState
import com.lifeme.sendme.Perms
import com.lifeme.sendme.R
import com.lifeme.sendme.SendBrush
import com.lifeme.sendme.net.P2pSender
import com.lifeme.sendme.net.Qr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

private object Ping {
    fun check(host: String, port: Int): String? {
        var last: String? = null
        repeat(8) {
            try {
                val url = URL("http://$host:$port/ping")
                val c = url.openConnection() as HttpURLConnection
                c.connectTimeout = 2500
                c.readTimeout = 2500
                c.requestMethod = "GET"
                val code = c.responseCode
                if (code == 200) {
                    val body = c.inputStream.bufferedReader().readText()
                    c.disconnect()
                    val m = Regex("\"name\"\\s*:\\s*\"([^\"]*)\"").find(body)
                    return m?.groupValues?.get(1) ?: "phone"
                }
                c.disconnect()
            } catch (e: Exception) {
                last = e.message
            }
            try {
                Thread.sleep(600)
            } catch (e: Exception) {
            }
        }
        return null
    }
}

@Composable
fun ScanScreen(st: AppState, onBack: () -> Unit, onConnected: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    var manual by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var connecting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var p2p by remember { mutableStateOf<P2pSender?>(null) }
    var cameraOk by remember { mutableStateOf(Perms.has(ctx, android.Manifest.permission.CAMERA)) }
    var handled by remember { mutableStateOf(false) }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        cameraOk = ok
    }

    fun go(ip: String, port: Int) {
        scope.launch {
            val info = withContext(Dispatchers.IO) { com.lifeme.sendme.net.PeerHttp.probe(ip, port) }
            if (info != null) {
                withContext(Dispatchers.IO) { com.lifeme.sendme.net.PeerHttp.announce(ctx, ip, port) }
                p2p?.stop()
                st.peerHost = ip
                st.peerPort = port
                st.txPeer = info.name
                st.peerAvatar = info.avatar
                st.myAvatar = com.lifeme.sendme.Profile.avatar(ctx)
                connecting = false
                onConnected()
            } else {
                connecting = false
                error = ctx.getString(R.string.err_connect)
                handled = false
            }
        }
    }

    fun startConnect(target: Qr.Target) {
        if (connecting) return
        connecting = true
        error = null
        val mac = target.mac
        if (!mac.isNullOrBlank()) {
            val sender = P2pSender(ctx)
            p2p = sender
            sender.start(mac, onReady = { ip -> main.post { go(ip, target.port) } }, onError = {
                main.post {
                    val lan = target.lan
                    if (!lan.isNullOrBlank()) go(lan, target.port) else go(target.ip, target.port)
                }
            })
        } else {
            go(target.ip, target.port)
        }
    }

    DisposableEffect(Unit) {
        onDispose { p2p?.stop() }
    }

    LaunchedEffect(Unit) {
        if (!cameraOk) camLauncher.launch(android.Manifest.permission.CAMERA)
    }

    ScreenScaffold(title = stringResource(R.string.scan_title), onBack = onBack) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                stringResource(R.string.scan_hint),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF101018))
            ) {
                if (!manual && cameraOk) {
                    CameraPreview(onText = { text ->
                        if (!handled) {
                            val t = Qr.parse(text)
                            if (t != null) {
                                handled = true
                                main.post { startConnect(t) }
                            }
                        }
                    })
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(210.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Transparent)
                    ) {
                        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 6f
                            val len = 46f
                            val w = size.width
                            val h = size.height
                            val c = Color.White
                            drawLine(c, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(len, 0f), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(0f, 0f), androidx.compose.ui.geometry.Offset(0f, len), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(w, 0f), androidx.compose.ui.geometry.Offset(w - len, 0f), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(w, 0f), androidx.compose.ui.geometry.Offset(w, len), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(0f, h), androidx.compose.ui.geometry.Offset(len, h), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(0f, h), androidx.compose.ui.geometry.Offset(0f, h - len), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(w, h), androidx.compose.ui.geometry.Offset(w - len, h), stroke)
                            drawLine(c, androidx.compose.ui.geometry.Offset(w, h), androidx.compose.ui.geometry.Offset(w, h - len), stroke)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(18.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (!cameraOk) stringResource(R.string.perm_camera) else stringResource(R.string.scan_manual),
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(bottom = 12.dp)
                        )
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            placeholder = { Text(stringResource(R.string.address_hint), color = Color(0xFF9A9AB0)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(text = stringResource(R.string.connect_btn), enabled = address.isNotBlank() && !connecting) {
                            val t = Qr.parseManual(address)
                            if (t == null) error = ctx.getString(R.string.err_connect) else startConnect(t)
                        }
                        if (!cameraOk) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.perms_settings),
                                color = Color(0xFFB9B9CC),
                                fontSize = 12.sp,
                                modifier = Modifier.clickableText { camLauncher.launch(android.Manifest.permission.CAMERA) }
                            )
                        }
                    }
                }

                if (connecting) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xCC0E0E1A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color.White)
                            Spacer(Modifier.height(12.dp))
                            Text(stringResource(R.string.connecting), color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            }

            if (!manual) {
                Text(
                    stringResource(R.string.scan_manual),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .clickableText { manual = true }
                )
            } else {
                Text(
                    stringResource(R.string.scan_hint),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .clickableText { manual = false }
                )
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun CameraPreview(onText: (String) -> Unit) {
    val ctx = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            val view = PreviewView(c).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            }
            val future = ProcessCameraProvider.getInstance(c)
            future.addListener({
                try {
                    val provider = future.get()
                    val preview = Preview.Builder().build()
                    preview.setSurfaceProvider(view.surfaceProvider)
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    var lastTry = 0L
                    analysis.setAnalyzer(executor) { image: ImageProxy ->
                        try {
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastTry < 130) return@setAnalyzer
                            lastTry = now
                            val plane = image.planes[0]
                            val buf = plane.buffer
                            val data = ByteArray(buf.remaining())
                            buf.get(data)
                            val text = Qr.decode(data, plane.rowStride, image.height, image.width, image.height)
                            if (text != null) onText(text)
                        } catch (e: Throwable) {
                        } finally {
                            image.close()
                        }
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycle, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                } catch (e: Exception) {
                }
            }, ContextCompat.getMainExecutor(c))
            view
        }
    )
}

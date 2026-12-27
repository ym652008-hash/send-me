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
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifeme.sendme.AppState
import com.lifeme.sendme.Perms
import com.lifeme.sendme.Profile
import com.lifeme.sendme.R
import com.lifeme.sendme.net.Canceller
import com.lifeme.sendme.net.Connector
import com.lifeme.sendme.net.Fail
import com.lifeme.sendme.net.Outcome
import com.lifeme.sendme.net.PeerHttp
import com.lifeme.sendme.net.Qr
import com.lifeme.sendme.net.Stage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun ScanScreen(st: AppState, onBack: () -> Unit, onConnected: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    val canceller = remember { Canceller() }
    var job by remember { mutableStateOf<Job?>(null) }
    var manual by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var stage by remember { mutableStateOf<Stage?>(null) }
    var elapsed by remember { mutableStateOf(0) }
    var fail by remember { mutableStateOf<Fail?>(null) }
    var cameraOk by remember { mutableStateOf(Perms.has(ctx, android.Manifest.permission.CAMERA)) }
    var handled by remember { mutableStateOf(false) }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        cameraOk = ok
    }

    fun resetAttempt() {
        canceller.cancel()
        job?.cancel()
        job = null
        busy = false
        stage = null
        elapsed = 0
        handled = false
    }

    fun cancelAttempt() {
        resetAttempt()
        fail = null
    }

    fun begin(target: Qr.Target) {
        if (busy) return
        resetAttempt()
        fail = null
        canceller.cancelled = false
        busy = true
        stage = Stage.Searching
        job = scope.launch {
            val outcome: Outcome = try {
                Connector.connect(ctx, target, canceller) { s -> main.post { stage = s } }
            } catch (e: CancellationException) {
                return@launch
            } catch (e: Throwable) {
                Outcome.Err(Fail.Unreachable)
            }
            if (!isActive || canceller.cancelled) return@launch
            when (outcome) {
                is Outcome.Ok -> {
                    withContext(Dispatchers.IO) { PeerHttp.announce(ctx, outcome.host, outcome.port) }
                    st.peerHost = outcome.host
                    st.peerPort = outcome.port
                    st.txPeer = outcome.name
                    st.peerAvatar = outcome.avatar
                    st.myAvatar = Profile.avatar(ctx)
                    busy = false
                    stage = null
                    onConnected()
                }

                is Outcome.Err -> {
                    busy = false
                    stage = null
                    handled = false
                    fail = outcome.fail
                }
            }
        }
    }

    LaunchedEffect(busy) {
        elapsed = 0
        while (busy) {
            delay(1000)
            elapsed += 1
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            canceller.cancel()
            job?.cancel()
        }
    }

    LaunchedEffect(Unit) {
        if (!cameraOk) camLauncher.launch(android.Manifest.permission.CAMERA)
    }

    val stageText = when (stage) {
        Stage.Searching -> stringResource(R.string.conn_searching)
        Stage.DeviceConnect -> stringResource(R.string.conn_device)
        Stage.Reaching -> stringResource(R.string.conn_reaching)
        Stage.Done -> stringResource(R.string.connecting)
        null -> stringResource(R.string.connecting)
    }
    val failText = fail?.let {
        stringResource(
            when (it) {
                Fail.WifiOff -> R.string.err_wifi_off
                Fail.NoWifiDirect -> R.string.err_no_p2p
                Fail.PeerNotFound -> R.string.err_not_found
                Fail.Unreachable -> R.string.err_unreachable
                Fail.Refused -> R.string.err_refused
                Fail.NotSendMe -> R.string.err_not_sendme
                Fail.Timeout -> R.string.err_timeout
                Fail.BadAddress -> R.string.err_bad_address
                Fail.Cancelled -> R.string.connecting
            }
        )
    }

    ScreenScaffold(title = stringResource(R.string.scan_title), onBack = {
        canceller.cancel()
        job?.cancel()
        onBack()
    }) {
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
                                main.post { begin(t) }
                            }
                        }
                    })
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(210.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val stroke = 6f
                            val len = 46f
                            val w = size.width
                            val h = size.height
                            val c = Color.White
                            drawLine(c, Offset(0f, 0f), Offset(len, 0f), stroke)
                            drawLine(c, Offset(0f, 0f), Offset(0f, len), stroke)
                            drawLine(c, Offset(w, 0f), Offset(w - len, 0f), stroke)
                            drawLine(c, Offset(w, 0f), Offset(w, len), stroke)
                            drawLine(c, Offset(0f, h), Offset(len, h), stroke)
                            drawLine(c, Offset(0f, h), Offset(0f, h - len), stroke)
                            drawLine(c, Offset(w, h), Offset(w - len, h), stroke)
                            drawLine(c, Offset(w, h), Offset(w, h - len), stroke)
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
                            modifier = Modifier.padding(bottom = 12.dp),
                            textAlign = TextAlign.Center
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
                        PrimaryButton(
                            text = stringResource(R.string.connect_btn),
                            enabled = address.isNotBlank() && !busy
                        ) {
                            val t = Qr.parseManual(address)
                            if (t == null) fail = Fail.BadAddress else begin(t)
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

                if (busy) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color(0xE60E0E1A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(20.dp)
                        ) {
                            CircularProgressIndicator(color = Color.White)
                            Spacer(Modifier.height(14.dp))
                            Text(stageText, color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.conn_elapsed, elapsed),
                                color = Color(0xFFB9B9CC),
                                fontSize = 12.sp
                            )
                            Spacer(Modifier.height(16.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x33FFFFFF))
                                    .padding(horizontal = 26.dp, vertical = 11.dp)
                                    .clickableText { cancelAttempt() }
                            ) {
                                Text(
                                    stringResource(R.string.conn_cancel),
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            failText?.let { text ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                stringResource(R.string.retry),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickableText {
                                    fail = null
                                    handled = false
                                }
                            )
                            Text(
                                stringResource(R.string.scan_manual),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickableText {
                                    fail = null
                                    manual = true
                                    handled = false
                                }
                            )
                        }
                    }
                }
            }

            Text(
                if (!manual) stringResource(R.string.scan_manual) else stringResource(R.string.scan_hint),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .clickableText {
                        if (busy) cancelAttempt()
                        manual = !manual
                        fail = null
                        handled = false
                    }
            )
        }
    }
}

@Composable
private fun CameraPreview(onText: (String) -> Unit) {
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

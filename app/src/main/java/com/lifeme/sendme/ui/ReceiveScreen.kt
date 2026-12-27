package com.lifeme.sendme.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeme.sendme.AppState
import com.lifeme.sendme.Perms
import com.lifeme.sendme.R
import com.lifeme.sendme.RecvBrush
import com.lifeme.sendme.TxFile
import com.lifeme.sendme.TxState
import com.lifeme.sendme.formatSize
import com.lifeme.sendme.formatSpeed
import com.lifeme.sendme.net.Installer
import com.lifeme.sendme.net.NetUtil
import com.lifeme.sendme.net.P2pHost
import com.lifeme.sendme.net.Qr
import com.lifeme.sendme.net.RecvFile
import com.lifeme.sendme.net.ShareServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ReceiveScreen(st: AppState, onExit: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = remember { P2pHost(ctx) }
    var started by remember { mutableStateOf(false) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var copied by remember { mutableStateOf(false) }
    var completedBytes by remember { mutableStateOf(0L) }
    var lastTime by remember { mutableStateOf(0L) }
    var lastBytes by remember { mutableStateOf(0L) }

    fun finishIfDone() {
        scope.launch {
            delay(1600)
            st.ui {
                if (st.recvFiles.isNotEmpty() && st.recvFiles.all { it.fraction >= 1f || it.failed }) {
                    st.recvState = TxState.Done
                    st.recvSpeed = 0
                }
            }
        }
    }

    fun startHost() {
        if (started) return
        started = true
        ShareServer.onFileStart = { name, size, group ->
            st.ui {
                if (st.recvState == TxState.Done) {
                    st.recvFiles.clear()
                    st.recvDone.clear()
                    completedBytes = 0L
                }
                st.recvState = TxState.Running
                st.recvFiles.add(TxFile(name = name, size = size, group = group))
                lastTime = System.currentTimeMillis()
                lastBytes = 0L
            }
        }
        ShareServer.onFileProgress = { done ->
            st.ui {
                val f = st.recvFiles.lastOrNull()
                if (f != null) {
                    f.done = done
                    val now = System.currentTimeMillis()
                    if (now - lastTime >= 300) {
                        val bps = ((done - lastBytes) * 1000L) / (now - lastTime).coerceAtLeast(1)
                        st.recvSpeed = bps
                        lastTime = now
                        lastBytes = done
                    }
                    val total = completedBytes + f.size
                    val moved = completedBytes + done
                    st.recvOverall = if (total > 0) (moved.toFloat() / total).coerceIn(0f, 1f) else 0f
                }
            }
        }
        ShareServer.onFileDone = { file: RecvFile ->
            st.ui {
                st.recvDone.add(file)
                completedBytes += file.size
                st.recvFiles.lastOrNull()?.done = file.size
                st.recvOverall = 1f
            }
            finishIfDone()
        }
        ShareServer.onPeerName = { name ->
            st.ui { st.recvFrom = name }
        }
        ShareServer.onPeerAvatar = { bytes ->
            val bmp = com.lifeme.sendme.Profile.bitmapFrom(bytes)
            st.ui { st.recvPeerAvatar = bmp }
        }
        ShareServer.onFileFailed = { name ->
            st.ui {
                st.recvFiles.lastOrNull()?.failed = true
                st.recvMessage = name
            }
            finishIfDone()
        }
        val port = ShareServer.start(ctx, 8080)
        val lan = NetUtil.wifiIp()
        if (port < 0) {
            st.recvError = "port"
            return
        }
        host.start(
            onReady = { ip, mac ->
                st.ui {
                    st.recvAddress = "$ip:$port"
                    st.recvLan = lan ?: ""
                    st.recvQr = Qr.buildPayload(ip, port, mac, lan)
                }
            },
            onError = {
                st.ui {
                    val fallback = lan ?: NetUtil.ipv4Addresses().firstOrNull()
                    if (fallback != null) {
                        st.recvAddress = "$fallback:$port"
                        st.recvLan = fallback
                        st.recvQr = Qr.buildPayload(fallback, port, null, fallback)
                        st.recvError = "p2p"
                    } else {
                        st.recvError = "nop2p"
                    }
                }
            }
        )
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) startHost() else startHost()
    }

    LaunchedEffect(Unit) {
        st.myAvatar = com.lifeme.sendme.Profile.avatar(ctx)
        val missing = Perms.missing(ctx, Perms.nearby())
        if (missing.isEmpty()) startHost() else permLauncher.launch(missing)
    }

    LaunchedEffect(st.recvQr) {
        val payload = st.recvQr
        if (payload.isNotBlank()) {
            qrBitmap = withContext(Dispatchers.Default) { Qr.encode(payload, 760) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            ShareServer.onFileStart = null
            ShareServer.onFileProgress = null
            ShareServer.onFileDone = null
            ShareServer.onFileFailed = null
            ShareServer.onPeerName = null
            ShareServer.onPeerAvatar = null
            ShareServer.stop()
            host.stop()
        }
    }

    ScreenScaffold(
        title = stringResource(R.string.receive_title),
        subtitle = when (st.recvState) {
            TxState.Running -> stringResource(R.string.transferring)
            TxState.Done -> stringResource(R.string.done_title)
            else -> stringResource(R.string.recv_waiting)
        },
        onBack = onExit
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            when (st.recvState) {
                TxState.Idle -> WaitingPanel(st, qrBitmap, copied, {
                    copied = true
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("address", st.recvAddress))
                }, {
                    st.resetReceive()
                    started = false
                    ShareServer.stop()
                    host.stop()
                    startHost()
                })

                TxState.Running -> {
                    TransferRoom(
                        modifier = Modifier.padding(top = 6.dp),
                        sending = false,
                        active = true,
                        progress = st.recvOverall,
                        speedText = stringResource(R.string.speed, formatSpeed(st.recvSpeed)),
                        currentName = st.recvFiles.lastOrNull()?.name ?: "",
                        done = false,
                        summary = "",
                        me = RoomPerson(com.lifeme.sendme.Profile.name(ctx), st.myAvatar),
                        peer = RoomPerson(st.recvFrom.ifBlank { "…" }, st.recvPeerAvatar)
                    )
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).weight(1f)
                    ) {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                            st.recvFiles.forEach { f ->
                                FileProgressRow(f.name, f.fraction, formatSize(f.size), f.failed)
                            }
                        }
                    }
                }

                else -> {
                    val count = st.recvDone.size
                    val size = st.recvDone.sumOf { it.size }
                    TransferRoom(
                        modifier = Modifier.padding(top = 6.dp),
                        sending = false,
                        active = false,
                        progress = 1f,
                        speedText = "",
                        currentName = "",
                        done = true,
                        summary = stringResource(R.string.done_title) + " · " +
                            stringResource(R.string.files_n, count) + " · " + formatSize(size),
                        me = RoomPerson(com.lifeme.sendme.Profile.name(ctx), st.myAvatar),
                        peer = RoomPerson(st.recvFrom.ifBlank { "…" }, st.recvPeerAvatar)
                    )
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).weight(1f)
                    ) {
                        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                            ReceivedList(st)
                        }
                    }
                    Column(modifier = Modifier.padding(16.dp)) {
                        PrimaryButton(text = stringResource(R.string.recv_waiting), brush = RecvBrush) {
                            st.resetReceive()
                            started = false
                            startHost()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WaitingPanel(
    st: AppState,
    qrBitmap: Bitmap?,
    copied: Boolean,
    onCopy: () -> Unit,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (st.recvError == "nop2p" || st.recvError == "p2p") {
            Text(
                stringResource(R.string.err_wifi_direct),
                color = MaterialTheme.colorScheme.error,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 6.dp),
                textAlign = TextAlign.Center
            )
        }
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color.White,
            shadowElevation = 6.dp,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            Box(modifier = Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
                val bmp = qrBitmap
                if (bmp != null) {
                    Image(bmp.asImageBitmap(), null, modifier = Modifier.size(250.dp), contentScale = ContentScale.Fit)
                } else {
                    Box(modifier = Modifier.size(250.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.loading), color = Color(0xFF666680), fontSize = 13.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.refresh),
                                color = Color(0xFF5B4BFF),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickableText { onRetry() }
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            stringResource(R.string.recv_waiting_hint),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(R.string.recv_accept_hint),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.address_label),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        st.recvAddress.ifBlank { "…" },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clickableText { onCopy() }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painterResource(R.drawable.ic_copy),
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            stringResource(if (copied) R.string.copied else R.string.copy),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ReceivedList(st: AppState) {
    val ctx = LocalContext.current
    var askGroup by remember { mutableStateOf<List<RecvFile>?>(null) }
    val pending = askGroup
    if (pending != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { askGroup = null },
            title = { Text(stringResource(R.string.install_perm_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.install_perm_hint), fontSize = 14.sp) },
            confirmButton = {
                Text(
                    stringResource(R.string.perms_settings),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(8.dp).clickableText {
                        askGroup = null
                        Installer.openInstallSettings(ctx)
                    }
                )
            },
            dismissButton = {
                Text(
                    stringResource(R.string.cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp).clickableText { askGroup = null }
                )
            }
        )
    }
    val apkGroups = st.recvDone.filter { it.isApk }.groupBy { it.group }
    val shownGroups = HashSet<String>()
    st.recvDone.forEach { f ->
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
        ) {
            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(if (f.isApk) R.drawable.ic_apps else R.drawable.ic_files),
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(f.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(formatSize(f.size), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (f.isApk) {
                    val key = f.group.ifBlank { f.name }
                    if (!shownGroups.contains(key)) {
                        shownGroups.add(key)
                        val group = apkGroups[key] ?: listOf(f)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .clickableText {
                                    if (Installer.canInstall(ctx)) Installer.install(ctx, group)
                                    else askGroup = group
                                }
                        ) {
                            Text(
                                stringResource(R.string.install_apk),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .clickableText { Installer.openFile(ctx, f) }
                    ) {
                        Text(
                            stringResource(R.string.open_file),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Text(
        stringResource(R.string.done_hint),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

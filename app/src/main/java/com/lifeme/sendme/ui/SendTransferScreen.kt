package com.lifeme.sendme.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeme.sendme.AppState
import com.lifeme.sendme.R
import com.lifeme.sendme.SendBrush
import com.lifeme.sendme.TxFile
import com.lifeme.sendme.TxState
import com.lifeme.sendme.formatSize
import com.lifeme.sendme.formatSpeed
import com.lifeme.sendme.net.Job
import com.lifeme.sendme.net.Uploader

@Composable
fun SendTransferScreen(st: AppState, onDone: () -> Unit) {
    val ctx = LocalContext.current

    LaunchedEffect(Unit) {
        st.myAvatar = com.lifeme.sendme.Profile.avatar(ctx)
        if (st.txState == TxState.Idle) {
            val jobs = ArrayList<Job>()
            st.txFiles.clear()
            st.selected.forEach { item ->
                item.parts.forEach { part ->
                    val tf = TxFile(name = part.name, size = part.size, group = item.key)
                    st.txFiles.add(tf)
                    jobs.add(Job(part, tf))
                }
            }
            st.txState = TxState.Running
            st.txOverall = 0f
            val ok = Uploader.upload(ctx, st.peerHost, st.peerPort, jobs, st)
            st.ui {
                st.txState = if (ok) TxState.Done else TxState.Failed
            }
        }
    }

    val totalSize = st.txFiles.sumOf { it.size }
    val current = st.txFiles.firstOrNull { it.fraction < 1f && !it.failed } ?: st.txFiles.lastOrNull()
    val summary = if (st.txState == TxState.Done) {
        stringResource(R.string.done_title) + " · " + stringResource(R.string.files_n, st.txFiles.size) + " · " + formatSize(totalSize)
    } else ""

    ScreenScaffold(
        title = stringResource(R.string.transferring),
        subtitle = if (st.txPeer.isNotBlank()) stringResource(R.string.sending_to, st.txPeer) else null
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TransferRoom(
                modifier = Modifier.padding(top = 6.dp),
                sending = true,
                active = st.txState == TxState.Running,
                progress = st.txOverall,
                speedText = stringResource(R.string.speed, formatSpeed(st.txSpeed)),
                currentName = current?.name ?: "",
                done = st.txState == TxState.Done,
                summary = summary,
                me = RoomPerson(com.lifeme.sendme.Profile.name(ctx), st.myAvatar),
                peer = RoomPerson(st.txPeer.ifBlank { "…" }, st.peerAvatar)
            )
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).weight(1f)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    st.txFiles.forEach { f ->
                        FileProgressRow(
                            name = f.name,
                            fraction = f.fraction,
                            sizeText = formatSize(f.size),
                            failed = f.failed
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(16.dp)) {
                when (st.txState) {
                    TxState.Done -> PrimaryButton(text = stringResource(R.string.done_title), brush = SendBrush) { onDone() }
                    TxState.Failed -> {
                        Text(
                            stringResource(R.string.err_dropped),
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        PrimaryButton(text = stringResource(R.string.done_title), brush = SendBrush) { onDone() }
                    }
                    else -> {}
                }
            }
        }
    }
}

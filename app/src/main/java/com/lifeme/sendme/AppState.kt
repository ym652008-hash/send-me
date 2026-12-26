package com.lifeme.sendme

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lifeme.sendme.data.SendItem
import com.lifeme.sendme.net.RecvFile

enum class Screen { Home, Pick, SendList, Scan, SendTransfer, Receive }

enum class Cat { Apps, Files, Photos, Videos }

enum class TxState { Idle, Connecting, Running, Done, Failed }

data class TxFile(
    val name: String,
    val size: Long,
    var done: Long = 0L,
    var failed: Boolean = false,
    val group: String = ""
) {
    val fraction: Float get() = if (size <= 0) (if (done > 0) 1f else 0f) else (done.toFloat() / size).coerceIn(0f, 1f)
}

class AppState {
    var screen by mutableStateOf(Screen.Home)
    var lang by mutableStateOf("ar")
    var cat by mutableStateOf(Cat.Apps)
    var pickLoadError by mutableStateOf<String?>(null)
    var pickLoading by mutableStateOf(false)

    val selected = mutableStateListOf<SendItem>()

    var txState by mutableStateOf(TxState.Idle)
    var txOverall by mutableStateOf(0f)
    var txSpeed by mutableStateOf(0L)
    var txMessage by mutableStateOf<String?>(null)
    var txPeer by mutableStateOf("")
    var peerHost by mutableStateOf("")
    var peerAvatar by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var myAvatar by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var recvPeerAvatar by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    var peerPort by mutableStateOf(8080)
    val txFiles = mutableStateListOf<TxFile>()

    var recvState by mutableStateOf(TxState.Idle)
    var recvOverall by mutableStateOf(0f)
    var recvSpeed by mutableStateOf(0L)
    var recvMessage by mutableStateOf<String?>(null)
    var recvFrom by mutableStateOf("")
    var recvAddress by mutableStateOf("")
    var recvLan by mutableStateOf("")
    var recvQr by mutableStateOf("")
    var recvError by mutableStateOf<String?>(null)
    val recvFiles = mutableStateListOf<TxFile>()
    val recvDone = mutableStateListOf<RecvFile>()

    val main = Handler(Looper.getMainLooper())

    fun ui(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    fun resetSend() {
        txState = TxState.Idle
        txOverall = 0f
        txSpeed = 0L
        txMessage = null
        txFiles.clear()
    }

    fun resetReceive() {
        recvState = TxState.Idle
        recvOverall = 0f
        recvSpeed = 0L
        recvMessage = null
        recvFrom = ""
        recvError = null
        recvFiles.clear()
        recvDone.clear()
    }

    val selectedSize: Long get() = selected.sumOf { it.size }
}

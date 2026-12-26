package com.lifeme.sendme.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.lifeme.sendme.AppState
import com.lifeme.sendme.Cat
import com.lifeme.sendme.KEY_LANG
import com.lifeme.sendme.KEY_ONBOARDED
import com.lifeme.sendme.PREFS
import com.lifeme.sendme.Screen

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val st = remember { AppState() }
    val prefs = remember { ctx.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE) }
    var firstRun by remember { mutableStateOf(!prefs.getBoolean(KEY_ONBOARDED, false)) }
    st.lang = prefs.getString(KEY_LANG, "ar") ?: "ar"
    val lifecycle = LocalLifecycleOwner.current

    val toggleLang: () -> Unit = {
        val next = if (st.lang == "ar") "en" else "ar"
        prefs.edit().putString(KEY_LANG, next).apply()
        (ctx as? android.app.Activity)?.recreate()
    }

    BackHandler(enabled = st.screen != Screen.Home) {
        when (st.screen) {
            Screen.Pick -> st.screen = Screen.Home
            Screen.SendList -> st.screen = Screen.Pick
            Screen.Scan -> st.screen = Screen.SendList
            Screen.SendTransfer -> if (st.txState != com.lifeme.sendme.TxState.Running) st.screen = Screen.Home
            Screen.Receive -> {
                com.lifeme.sendme.net.ShareServer.stop()
                st.resetReceive()
                st.screen = Screen.Home
            }
            Screen.Home -> {}
        }
    }

    if (firstRun) {
        PermsScreen(lifecycle = lifecycle, onDone = {
            prefs.edit().putBoolean(KEY_ONBOARDED, true).apply()
            firstRun = false
        })
        return
    }

    when (st.screen) {
        Screen.Home -> HomeScreen(
            lang = st.lang,
            onToggleLang = toggleLang,
            onSend = {
                st.selected.clear()
                st.cat = Cat.Apps
                st.screen = Screen.Pick
            },
            onReceive = {
                st.resetReceive()
                st.screen = Screen.Receive
            }
        )

        Screen.Pick -> PickScreen(st, onBack = { st.screen = Screen.Home }, onNext = { st.screen = Screen.SendList })
        Screen.SendList -> SendListScreen(
            st,
            onBack = { st.screen = Screen.Pick },
            onShare = { st.screen = Screen.Scan }
        )
        Screen.Scan -> ScanScreen(st, onBack = { st.screen = Screen.SendList }, onConnected = { st.screen = Screen.SendTransfer })
        Screen.SendTransfer -> SendTransferScreen(st, onDone = {
            st.screen = Screen.Home
            st.selected.clear()
            st.resetSend()
        })
        Screen.Receive -> ReceiveScreen(st, onExit = {
            com.lifeme.sendme.net.ShareServer.stop()
            st.resetReceive()
            st.screen = Screen.Home
        })
    }
}

package com.lifeme.sendme.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LifecycleOwner
import com.lifeme.sendme.Perms
import com.lifeme.sendme.R

private data class PermRow(val perms: Array<String>, val icon: Int, val title: Int, val reason: Int)

@Composable
fun PermsScreen(lifecycle: LifecycleOwner, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    val rows = remember(reload) {
        buildList {
            add(PermRow(Perms.media(), R.drawable.ic_files, R.string.perm_media_title, R.string.perm_media_reason))
            add(PermRow(Perms.nearby(), R.drawable.ic_receive, R.string.perm_nearby_title, R.string.perm_nearby_reason))
            if (Build.VERSION.SDK_INT < 33) {
                add(PermRow(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), R.drawable.ic_receive, R.string.perm_location_title, R.string.perm_location_reason))
            }
            add(PermRow(Perms.camera(), R.drawable.ic_qr, R.string.perm_camera_title, R.string.perm_camera_reason))
            if (Build.VERSION.SDK_INT >= 33) {
                add(PermRow(arrayOf(Manifest.permission.POST_NOTIFICATIONS), R.drawable.ic_send, R.string.perm_notif_title, R.string.perm_notif_reason))
            }
        }
    }
    val all = remember(reload) { rows.flatMap { it.perms.toList() }.distinct().toTypedArray() }
    val missing = remember(reload) { Perms.missing(ctx, all) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val left = result.filterValues { !it }.keys
        if (left.isEmpty()) onDone() else denied = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Text(
                stringResource(R.string.perms_title),
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.perms_body),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            rows.forEach { row ->
                val granted = Perms.missing(ctx, row.perms).isEmpty()
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painterResource(row.icon),
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(stringResource(row.title), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text(
                                stringResource(row.reason),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (granted) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            if (denied) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.perms_denied),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.perms_settings),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.Transparent)
                        .padding(vertical = 6.dp)
                        .then(Modifier)
                        .clickableText {
                            val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ctx.startActivity(i)
                        }
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            PrimaryButton(text = stringResource(R.string.perms_ok)) {
                if (missing.isEmpty()) onDone() else launcher.launch(missing)
            }
            if (denied) {
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.perms_skip),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickableText { onDone() }
                        .padding(8.dp)
                )
            }
        }
        CreditFooter()
    }
}

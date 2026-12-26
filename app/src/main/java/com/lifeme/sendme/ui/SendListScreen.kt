package com.lifeme.sendme.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeme.sendme.AppState
import com.lifeme.sendme.R
import com.lifeme.sendme.SendBrush
import com.lifeme.sendme.data.MediaLib
import com.lifeme.sendme.data.SendItem
import com.lifeme.sendme.formatSize

@Composable
fun SendListScreen(st: AppState, onBack: () -> Unit, onShare: () -> Unit) {
    ScreenScaffold(
        title = stringResource(R.string.send_title),
        subtitle = stringResource(R.string.selected_count, st.selected.size) + " · " + formatSize(st.selectedSize),
        onBack = onBack
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                items(st.selected.toList(), key = { it.key }) { item ->
                    SelectedRow(item) { st.selected.removeAll { it.key == item.key } }
                }
                item { Spacer(Modifier.height(10.dp)) }
            }
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            stringResource(R.string.files_n, st.selected.size),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(formatSize(st.selectedSize), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryButton(
                        text = stringResource(R.string.share_btn),
                        enabled = st.selected.isNotEmpty(),
                        brush = SendBrush,
                        icon = R.drawable.ic_send
                    ) { onShare() }
                }
            }
        }
    }
}

@Composable
private fun SelectedRow(item: SendItem, onRemove: () -> Unit) {
    val ctx = LocalContext.current
    var thumb by remember(item.key) { mutableStateOf<ImageBitmap?>(item.icon) }
    LaunchedEffect(item.key) {
        if (thumb == null && item.thumbUri != null) thumb = MediaLib.thumb(ctx, item.thumbUri)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val t = thumb
                if (t != null) Image(t, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(
                    painterResource(if (item.isApp) R.drawable.ic_apps else R.drawable.ic_files),
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(item.subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onRemove() },
                contentAlignment = Alignment.Center
            ) {
                Icon(painterResource(R.drawable.ic_close), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
            }
        }
    }
}

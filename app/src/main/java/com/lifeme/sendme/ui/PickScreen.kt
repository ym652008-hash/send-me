package com.lifeme.sendme.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeme.sendme.AppState
import com.lifeme.sendme.Cat
import com.lifeme.sendme.Perms
import com.lifeme.sendme.R
import com.lifeme.sendme.SendBrush
import com.lifeme.sendme.data.MediaLib
import com.lifeme.sendme.data.SendItem
import com.lifeme.sendme.formatSize
import kotlinx.coroutines.launch

private data class CatDef(val cat: Cat, val label: Int, val icon: Int)

@Composable
fun PickScreen(st: AppState, onBack: () -> Unit, onNext: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<SendItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadKey by remember { mutableStateOf(0) }
    var denied by remember { mutableStateOf(false) }
    var sub by remember { mutableStateOf(com.lifeme.sendme.data.MediaLib.FileSub.Docs) }
    var hasAll by remember { mutableStateOf(com.lifeme.sendme.data.Storage.hasAllFiles(ctx)) }
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
            }
            com.lifeme.sendme.data.Storage.setTreeUri(ctx, uri)
            loadKey++
        }
    }

    val cats = listOf(
        CatDef(Cat.Apps, R.string.cat_apps, R.drawable.ic_apps),
        CatDef(Cat.Files, R.string.cat_files, R.drawable.ic_files),
        CatDef(Cat.Photos, R.string.cat_photos, R.drawable.ic_photo),
        CatDef(Cat.Videos, R.string.cat_videos, R.drawable.ic_video)
    )

    fun load() {
        scope.launch {
            loading = true
            items = try {
                when (st.cat) {
                    Cat.Apps -> MediaLib.apps(ctx)
                    Cat.Files -> MediaLib.fileSub(ctx, sub)
                    Cat.Photos -> MediaLib.photos(ctx)
                    Cat.Videos -> MediaLib.videos(ctx)
                }
            } catch (e: Throwable) {
                emptyList()
            }
            loading = false
        }
    }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) {
            denied = false
            loadKey++
        } else {
            denied = true
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { u ->
            MediaLib.fromUri(ctx, u)?.let { item ->
                if (st.selected.none { it.key == item.key }) st.selected.add(item)
            }
        }
    }

    LaunchedEffect(st.cat, loadKey, sub) {
        hasAll = com.lifeme.sendme.data.Storage.hasAllFiles(ctx)
        if (st.cat == Cat.Apps) {
            load()
        } else {
            val missing = Perms.missing(ctx, Perms.media())
            if (missing.isEmpty()) load() else {
                items = emptyList()
                permLauncher.launch(missing)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 8.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircleIconButton(R.drawable.ic_back, null, onBack)
            Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                Text(
                    stringResource(R.string.send_title),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    stringResource(R.string.select_hint),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (st.selected.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) {
                    Text(
                        stringResource(R.string.selected_count, st.selected.size),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            items(cats) { def ->
                val on = st.cat == def.cat
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    modifier = Modifier.clickable { st.cat = def.cat }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painterResource(def.icon),
                            null,
                            modifier = Modifier.size(18.dp),
                            tint = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.size(7.dp))
                        Text(
                            stringResource(def.label),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (st.cat == Cat.Files) {
            val subs = listOf(
                com.lifeme.sendme.data.MediaLib.FileSub.Docs to R.string.sub_docs,
                com.lifeme.sendme.data.MediaLib.FileSub.Apks to R.string.sub_apks,
                com.lifeme.sendme.data.MediaLib.FileSub.Audio to R.string.sub_audio,
                com.lifeme.sendme.data.MediaLib.FileSub.Archives to R.string.sub_archives
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(subs) { pair ->
                    val on = sub == pair.first
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (on) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.clickable { sub = pair.first }
                    ) {
                        Text(
                            stringResource(pair.second),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (on) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        if (st.cat == Cat.Files && !hasAll) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        stringResource(R.string.allfiles_title),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        stringResource(R.string.allfiles_explain),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .clickableText { com.lifeme.sendme.data.Storage.openAllFilesSettings(ctx) }
                        ) {
                            Text(stringResource(R.string.allfiles_open), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .clickableText { treeLauncher.launch(null) }
                        ) {
                            Text(stringResource(R.string.pick_folder), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .clickableText { loadKey++ }
                        ) {
                            Text(stringResource(R.string.refresh), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            when {
                loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                denied -> EmptyHint(stringResource(R.string.perm_media))
                st.cat == Cat.Photos -> PhotoGrid(st, items)
                st.cat == Cat.Files -> if (items.isEmpty()) {
                    EmptyHint(
                        stringResource(
                            when (sub) {
                                com.lifeme.sendme.data.MediaLib.FileSub.Docs -> R.string.empty_docs
                                com.lifeme.sendme.data.MediaLib.FileSub.Apks -> R.string.empty_apks
                                com.lifeme.sendme.data.MediaLib.FileSub.Audio -> R.string.empty_audio
                                com.lifeme.sendme.data.MediaLib.FileSub.Archives -> R.string.empty_archives
                            }
                        )
                    )
                } else {
                    ItemList(st, items, showPicker = true, onPick = { pickLauncher.launch(arrayOf("*/*")) })
                }
                else -> ItemList(st, items, showPicker = false, onPick = { pickLauncher.launch(arrayOf("*/*")) })
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.selected_count, st.selected.size),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(formatSize(st.selectedSize), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box(modifier = Modifier.size(width = 150.dp, height = 50.dp)) {
                    PrimaryButton(
                        text = stringResource(R.string.next),
                        enabled = st.selected.isNotEmpty(),
                        brush = SendBrush
                    ) { onNext() }
                }
            }
        }
        CreditFooter()
    }
}

@Composable
private fun ItemList(st: AppState, items: List<SendItem>, showPicker: Boolean, onPick: () -> Unit) {
    if (items.isEmpty() && !showPicker) {
        EmptyHint(stringResource(R.string.empty_files))
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp)
    ) {
        if (showPicker) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { onPick() }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(painterResource(R.drawable.ic_files), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(10.dp))
                        Text(
                            stringResource(R.string.pick_files_fallback),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
        items(items, key = { it.key }) { item ->
            SelectRow(st, item)
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SelectRow(st: AppState, item: SendItem) {
    val ctx = LocalContext.current
    val selected = st.selected.any { it.key == item.key }
    var thumb by remember(item.key) { mutableStateOf<ImageBitmap?>(item.icon) }
    LaunchedEffect(item.key) {
        if (thumb == null && item.thumbUri != null) thumb = MediaLib.thumb(ctx, item.thumbUri)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
            if (selected) st.selected.removeAll { it.key == item.key } else st.selected.add(item)
        }
    ) {
        Row(modifier = Modifier.padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val t = thumb
                if (t != null) {
                    Image(t, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Icon(
                        painterResource(if (item.isApp) R.drawable.ic_apps else R.drawable.ic_files),
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 11.dp)) {
                Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(item.subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CheckCircle(selected)
        }
    }
}

@Composable
private fun PhotoGrid(st: AppState, items: List<SendItem>) {
    if (items.isEmpty()) {
        EmptyHint(stringResource(R.string.empty_photos))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(items, key = { it.key }) { item ->
            val selected = st.selected.any { it.key == item.key }
            val gctx = LocalContext.current
            var thumb by remember(item.key) { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(item.key) { thumb = MediaLib.thumb(gctx, item.thumbUri ?: "") }
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable {
                        if (selected) st.selected.removeAll { it.key == item.key } else st.selected.add(item)
                    }
            ) {
                val t = thumb
                if (t != null) {
                    Image(t, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Icon(
                        painterResource(R.drawable.ic_photo),
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center).size(26.dp)
                    )
                }
                if (selected) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color(0x665B4BFF))
                    )
                }
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) { CheckCircle(selected) }
            }
        }
    }
}

@Composable
private fun CheckCircle(selected: Boolean) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(painterResource(R.drawable.ic_check), null, tint = Color.White, modifier = Modifier.size(15.dp))
        }
    }
}

package vn.family.assets

import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File

const val MAX_IMAGES = 5000
const val MAX_VIDEOS = 1000

fun mimeOf(name: String) =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.')) ?: "*/*"

@Composable fun MediaViewer(names: List<String>, start: Int, close: () -> Unit) {
    var index by remember { mutableIntStateOf(start) }
    var zoom by remember(index) { mutableFloatStateOf(1f) }
    var speed by remember { mutableFloatStateOf(1f) }
    val name = names[index]
    val video = mimeOf(name).startsWith("video/")
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(close) { Text("✕ Đóng") }
                    Text("${index + 1}/${names.size}")
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    key(name) {
                        val file = File(Store.mediaDir, name)
                        if (video) Video(file, speed) else Photo(file, zoom)
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    val options = if (video) listOf(0.5f to "0.5x", 1f to "1x", 1.5f to "1.5x", 2f to "2x")
                        else listOf(0.5f to "50%", 1f to "100%", 1.5f to "150%", 2f to "200%")
                    options.forEach { (value, label) ->
                        FilterChip((if (video) speed else zoom) == value,
                            { if (video) speed = value else zoom = value; Unit },
                            { Text(label) }, Modifier.padding(end = 6.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Button({ index-- }, enabled = index > 0) { Text("◀ Trước") }
                    Button({ index++ }, enabled = index < names.lastIndex) { Text("Sau ▶") }
                }
            }
        }
    }
}

/** 100% = vừa khung; phóng to thì vuốt để xem các góc. */
@Composable private fun Photo(file: File, zoom: Float) {
    val c = LocalContext.current
    val request = remember(file) { ImageRequest.Builder(c).data(file).size(4096).build() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        Box(Modifier.horizontalScroll(rememberScrollState()).verticalScroll(rememberScrollState())) {
            Box(Modifier.size(w * maxOf(zoom, 1f), h * maxOf(zoom, 1f)), contentAlignment = Alignment.Center) {
                AsyncImage(request, null, Modifier.size(w * zoom, h * zoom))
            }
        }
    }
}

@Composable private fun Video(file: File, speed: Float) {
    val c = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(c).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }
    LaunchedEffect(speed) { player.setPlaybackSpeed(speed) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    AndroidView({ PlayerView(it).apply { this.player = player } }, Modifier.fillMaxSize())
}

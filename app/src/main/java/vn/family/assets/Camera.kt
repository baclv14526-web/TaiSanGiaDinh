package vn.family.assets

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CaptureVideo
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File

/** Dùng app camera của máy, ghi thẳng vào thư mục media. Không cần xin quyền camera. */
@Composable fun CaptureButtons(media: List<String>, add: (String) -> Unit) {
    val c = LocalContext.current
    var pending by rememberSaveable { mutableStateOf("") }
    fun finish(ok: Boolean) {
        val file = File(Store.mediaDir, pending)
        if (pending.isNotEmpty() && ok && file.length() > 0) add(pending) else if (pending.isNotEmpty()) file.delete()
        pending = ""
    }
    val photo = rememberLauncherForActivityResult(TakePicture()) { finish(it) }
    // Một số máy trả về false dù đã quay xong, nên xét theo file
    val video = rememberLauncherForActivityResult(CaptureVideo()) { finish(true) }

    var waiting by rememberSaveable { mutableStateOf("") }
    fun start(prefix: String, ext: String, max: Int, launch: (android.net.Uri) -> Unit) {
        if (media.count { mimeOf(it).startsWith(prefix) } >= max) {
            Toast.makeText(c, "Đã đủ $max tệp loại này", Toast.LENGTH_LONG).show()
            return
        }
        pending = "${newId()}.$ext"
        val uri = FileProvider.getUriForFile(c, "${c.packageName}.files", File(Store.mediaDir, pending))
        runCatching { launch(uri) }.onFailure {
            pending = ""
            Toast.makeText(c, "Không mở được camera", Toast.LENGTH_LONG).show()
        }
    }
    fun open(kind: String) =
        if (kind == "photo") start("image/", "jpg", MAX_IMAGES) { photo.launch(it) }
        else start("video/", "mp4", MAX_VIDEOS) { video.launch(it) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if (granted) open(waiting) else Toast.makeText(c, "Bạn chưa cho phép dùng camera", Toast.LENGTH_LONG).show()
    }
    fun request(kind: String) {
        waiting = kind
        permission.launch(android.Manifest.permission.CAMERA)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({ request("photo") }) { Text("📷 Chụp ảnh") }
        OutlinedButton({ request("video") }) { Text("🎥 Quay video") }
    }
}

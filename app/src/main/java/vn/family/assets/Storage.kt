package vn.family.assets

import android.content.Context
import android.os.Environment
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.io.File

const val MIN_FREE = 2_000_000_000L // 2 GB
var showStorage by mutableStateOf(false)

fun phoneLow(c: Context) = c.filesDir.usableSpace < MIN_FREE

private fun sdCard(c: Context): File? = c.getExternalFilesDirs(null).filterNotNull()
    .firstOrNull { runCatching { Environment.isExternalStorageRemovable(it) }.getOrDefault(false) }

@Composable fun StorageDialog() {
    if (!showStorage) return
    val c = LocalContext.current
    val low = phoneLow(c)
    val accent = if (low) Color(0xFFD32F2F) else Color(0xFF0F766E)
    val sd = sdCard(c)
    Dialog(onDismissRequest = { showStorage = false }) {
        Card(shape = RoundedCornerShape(28.dp), border = BorderStroke(3.dp, accent)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(if (low) "⚠️" else "✅", style = MaterialTheme.typography.displayMedium)
                Text(if (low) "Bộ nhớ điện thoại sắp đầy" else "Bộ nhớ đủ để hoạt động",
                    color = accent, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge)
                if (low) Text("Còn dưới 2 GB. Hãy xóa bớt tệp, dọn thùng rác hoặc xuất dữ liệu ra nơi khác trước khi thêm ảnh, video.",
                    textAlign = TextAlign.Center)
                StorageRow("📱 Điện thoại", c.filesDir, accent)
                if (sd != null) StorageRow("💾 Thẻ nhớ microSD", sd, Color(0xFF0F766E))
                else Text("💾 Không phát hiện thẻ nhớ microSD")
                Text("Dữ liệu của app lưu trong bộ nhớ điện thoại.", style = MaterialTheme.typography.bodySmall)
                Button({ showStorage = false }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text("Đã hiểu") }
            }
        }
    }
}

@Composable private fun StorageRow(title: String, dir: File, color: Color) {
    val c = LocalContext.current
    val total = dir.totalSpace
    val free = dir.usableSpace
    val used = if (total > 0) 1f - free.toFloat() / total else 0f
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        LinearProgressIndicator(progress = { used }, Modifier.fillMaxWidth().height(10.dp), color = color)
        Text("Trống ${Formatter.formatFileSize(c, free)} / ${Formatter.formatFileSize(c, total)}")
    }
}

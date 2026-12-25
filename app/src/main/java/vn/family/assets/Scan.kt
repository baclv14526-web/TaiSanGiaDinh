package vn.family.assets

import android.graphics.Bitmap
import android.graphics.Color
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

fun qrBitmap(text: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size) { if (matrix.get(it % size, it / size)) Color.BLACK else Color.WHITE }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

@Composable fun ScanButton(enabled: Boolean, open: (Item) -> Unit) {
    val c = LocalContext.current
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val code = result.contents ?: return@rememberLauncherForActivityResult
        val item = Store.db.items.find { it.id.equals(code.trim(), ignoreCase = true) }
        when {
            item == null -> Toast.makeText(c, "Không tìm thấy món đồ có mã này", Toast.LENGTH_LONG).show()
            item.deletedAt != null -> Toast.makeText(c, "\"${item.name}\" đang ở trong thùng rác", Toast.LENGTH_LONG).show()
            else -> open(item)
        }
    }
    TextButton({
        scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Đưa mã QR trên thẻ vào khung").setBeepEnabled(false).setOrientationLocked(false))
    }, enabled = enabled) { Text("Quét QR") }
}
